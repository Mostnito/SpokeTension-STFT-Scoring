package com.spoketension.stft;

import com.spoketension.stft.audio.PcmSource;
import com.spoketension.stft.dsp.PluckAnalyzer;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.Random;

/** A microphone in a quiet room, at real speed, that plays the sounds it is given. */
final class FakeMic implements PcmSource {
    private final Queue<short[]> sounds = new ArrayDeque<>();
    private final Random noise = new Random(1);
    private final boolean mute;
    private short[] sound = new short[0];
    private int position;
    private volatile boolean stopped;
    private long samples, started = System.nanoTime();

    FakeMic(boolean mute) {
        this.mute = mute;
    }

    synchronized void play(short[] pcm) {
        sounds.add(pcm);
    }

    @Override public boolean read(short[] block) {
        samples += block.length;
        long wait = samples * 1000 / PluckAnalyzer.FS - (System.nanoTime() - started) / 1_000_000;
        try {
            if (wait > 0) Thread.sleep(wait);
        } catch (InterruptedException e) {
            return false;
        }
        synchronized (this) {
            for (int i = 0; i < block.length; i++) {
                if (position == sound.length && !sounds.isEmpty()) {
                    sound = sounds.remove();
                    position = 0;
                }
                block[i] = mute ? 0 : position < sound.length ? sound[position++] : (short) (12 * noise.nextGaussian());
            }
        }
        return !stopped;
    }

    @Override public void stop() {
        stopped = true;
    }

    @Override public void release() { }

    @Override public String name() {
        return "FAKE";
    }
}
