package com.spoketension.stft.ui;

import android.app.Application;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.accessibility.AccessibilityManager;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.spoketension.stft.BuildConfig;
import com.spoketension.stft.audio.Listener;
import com.spoketension.stft.data.PluckStore;
import com.spoketension.stft.dsp.PluckAnalyzer;
import com.spoketension.stft.dsp.PluckResult;
import com.spoketension.stft.dsp.Tone;
import com.spoketension.stft.model.Calibration;
import com.spoketension.stft.model.Pluck;
import com.spoketension.stft.model.Readings;
import com.spoketension.stft.model.Spoke;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.UUID;

/** One measuring session. Survives rotation. Everything runs on the main thread, except the store. */
public final class MeasureViewModel extends AndroidViewModel {
    enum Mic { PAUSED, LISTENING, SILENT, IDLE, FAILED }

    /** A screen reader speaks the result through the loudspeaker, and Android mutes it while the microphone is on. */
    private static final int SPEAKING_MS = 7000;

    private interface Write {
        void run() throws Exception;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final MutableLiveData<Integer> changes = new MutableLiveData<>(0);
    private final PluckStore store;
    private final Settings settings;
    private String session;
    private Listener listener;

    private Map<String, Readings> bySpoke;             // null until the stored plucks of this session are loaded
    private Map<String, Calibration> calibrations;     // null until loaded
    private final TreeMap<Long, String> chosen = new TreeMap<>();  // which spoke was chosen from when on

    Spoke spoke;
    double celsius;
    String spokeName = "";         // empty when the user did not say which spoke it is
    int target;
    Readings readings;             // of this spoke; null until they are loaded
    Mic mic = Mic.PAUSED;
    boolean wantsToListen = true;  // false after Pause, so that coming back to the screen does not start the microphone
    Pluck latest;                  // the newest pluck, also when it was rejected; null after Retry
    boolean saveFailed;
    boolean speaking;              // the microphone is off until the screen reader has finished

    public MeasureViewModel(@NonNull Application app) {
        super(app);
        store = PluckStore.get(app);
        settings = new Settings(app);
        target = settings.target();
    }

    /** Fires after every change. The fields hold the state. */
    LiveData<Integer> changes() {
        return changes;
    }

    /** Does nothing when the session is already open. */
    void open(String session, Spoke spoke, double celsius, String spokeName) {
        if (this.session != null) return;
        this.session = session;
        this.spoke = spoke;
        this.celsius = celsius;
        this.spokeName = spokeName;
        chosen.put(0L, spokeName);
        PluckStore.IO.execute(() -> {
            Map<String, List<Pluck>> stored = new HashMap<>();
            for (Pluck p : store.session(session))  // not empty when Android had closed the app in the background
                stored.computeIfAbsent(p.spokeName, x -> new ArrayList<>()).add(p);
            main.post(() -> {
                bySpoke = new HashMap<>();
                stored.forEach((name, plucks) -> bySpoke.put(name, new Readings(plucks)));
                readings = of(this.spokeName);
                correctAll();
                changed();
            });
        });
    }

    private Readings of(String name) {
        return bySpoke.computeIfAbsent(name, x -> new Readings(new ArrayList<>()));
    }

    /** Also when coming back from the gauge screen: the plucks of this session then follow the new comparison. */
    void loadCalibrations() {
        PluckStore.IO.execute(() -> {
            Map<String, Calibration> all = store.calibrations();
            main.post(() -> {
                calibrations = all;
                correctAll();
                changed();
            });
        });
    }

    /** The stored rows follow, so that the history and the export say the same as this screen. */
    private void correctAll() {
        if (bySpoke == null || calibrations == null) return;
        for (Readings r : bySpoke.values()) for (Pluck p : r.all()) {
            double before = p.offset;
            correct(p);
            double offset = p.offset, now = p.now, at20 = p.at20;
            if (Double.compare(before, offset) != 0) write(() -> store.updateOffset(p.id, offset, now, at20));
        }
    }

    private void correct(Pluck p) {
        Calibration c = calibration(p.spokeName);
        if (p.status != Pluck.Status.REJECTED) p.correct(c != null && c.fits(spoke) ? c.offset() : Double.NaN);
    }

    /** Null when this spoke was never compared with a gauge. Only to be used when it fits the settings. */
    Calibration calibration(String name) {
        return calibrations == null ? null : calibrations.get(name);
    }

    void choose(String name) {
        if (name.equals(spokeName)) return;
        chosen.put(SystemClock.elapsedRealtime(), name);
        spokeName = name;
        latest = null;
        if (bySpoke != null) readings = of(name);
        changed();
    }

    boolean isListening() {
        return listener != null;
    }

    void listen() {
        if (listener != null) return;
        main.removeCallbacks(afterSpeaking);
        speaking = false;
        wantsToListen = true;
        mic = Mic.LISTENING;
        listener = new Listener(getApplication(), spoke.pitchScale(), new Listener.Callback() {
            @Override public void onPluck(PluckResult result, short[] pcm, String micSource) {
                add(result, pcm, micSource);
            }

            @Override public void onSilentMic(boolean silent) {
                mic = silent ? Mic.SILENT : Mic.LISTENING;
                changed();
            }

            @Override public void onEnd(Listener.End reason) {
                listener = null;
                wantsToListen = false;
                mic = reason == Listener.End.IDLE ? Mic.IDLE : Mic.FAILED;
                changed();
            }
        });
        listener.start();
        changed();
    }

    /** The screen sees the change and listens again if it is still visible. */
    private final Runnable afterSpeaking = () -> {
        speaking = false;
        changed();
    };

    private void letScreenReaderSpeak() {
        AccessibilityManager reader = getApplication().getSystemService(AccessibilityManager.class);
        if (listener == null || !reader.isTouchExplorationEnabled()) return;
        listener.stop();
        listener = null;
        mic = Mic.PAUSED;
        speaking = true;
        main.postDelayed(afterSpeaking, SPEAKING_MS);
    }

    /** The user pressed Pause. */
    void pause() {
        wantsToListen = false;
        leave();
    }

    /** The screen is not visible any more. */
    void leave() {
        if (listener == null) return;
        listener.stop();
        listener = null;
        mic = Mic.PAUSED;
        changed();
    }

    void setTarget(int kgf) {
        target = kgf;
        settings.saveTarget(kgf);
        changed();
    }

    /** After a pluck that was not read there is nothing to take back: only its message goes away. */
    void retry() {
        boolean onlyMessage = latest != null && latest.status == Pluck.Status.REJECTED;
        latest = null;
        if (!onlyMessage) {
            Pluck p = readings.retry();
            if (p != null) write(() -> store.markRetried(p.id));
        }
        changed();
    }

    private void add(PluckResult r, short[] pcm, String micSource) {
        // A pluck is reported about 0.4 s late. Until then the user may already have gone on to the next spoke.
        long plucked = SystemClock.elapsedRealtime() - (pcm.length - Math.max(0, r.pluck)) * 1000L / PluckAnalyzer.FS;
        String name = chosen.floorEntry(plucked).getValue();
        boolean ok = r.status == PluckResult.Status.OK;
        Pluck p = new Pluck();
        p.id = UUID.randomUUID().toString();
        p.session = session;
        p.time = System.currentTimeMillis();
        p.spoke = spoke;
        p.spokeName = name;
        p.celsius = celsius;
        p.target = target;
        p.status = ok ? Pluck.Status.OK : Pluck.Status.REJECTED;
        p.reason = ok ? "" : r.status.name();
        p.hz = r.hz;
        p.kgf = spoke.kgf(r.hz);
        p.margin = r.margin;
        p.prominenceDb = r.prominenceDb;
        StringJoiner hz = new StringJoiner(" "), scores = new StringJoiner(" ");
        for (Tone t : r.tones) {
            hz.add(String.format(Locale.ROOT, "%.2f", t.hz));
            scores.add(String.format(Locale.ROOT, "%.3f", t.score));
        }
        p.candidatesHz = hz.toString();
        p.scores = scores.toString();
        p.micSource = micSource;
        p.phone = Build.MANUFACTURER + " " + Build.MODEL;
        p.algorithm = PluckAnalyzer.VERSION;
        p.appVersion = BuildConfig.VERSION_NAME;

        correct(p);

        of(name).add(p);
        if (name.equals(spokeName)) latest = p;
        vibrate(ok);
        letScreenReaderSpeak();
        changed();
        write(() -> store.insert(p, pcm));
    }

    private void write(Write action) {
        PluckStore.IO.execute(() -> {
            boolean done = false;
            try {
                action.run();
                done = true;
            } catch (Exception e) {
                Log.e("MeasureViewModel", "Not saved", e);
            }
            boolean failed = !done;
            main.post(() -> {
                if (failed == saveFailed) return;
                saveFailed = failed;
                changed();
            });
        });
    }

    /** One short buzz = got it, two = pluck again. Ends before the detector accepts the next pluck, 0.45 s later. */
    private void vibrate(boolean ok) {
        Vibrator v = getApplication().getSystemService(Vibrator.class);
        if (v == null || !v.hasVibrator()) return;
        v.vibrate(ok ? VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)
                : VibrationEffect.createWaveform(new long[]{0, 30, 70, 30}, -1));
    }

    private void changed() {
        changes.setValue(0);
    }

    @Override protected void onCleared() {
        main.removeCallbacks(afterSpeaking);
        if (listener != null) listener.stop();
    }
}
