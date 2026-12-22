package com.spoketension.stft.audio;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.spoketension.stft.dsp.LiveDetector;
import com.spoketension.stft.dsp.PluckAnalyzer;
import com.spoketension.stft.dsp.PluckResult;

import java.util.function.Function;

/** Listens on its own thread and reports each pluck. All callbacks arrive on the main thread. */
public final class Listener {
    public enum End {
        IDLE,    // nothing heard for a while
        FAILED   // the microphone could not be opened or stopped working
    }

    public interface Callback {
        void onPluck(PluckResult result, short[] pcm, String micSource);

        /** The microphone is open but delivers only zeros (blocked by the privacy switch or used by another app). */
        void onSilentMic(boolean silent);

        void onEnd(End reason);
    }

    /** Replaced in tests. */
    public static Function<Context, PcmSource> opener = Microphone::open;

    private static final int IDLE_BLOCKS = blocks(30), SILENT_BLOCKS = blocks(2);

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final double pitchScale;
    private final Callback callback;
    private volatile boolean stopped;
    private PcmSource source;  // guarded by this

    public Listener(Context context, double pitchScale, Callback callback) {
        this.context = context.getApplicationContext();
        this.pitchScale = pitchScale;
        this.callback = callback;
    }

    public void start() {
        new Thread(this::run, "listener").start();
    }

    /** No onEnd or onSilentMic after this. A pluck that was already heard completely is still reported. */
    public synchronized void stop() {
        stopped = true;
        if (source != null) source.stop();
    }

    private void run() {
        PcmSource mic = null;
        try {
            mic = opener.apply(context);
            synchronized (this) {
                source = mic;
            }
            if (!stopped) listen(mic);
        } catch (RuntimeException e) {
            Log.w("Listener", "Microphone failed", e);
            end(End.FAILED);
        } finally {
            synchronized (this) {
                source = null;
                if (mic != null) mic.release();
            }
        }
    }

    private void listen(PcmSource mic) {
        LiveDetector detector = new LiveDetector();
        PluckAnalyzer analyzer = new PluckAnalyzer();
        short[] block = new short[LiveDetector.BLOCK];
        int idle = 0, zeros = 0;
        while (!stopped && mic.read(block)) {
            zeros = isZero(block) ? zeros + 1 : 0;
            if (zeros == SILENT_BLOCKS) silent(true);
            else if (zeros == 0 && wasSilent) silent(false);

            short[] pcm = detector.feed(block);
            if (pcm != null) {
                PluckResult result = analyzer.analyze(pcm, pitchScale);
                main.post(() -> callback.onPluck(result, pcm, mic.name()));
                idle = 0;
            } else if (++idle >= IDLE_BLOCKS) {
                end(End.IDLE);
                return;
            }
        }
    }

    private boolean wasSilent;  // only used by the listener thread

    private void silent(boolean silent) {
        wasSilent = silent;
        main.post(() -> {
            if (!stopped) callback.onSilentMic(silent);
        });
    }

    private void end(End reason) {
        main.post(() -> {
            if (!stopped) callback.onEnd(reason);
        });
    }

    private static boolean isZero(short[] block) {
        for (short s : block) if (s != 0) return false;
        return true;
    }

    private static int blocks(int seconds) {
        return seconds * PluckAnalyzer.FS / LiveDetector.BLOCK;
    }
}
