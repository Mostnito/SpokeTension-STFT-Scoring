package com.spoketension.stft.dsp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class LiveDetectorTest {
    private final PluckAnalyzer analyzer = new PluckAnalyzer();

    static List<short[]> run(LiveDetector d, short[] pcm) {
        List<short[]> out = new ArrayList<>();
        short[] block = new short[LiveDetector.BLOCK];
        for (int i = 0; i + block.length <= pcm.length; i += block.length) {
            System.arraycopy(pcm, i, block, 0, block.length);
            short[] cut = d.feed(block);
            if (cut != null) out.add(cut);
        }
        return out;
    }

    /** 1.5 s of the clip's own background (the part just before the pluck, repeated), then the clip from there on. */
    private static short[] stream(short[] clip, int pluck) {
        boolean early = pluck < 6000;  // app recordings with a very short lead-in; MP3s start with 3328 empty samples
        int from = early ? 0 : Math.max(3328, pluck - 4096 - 1536);
        int length = pluck - (early ? 512 : 1536) - from;
        short[] out = new short[66048 + clip.length - from + 22050];
        for (int i = 0; i < 66048; i++) out[i] = clip[from + i % length];
        System.arraycopy(clip, from, out, 66048, clip.length - from);
        return out;
    }

    @Test public void realClipsGiveTheSameToneLive() throws Exception {
        int same = 0, none = 0, other = 0;
        StringBuilder notes = new StringBuilder();
        List<Clips.Clip> clips = Clips.load();
        for (Clips.Clip c : clips) {
            List<short[]> cuts = run(new LiveDetector(), stream(c.pcm, c.pluck));
            boolean match = false;
            for (short[] cut : cuts) match |= Math.abs(analyzer.analyze(cut, 1).hz / c.hz - 1) < .01;
            if (match) same++;
            else if (cuts.isEmpty()) { none++; notes.append(' ').append(c.name).append("(not heard)"); }
            else { other++; notes.append(' ').append(c.name).append(String.format("(%.0f, not %.0f)", analyzer.analyze(cuts.get(0), 1).hz, c.hz)); }
        }
        System.out.println("live: same " + same + ", not heard " + none + ", other tone " + other + notes);
        assertTrue(notes.toString(), same >= .9 * clips.size());
    }

    @Test public void oneRecordingPerPluck() {
        double[] hz = {300, 320, 340, 360};
        short[] pcm = new short[44100 * 6];
        Random rnd = new Random(3);
        for (int i = 0; i < pcm.length; i++) {
            double v = .0005 * rnd.nextGaussian();
            for (int n = 0; n < hz.length; n++) {
                double t = i / 44100.0 - 1 - .85 * n;
                if (t >= 0) v += .1 * Math.exp(-t / .15) * Math.sin(2 * Math.PI * hz[n] * t);
            }
            pcm[i] = (short) Math.round(v * 32767);
        }
        List<short[]> cuts = run(new LiveDetector(), pcm);
        assertEquals(hz.length, cuts.size());
        for (int n = 0; n < hz.length; n++) assertEquals(hz[n], analyzer.analyze(cuts.get(n), 1).hz, .5);
    }

    @Test public void aMicrophoneThatStartsSilentIsNotAPluck() {
        Random rnd = new Random(6);
        short[] pcm = new short[44100 * 3];
        for (int i = 44100; i < pcm.length; i++) pcm[i] = (short) (100 * rnd.nextGaussian());
        assertEquals(0, run(new LiveDetector(), pcm).size());
    }

    @Test public void backgroundNoiseIsIgnored() {
        Random rnd = new Random(5);
        short[] pcm = new short[44100 * 20];
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (100 * rnd.nextGaussian());
        assertEquals(0, run(new LiveDetector(), pcm).size());
    }

    @Test public void aPluckAtTheEndOfTheWaitIsStillComplete() {
        for (short[] cut : run(new LiveDetector(), PluckAnalyzerTest.pluck(300, .1))) {
            PluckResult r = analyzer.analyze(cut, 1);
            assertTrue(cut.length - r.pluck >= PluckAnalyzer.SAMPLES_AFTER_PLUCK);
        }
    }
}
