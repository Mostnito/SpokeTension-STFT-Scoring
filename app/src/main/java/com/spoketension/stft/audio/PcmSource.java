package com.spoketension.stft.audio;

/** A running 44.1 kHz mono sound source. */
public interface PcmSource {
    /** Fills the whole block. Returns false when the source was stopped. */
    boolean read(short[] block);

    /** May be called from any thread. Makes a waiting read return. */
    void stop();

    /** Called by the reading thread when it is done. */
    void release();

    String name();
}
