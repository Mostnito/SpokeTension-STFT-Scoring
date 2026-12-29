package com.spoketension.stft.dsp;

import java.util.ArrayList;
import java.util.List;

/**
 * Cuts a running microphone stream into one recording per pluck.
 * It uses the same jump rule as the analyzer, so the analyzer finds the same pluck again in the cut recording
 * (and so does the Python script when it is run on an exported file).
 */
public final class LiveDetector {
    public static final int BLOCK = PluckAnalyzer.BLOCK;

    private static final int BEFORE = blocks(.70);      // kept before the pluck
    private static final int BEFORE_MIN = blocks(.35);  // needed first: as long as AFTER, so that the median stays the background
    private static final int AFTER = PluckAnalyzer.SAMPLES_AFTER_PLUCK / BLOCK + 2;
    private static final int AFTER_TRIGGER_MAX = blocks(1.0);
    private static final int WARM_UP = blocks(.20);     // the microphone may click when it opens
    private static final int REST = blocks(.10);        // the phone starts to vibrate
    private static final double X_BACKGROUND = 4;       // a pluck is this much louder than the background

    private final List<short[]> audio = new ArrayList<>();
    private final List<Double> rms = new ArrayList<>();
    private int skip = WARM_UP;
    private int trigger = -1, sharpest;
    private double sharpestJump;

    /** Feed the next BLOCK samples (copied). Returns the recording when a pluck is complete, otherwise null. */
    public short[] feed(short[] block) {
        if (block.length != BLOCK) throw new IllegalArgumentException("Expected " + BLOCK + " samples");
        double sum = 0;
        for (short s : block) sum += (s / 32768.0) * (s / 32768.0);
        double level = Math.sqrt(sum / BLOCK);
        if (level == 0 && trigger < 0) {
            // Digital silence: the microphone is not delivering sound yet. When it starts, that jump is not a pluck.
            audio.clear();
            rms.clear();
            skip = Math.max(skip, WARM_UP);
            return null;
        }
        if (skip > 0) {
            skip--;
            return null;
        }
        int now = audio.size();
        double jump = 0;
        if (now >= BEFORE_MIN) {
            double before = 0;
            for (int i = now - 4; i < now; i++) before = Math.max(before, rms.get(i));
            jump = PluckAnalyzer.jump(level, before);
        }

        if (trigger < 0 && jump >= PluckAnalyzer.JUMP && level >= Math.max(PluckAnalyzer.MIN_RMS, X_BACKGROUND * background())) {
            trigger = now;
            sharpestJump = 0;
        }
        audio.add(block.clone());
        rms.add(level);
        if (trigger < 0) {
            if (audio.size() > BEFORE) {
                audio.remove(0);
                rms.remove(0);
            }
            return null;
        }
        if (jump > sharpestJump) {
            sharpestJump = jump;
            sharpest = now;
        }
        if (now - sharpest < AFTER && now - trigger < AFTER_TRIGGER_MAX) return null;

        short[] out = new short[audio.size() * BLOCK];
        for (int i = 0; i < audio.size(); i++) System.arraycopy(audio.get(i), 0, out, i * BLOCK, BLOCK);
        audio.clear();
        rms.clear();
        trigger = -1;
        skip = REST;
        return out;
    }

    private double background() {
        double[] v = new double[rms.size()];
        for (int i = 0; i < v.length; i++) v[i] = rms.get(i);
        return PluckAnalyzer.median(v);
    }

    private static int blocks(double seconds) {
        return (int) Math.round(seconds * PluckAnalyzer.FS / BLOCK);
    }
}
    