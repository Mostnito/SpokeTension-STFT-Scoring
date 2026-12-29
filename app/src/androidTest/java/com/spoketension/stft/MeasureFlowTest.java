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
import com.spoketension.stft.ui.CalibrateActivity;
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
        PluckStore.get(app).getWritableDatabase().delete("calibration", null, null);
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

    /** 24 C, five plucks, a gauge reading, and then the next plucks of that spoke and of another one. */
    @Test public void gaugeAndTemperature() throws Exception {
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("temperature", 48).commit();
        Activity setup = launch(SetupActivity.class);
        shot("20-setup-24");
        Activity measure = open(MeasureActivity.class, () -> setup.findViewById(R.id.start).performClick());
        waitFor(() -> mic != null && text(measure, R.id.status).equals(app.getString(R.string.listening)));
        assertEquals(app.getString(R.string.gauge_choose), text(measure, R.id.gauge));
        click(measure, R.id.next);
        assertEquals("FL-01", text(measure, R.id.spoke));

        for (int i = 0; i < 4; i++) again(measure, i + 1);
        Activity early = open(CalibrateActivity.class, () -> measure.findViewById(R.id.gauge).performClick());
        waitFor(() -> text(early, R.id.reading).equals(app.getString(R.string.gauge_more, 5, 4)));
        assertFalse(early.findViewById(R.id.save).isEnabled());
        device.runOnMainSync(early::finish);
        waitFor(() -> text(measure, R.id.status).equals(app.getString(R.string.listening)));
        again(measure, 5);
        assertEquals("86", text(measure, R.id.number));       // 86.02 now, 83.57 at 20 C
        assertTrue(text(measure, R.id.deviation), text(measure, R.id.deviation).contains("84"));
        shot("21-24-degrees");

        Activity gauge = open(CalibrateActivity.class, () -> measure.findViewById(R.id.gauge).performClick());
        waitFor(() -> gauge.findViewById(R.id.input).getVisibility() == View.VISIBLE);
        type(gauge, R.id.kgf, "312");
        assertFalse(gauge.findViewById(R.id.save).isEnabled());  // far from the app: a dial reading typed as kgf
        type(gauge, R.id.kgf, "");
        assertFalse(gauge.findViewById(R.id.save).isEnabled());
        click(gauge, R.id.kindDial);
        int[] fields = {R.id.a1, R.id.a2, R.id.a3, R.id.b1, R.id.b2, R.id.b3};
        String[] dial = {"316", "317", "316", "322", "320", "322"};  // FL-01 at 20 C in the trial: 88.37 kgf
        for (int i = 0; i < 6; i++) {
            assertFalse(i > 3 && !gauge.findViewById(R.id.save).isEnabled());  // one reading per side is enough
            type(gauge, fields[i], dial[i]);
        }
        shot("22-gauge");
        device.runOnMainSync(() -> {
            gauge.findViewById(R.id.b3).requestFocus();
            gauge.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(gauge.findViewById(R.id.b3), 0);
        });
        Thread.sleep(2000);
        shot("22-keyboard");
        click(gauge, R.id.save);
        waitFor(() -> text(measure, R.id.number).equals("88"));  // also the plucks from before
        waitFor(() -> text(measure, R.id.status).equals(app.getString(R.string.listening)));
        again(measure, 6);
        assertEquals("88", text(measure, R.id.number));
        assertTrue(text(measure, R.id.hz), text(measure, R.id.hz).contains("+2.3"));  // 88.37 - 86.02 = 2.35
        shot("23-adjusted");

        click(measure, R.id.next);
        assertEquals("–", text(measure, R.id.number));
        pluck(measure, "ten-spoke-08", 351.62);
        assertEquals("86", text(measure, R.id.number));  // no gauge reading for FL-02
        click(measure, R.id.previous);
        assertEquals("88", text(measure, R.id.number));
        UiAutomation automation = device.getUiAutomation();
        Activity wide = open(MeasureActivity.class, () -> automation.setRotation(UiAutomation.ROTATION_FREEZE_90));
        waitFor(() -> text(wide, R.id.number).equals("88"));
        Thread.sleep(2000);
        shot("29-landscape-24");
        Activity turned = open(MeasureActivity.class, () -> automation.setRotation(UiAutomation.ROTATION_FREEZE_0));
        waitFor(() -> text(turned, R.id.number).equals("88") && text(turned, R.id.spoke).equals("FL-01"));

        // A pluck that was made before going on to the next spoke still belongs to the spoke before.
        device.runOnMainSync(() -> turned.findViewById(R.id.spoke).performClick());
        shot("24-choose");
        device.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
        Thread.sleep(1000);
        try (InputStream in = device.getContext().getAssets().open("audio/ten-spoke-08.wav")) {
            short[] pcm = Wav.read(in);
            mic.play(pcm);
            Thread.sleep((new PluckAnalyzer().analyze(pcm, 1).pluck * 1000L) / PluckAnalyzer.FS + 200);
        }
        click(turned, R.id.next);
        waitFor(() -> rows("spoke_name = 'FL-01'") == 7);
        assertEquals(1, rows("spoke_name = 'FL-02'"));
        device.runOnMainSync(turned::finish);

        List<Pluck> all = PluckStore.IO.submit(() -> PluckStore.get(app).all()).get();
        Pluck first = all.get(7), sixth = all.get(2);
        assertEquals(88.37, first.now, .005);  // the stored rows of this session follow the gauge, like the screen
        assertEquals(86.02, first.kgf, .005);
        assertEquals(24, sixth.celsius, 0);
        assertEquals(88.37, sixth.now, .005);
        assertEquals(88.37 - 4 * .6121, sixth.at20, .006);
        assertEquals(86.02, sixth.kgf, .005);
        checkZip(all);
        open(HistoryActivity.class, () -> app.startActivity(intent(HistoryActivity.class)));
        Thread.sleep(500);
        shot("25-history");
        Activity detail = open(DetailActivity.class, () -> app.startActivity(intent(DetailActivity.class).putExtra("id", sixth.id)));
        waitFor(() -> detail.findViewById(R.id.analysis).getVisibility() == View.VISIBLE);
        shot("26-detail");

        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("length", 285).commit();
        Activity other = launch(MeasureActivity.class);
        waitFor(() -> text(other, R.id.status).equals(app.getString(R.string.listening)));
        click(other, R.id.next);
        assertTrue(text(other, R.id.message), text(other, R.id.message).contains("263"));  // another wheel: not used
        shot("28-other-settings");
        device.runOnMainSync(other::finish);
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("length", 263).commit();

        Activity last = launch(MeasureActivity.class);
        assertEquals(app.getString(R.string.no_spoke), text(last, R.id.spoke));  // never guesses the spoke
        click(last, R.id.next);
        Activity remove = open(CalibrateActivity.class, () -> last.findViewById(R.id.gauge).performClick());
        waitFor(() -> remove.findViewById(R.id.existing).getVisibility() == View.VISIBLE);
        shot("27-existing");
        click(remove, R.id.remove);
        waitFor(() -> remove.isFinishing());
        assertTrue(PluckStore.IO.submit(() -> PluckStore.get(app).calibrations()).get().isEmpty());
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
        play(clip);
        waitFor(() -> text(measure, R.id.hz).equals(String.format(java.util.Locale.ROOT, "%.1f Hz", hz)));
        assertEquals(String.valueOf(Math.round(Spoke.TESTED.kgf(hz))), text(measure, R.id.number));
        return hz;
    }

    private void play(String clip) throws Exception {
        try (InputStream in = device.getContext().getAssets().open("audio/" + clip + ".wav")) {
            Thread.sleep(1000);  // room noise, so that the app is ready again
            mic.play(Wav.read(in));
        }
    }

    /** The same clip once more, for FL-01. Waits for the row, because the screen stays the same. */
    private void again(Activity measure, int count) throws Exception {
        play("ten-spoke-08");
        waitFor(() -> rows("spoke_name = 'FL-01'") == count);
        assertTrue(text(measure, R.id.hz), text(measure, R.id.hz).startsWith("351.6 Hz"));
    }

    private long rows(String where) {
        return android.database.DatabaseUtils.queryNumEntries(PluckStore.get(app).getReadableDatabase(), "pluck", where);
    }

    private void type(Activity a, int id, String text) {
        device.runOnMainSync(() -> ((TextView) a.findViewById(id)).setText(text));
        device.waitForIdleSync();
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
                    if (e.getName().equals("plucks.csv")) rows = lines.length - 1;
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
