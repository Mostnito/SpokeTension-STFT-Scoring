package com.spoketension.stft.audio;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import com.spoketension.stft.dsp.PluckAnalyzer;

/** The phone microphone with as little processing as the phone allows. */
public final class Microphone implements PcmSource {
    private static final int[] SOURCES = {
            MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC};
    private static final String[] NAMES = {"UNPROCESSED", "VOICE_RECOGNITION", "MIC"};

    private final AudioRecord record;
    private final String name;
    private volatile boolean stopped;

    private Microphone(AudioRecord record, String name) {
        this.record = record;
        this.name = name;
    }

    /** Needs the RECORD_AUDIO permission. Throws IllegalStateException when no microphone can be opened. */
    @SuppressLint("MissingPermission")
    public static PcmSource open(Context context) {
        int minimum = AudioRecord.getMinBufferSize(PluckAnalyzer.FS, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bytes = Math.max(minimum, PluckAnalyzer.FS * 2);  // one second, so that analysing a pluck never loses sound
        AudioManager manager = context.getSystemService(AudioManager.class);
        boolean unprocessed = "true".equals(manager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED));
        RuntimeException failure = null;
        for (int i = unprocessed ? 0 : 1; i < SOURCES.length; i++) {
            AudioRecord r = null;
            try {
                r = new AudioRecord(SOURCES[i], PluckAnalyzer.FS, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bytes);
                r.startRecording();
                if (r.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) return new Microphone(r, NAMES[i]);
            } catch (RuntimeException e) {
                failure = e;
            }
            if (r != null) r.release();
        }
        throw new IllegalStateException("No microphone available", failure);
    }

    @Override public boolean read(short[] block) {
        for (int done = 0; done < block.length; ) {
            if (stopped) return false;
            int n = record.read(block, done, block.length - done);
            if (stopped) return false;
            if (n <= 0) throw new IllegalStateException("Microphone read failed: " + n);
            done += n;
        }
        return true;
    }

    @Override public synchronized void stop() {
        if (stopped) return;
        stopped = true;
        try {
            record.stop();
        } catch (IllegalStateException ignored) {
            // The system had already stopped it.
        }
    }

    @Override public void release() {
        stop();
        record.release();
    }

    @Override public String name() {
        return name;
    }
}
