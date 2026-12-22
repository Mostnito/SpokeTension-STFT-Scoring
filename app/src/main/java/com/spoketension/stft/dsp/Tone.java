package com.spoketension.stft.dsp;

/** One candidate tone of a pluck. */
public final class Tone {
    public final double hz;       // median frequency over the STFT frames
    public final double levelDb;  // mean peak height, 0 dB = the loudest candidate
    public final double score;    // features x weights, higher is better

    Tone(double hz, double levelDb, double score) {
        this.hz = hz;
        this.levelDb = levelDb;
        this.score = score;
    }
}
