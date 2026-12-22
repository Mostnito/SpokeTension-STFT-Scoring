package com.spoketension.stft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;

import com.spoketension.stft.audio.Listener;
import com.spoketension.stft.audio.Microphone;
import com.spoketension.stft.data.Exporter;
import com.spoketension.stft.data.PluckStore;
import com.spoketension.stft.data.Wav;
import com.spoketension.stft.dsp.PluckAnalyzer;
import com.spoketension.stft.model.Pluck;
import com.spoketension.stft.model.Spoke;
import com.spoketension.stft.ui.DetailActivity;
import com.spoketension.stft.ui.HistoryActivity;
import com.spoketension.stft.ui.MeasureActivity;
import com.spoketension.stft.ui.SetupActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** The whole way on a real device: real spoke recordings go in where the microphone would be. */
@RunWith(AndroidJUnit4.class)
public class MeasureFlowTest {
    @Rule public final GrantPermissionRule microphone = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO);

    private final Instrumentation device = InstrumentationRegistry.getInstrumentation();
    private final Context app = device.getTargetContext();
    private FakeMic mic;

    @Before public void clean() {
        app.deleteSharedPreferences("settings");
        PluckStore.get(app).getWritableDatabase().delete("pluck", null, null);
        Listener.opener = c -> mic = new FakeMic(false);
    }

    @After public void restore() {
        Listener.opener = Microphone::open;
    }

    @Test public void pluckRetryHistoryExport() throws Exception {
        Activity setup = launch(SetupActivity.class);
        shot("1-setup");
        Activity measure = open(MeasureActivity.class, () -> setup.findViewById(R.id.start).performClick());
        waitFor(() -> text(measure, R.id.status).equals(app.getString(R.string.listening)) && mic != null);
        shot("2-listening");

        double first = pluck(measure, "ten-spoke-08", 351.62);
        shot("3-first");
        double second = pluck(measure, "ten-spoke-01", 335.06);
        pluck(measure, "real-9ff6d67c", 298.20);
        assertEquals(View.VISIBLE, measure.findViewById(R.id.message).getVisibility());  // more than 20 % lower
        shot("4-jump");

        click(measure, R.id.retry);
        assertEquals(String.valueOf(Math.round(Spoke.TESTED.kgf(second))), text(measure, R.id.number));
        assertTrue(first > second);
        shot("5-retry");

        mic.play(knock());
        waitFor(() -> text(measure, R.id.message).equals(app.getString(R.string.no_tone))
                && measure.findViewById(R.id.message).getVisibility() == View.VISIBLE);
        assertEquals(String.valueOf(Math.round(Spoke.TESTED.kgf(second))), text(measure, R.id.number));  // still counts
        shot("6-knock");
        click(measure, R.id.retry);  // only takes the message away
        assertEquals(View.GONE, measure.findViewById(R.id.message).getVisibility());
        assertEquals(String.valueOf(Math.round(Spoke.TESTED.kgf(second))), text(measure, R.id.number));

        click(measure, R.id.listen);
        assertEquals(app.getString(R.string.paused), text(measure, R.id.status));
        device.runOnMainSync(measure::finish);

        List<Pluck> all = PluckStore.IO.submit(() -> PluckStore.get(app).all()).get();
        assertEquals(4, all.size());
        assertEquals(Pluck.Status.REJECTED, all.get(0).status);
        assertEquals("NO_TONE", all.get(0).reason);
        assertEquals(Pluck.Status.RETRIED, all.get(1).status);
        assertEquals(Pluck.Warning.JUMP, all.get(1).warning);
        assertEquals(Pluck.Status.OK, all.get(2).status);
        for (Pluck p : all) {
            try (InputStream in = java.nio.file.Files.newInputStream(PluckStore.get(app).audio(p.id).toPath())) {
                assertEquals(p.hz, new PluckAnalyzer().analyze(Wav.read(in), 1).hz, 1e-9);  // the saved sound gives the same answer
            }
        }

        checkZip(all);

        open(HistoryActivity.class, () -> app.startActivity(intent(HistoryActivity.class)));
        Thread.sleep(500);
        shot("7-history");
        Activity detail = open(DetailActivity.class, () -> app.startActivity(intent(DetailActivity.class).putExtra("id", all.get(3).id)));
        waitFor(() -> detail.findViewById(R.id.analysis).getVisibility() == View.VISIBLE);
        shot("8-detail");
    }

    @Test public void rotationKeepsTheReading() throws Exception {
        Activity measure = launch(MeasureActivity.class);
        waitFor(() -> mic != null);
        pluck(measure, "ten-spoke-08", 351.62);
        String number = text(measure, R.id.number);
        FakeMic before = mic;
        Activity again = open(MeasureActivity.class, measure::recreate);
        waitFor(() -> text(again, R.id.number).equals(number));
        assertTrue(before == mic);  // the microphone was not interrupted
    }

    @Test public void aVeryLooseSpokeGivesNoNumber() throws Exception {
        Activity measure = launch(MeasureActivity.class);
        waitFor(() -> mic != null);
        Thread.sleep(1000);
        Random rnd = new Random(8);
        short[] pcm = new short[80000];
        for (int i = 0; i < pcm.length; i++) {
            double t = (i - 33000) / 44100.0;
            pcm[i] = (short) (12 * rnd.nextGaussian() + (t < 0 ? 0 : Math.exp(-t / .3)
                    * (3000 * Math.sin(2 * Math.PI * 180 * t) + 1500 * Math.sin(2 * Math.PI * 360 * t))));
        }
        mic.play(pcm);
        waitFor(() -> text(measure, R.id.message).equals(app.getString(R.string.below_range)));
        assertEquals("–", text(measure, R.id.number));
        shot("9-loose");
    }

    @Test public void theMicrophoneIsOffWhileAScreenReaderSpeaks() throws Exception {
        UiAutomation automation = device.getUiAutomation();
        AccessibilityServiceInfo info = automation.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
        automation.setServiceInfo(info);
        try {
            waitFor(() -> app.getSystemService(AccessibilityManager.class).isTouchExplorationEnabled());
            Activity measure = launch(MeasureActivity.class);
            waitFor(() -> mic != null);
            FakeMic used = mic;
            pluck(measure, "ten-spoke-08", 351.62);
            assertEquals(app.getString(R.string.paused), text(measure, R.id.status));
            waitFor(() -> mic != used && text(measure, R.id.status).equals(app.getString(R.string.listening)));
        } finally {
            info.flags &= ~AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
            automation.setServiceInfo(info);
        }
    }

    @Test public void otherWheelsAreMarkedAsExperimental() throws Exception {
        Activity setup = launch(SetupActivity.class);
        click(setup, R.id.rear);
        shot("10-setup-rear");
        Activity measure = open(MeasureActivity.class, () -> setup.findViewById(R.id.start).performClick());
        waitFor(() -> mic != null);
        assertEquals(View.VISIBLE, measure.findViewById(R.id.experimental).getVisibility());
        shot("11-measure-rear");
        device.getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_90);
        try {
            Thread.sleep(2500);
            shot("12-landscape");
        } finally {
            device.getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_0);
            Thread.sleep(2500);  // or the next test sees its screen being replaced
        }
    }

    @Test public void aMutedMicrophoneIsReported() {
        Listener.opener = c -> mic = new FakeMic(true);
        Activity measure = launch(MeasureActivity.class);
        waitFor(() -> text(measure, R.id.status).equals(app.getString(R.string.mic_silent)));
    }

    @Test public void aMissingMicrophoneIsReportedAndCanBeRetried() {
        Listener.opener = c -> { throw new IllegalStateException("busy"); };
        Activity measure = launch(MeasureActivity.class);
        waitFor(() -> text(measure, R.id.status).equals(app.getString(R.string.mic_failed)));
        Listener.opener = c -> mic = new FakeMic(false);
        click(measure, R.id.listen);
        waitFor(() -> text(measure, R.id.status).equals(app.getString(R.string.listening)));
    }

    @Test public void leavingTheScreenStopsTheMicrophone() {
        Activity measure = launch(MeasureActivity.class);
        waitFor(() -> mic != null);
        FakeMic used = mic;
        assertTrue(used.read(new short[256]));
        device.runOnMainSync(measure::finish);
        waitFor(() -> !used.read(new short[256]));
    }

    @Test public void theRealMicrophoneOpens() {
        Listener.opener = Microphone::open;
        Activity measure = launch(MeasureActivity.class);
        try {
            Thread.sleep(1500);
        } catch (InterruptedException ignored) { }
        assertFalse(text(measure, R.id.status).equals(app.getString(R.string.mic_failed)));
    }

    // ---- helpers

    /** Plays a clip and waits for its reading. Returns the frequency. */
    private double pluck(Activity measure, String clip, double hz) throws Exception {
        try (InputStream in = device.getContext().getAssets().open("audio/" + clip + ".wav")) {
            Thread.sleep(1000);  // room noise, so that the app is ready again
            mic.play(Wav.read(in));
        }
        waitFor(() -> text(measure, R.id.hz).equals(String.format(java.util.Locale.ROOT, "%.1f Hz", hz)));
        assertEquals(String.valueOf(Math.round(Spoke.TESTED.kgf(hz))), text(measure, R.id.number));
        return hz;
    }

    private static short[] knock() {
        Random rnd = new Random(4);
        short[] pcm = new short[60000];
        for (int i = 0; i < pcm.length; i++)
            pcm[i] = (short) ((12 + (i < 33000 ? 0 : 6000 * Math.exp(-(i - 33000) / 1300.0))) * rnd.nextGaussian());
        return pcm;
    }

    private void checkZip(List<Pluck> all) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Exporter.write(PluckStore.get(app), out);
        int wavs = 0, rows = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                ByteArrayOutputStream entry = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                for (int n; (n = zip.read(b)) > 0; ) entry.write(b, 0, n);
                if (e.getName().endsWith(".wav")) wavs++;
                else {
                    String[] lines = entry.toString("UTF-8").split("\r\n");
                    rows = lines.length - 1;
                    for (String line : lines) assertEquals(line, lines[0].split(",", -1).length, line.split(",", -1).length);
                }
            }
        }
        assertEquals(all.size(), wavs);
        assertEquals(all.size(), rows);
        try (FileOutputStream f = new FileOutputStream(new File(app.getExternalFilesDir(null), "export.zip"))) {
            f.write(out.toByteArray());
        }
    }

    private Intent intent(Class<?> type) {
        return new Intent(app, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private Activity launch(Class<? extends Activity> type) {
        return open(type, () -> app.startActivity(intent(type)));
    }

    private Activity open(Class<? extends Activity> type, Runnable action) {
        Instrumentation.ActivityMonitor monitor = device.addMonitor(type.getName(), null, false);
        device.runOnMainSync(action);
        Activity a = device.waitForMonitorWithTimeout(monitor, 10_000);
        assertTrue(type.getSimpleName() + " did not open", a != null);
        device.waitForIdleSync();
        return a;
    }

    private void click(Activity a, int id) {
        device.runOnMainSync(() -> a.findViewById(id).performClick());
        device.waitForIdleSync();
    }

    private String text(Activity a, int id) {
        String[] s = new String[1];
        device.runOnMainSync(() -> s[0] = ((TextView) a.findViewById(id)).getText().toString());
        return s[0];
    }

    private static void waitFor(BooleanSupplier condition) {
        long end = System.currentTimeMillis() + 10_000;
        while (!condition.getAsBoolean()) {
            assertTrue("Timed out", System.currentTimeMillis() < end);
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) { }
        }
    }

    /** For looking at the screens afterwards: files/screens/ in the app's external storage. */
    private void shot(String name) throws Exception {
        device.waitForIdleSync();
        Thread.sleep(400);
        File dir = new File(app.getExternalFilesDir(null), "screens");
        dir.mkdirs();
        Bitmap b = device.getUiAutomation().takeScreenshot();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
