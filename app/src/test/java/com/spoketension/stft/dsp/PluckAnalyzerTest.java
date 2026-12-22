package com.spoketension.stft.dsp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

public class PluckAnalyzerTest {
    private final PluckAnalyzer analyzer = new PluckAnalyzer();

    /** The point of the port: same pluck, same tones, same scores, same choice as the Python script. */
    @Test public void matchesThePythonScript() throws Exception {
        int rejected = 0, count = 0;
        for (Clips.Clip c : Clips.load()) {
            PluckResult r = analyzer.analyze(c.pcm, 1);
            count++;
            assertEquals(c.name, c.pluck, r.pluck);
            assertEquals(c.name, c.hz, r.hz, 1e-6);
            assertEquals(c.name, c.tones.length, r.tones.size());
            for (int i = 0; i < c.tones.length; i++) {
                assertEquals(c.name, c.tones[i], r.tones.get(i).hz, 1e-6);
                assertEquals(c.name, c.scores[i], r.tones.get(i).score, 1e-6);
            }
            if (r.status != PluckResult.Status.OK) rejected++;
        }
        System.out.println("parity: " + count + " clips equal, " + rejected + " rejected as not ringing");
        assertTrue(count > 0);
    }

    @Test public void findsAPureTone() {
        for (double hz : new double[]{230, 285.3, 333.3, 410, 505})
            assertEquals(hz, analyzer.analyze(pluck(hz, .1), 1).hz, .3);
    }

    @Test public void shorterSpokesAreSearchedHigher() {
        // 205 mm at 150 kgf rings near 596 Hz, above the range of the tested spoke.
        double scale = 205.0 / 263;
        assertEquals(596, analyzer.analyze(pluck(596, .1), scale).hz, .3);
    }

    @Test public void silenceIsNoPluck() {
        assertEquals(PluckResult.Status.NO_PLUCK, analyzer.analyze(new short[44100], 1).status);
        assertEquals(PluckResult.Status.NO_PLUCK, analyzer.analyze(new short[0], 1).status);
    }

    @Test public void soundThatStopsTooSoonIsTooShort() {
        short[] pcm = java.util.Arrays.copyOf(pluck(300, .1), 13056 + 6000);
        assertEquals(PluckResult.Status.TOO_SHORT, analyzer.analyze(pcm, 1).status);
    }

    @Test public void knocksDoNotRing() {
        Random rnd = new Random(1);
        int accepted = 0;
        for (int n = 0; n < 100; n++) {
            short[] pcm = new short[33000];
            for (int i = 0; i < pcm.length; i++) {
                double knock = i < 13056 ? 0 : .2 * Math.exp(-(i - 13056) / 44100.0 / .03);
                pcm[i] = (short) (32768 * (.002 + knock) * rnd.nextGaussian() * .5);
            }
            if (analyzer.analyze(pcm, 1).status == PluckResult.Status.OK) accepted++;
        }
        assertTrue("accepted " + accepted + " of 100 knocks", accepted <= 5);
    }

    /** 25 kgf rings at 190 Hz, below the search range. Its overtone at 379 Hz would read as 100 kgf. */
    @Test public void veryLooseSpokesAreNotReadAsTightOnes() {
        for (double hz = 110; hz < 200; hz += 7) {
            short[] tone = pluck(hz, .1), overtone = pluck(2 * hz, .05);
            short[] pcm = new short[20000 + tone.length];  // the live detector normally keeps this much before a pluck
            for (int i = 0; i < tone.length; i++) pcm[20000 + i] = (short) (tone[i] + overtone[i]);
            assertEquals(hz + " Hz", PluckResult.Status.BELOW_RANGE, analyzer.analyze(pcm, 1).status);
        }
    }

    @Test public void aHumIsNotASpoke() throws Exception {
        int hum = 0;
        for (Clips.Clip c : Clips.load()) {
            if (c.pluck < 8448) continue;
            short[] pcm = c.pcm.clone();
            for (int i = 0; i < pcm.length; i++)
                pcm[i] = (short) Math.max(-32768, Math.min(32767, pcm[i] + 600 * Math.sin(2 * Math.PI * 300 * i / 44100)));
            PluckResult r = analyzer.analyze(pcm, 1);
            if (r.status == PluckResult.Status.NO_PLUCK || Math.abs(r.hz / 300 - 1) > .01) continue;
            hum++;
            assertEquals(c.name, PluckResult.Status.BACKGROUND, r.status);
        }
        assertTrue(hum > 0);
    }

    @Test public void everySettingStaysInsideTheSpectrum() {
        for (double scale : new double[]{.2, .5, 1, 2, 3}) analyzer.analyze(pluck(300 / scale, .1), scale);
    }

    /** 13056 samples of faint noise, then a decaying tone. */
    static short[] pluck(double hz, double level) {
        Random rnd = new Random(7);
        short[] pcm = new short[40000];
        for (int i = 0; i < pcm.length; i++) {
            double v = .0005 * rnd.nextGaussian(), t = (i - 13056) / 44100.0;
            if (t >= 0) v += level * Math.exp(-t / .4) * Math.sin(2 * Math.PI * hz * t);
            pcm[i] = (short) Math.round(v * 32767);
        }
        return pcm;
    }
}
