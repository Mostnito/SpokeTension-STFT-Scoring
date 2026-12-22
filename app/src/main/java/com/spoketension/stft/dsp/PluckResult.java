package com.spoketension.stft.dsp;

import java.util.Collections;
import java.util.List;

/** What the analyzer found in one recording. */
public final class PluckResult {
    public enum Status {
        OK,
        NO_PLUCK,   // no sudden jump in loudness
        TOO_SHORT,  // the sound stops too soon after the pluck
        NO_TONE,    // there was a sound, but nothing kept ringing (a knock, not a spoke)
        BACKGROUND, // the tone was already there before the pluck (a fan, a motor)
        BELOW_RANGE // an overtone: the real tone is below the search range, so the spoke is very loose
    }

    public final Status status;
    /** Sample index of the pluck, -1 if none. */
    public final int pluck;
    /** Chosen frequency. NaN when there are no candidates. Also filled in when the tone was refused, for research. */
    public final double hz;
    /** Score of the chosen tone minus the best score of any clearly different tone. Small = unsure. */
    public final double margin;
    /** How far the chosen tone stands above the rest of the search range 150 ms after the pluck, dB. */
    public final double prominenceDb;
    public final List<Tone> tones;
    /** Average spectrum of the STFT frames inside the search range, for the chart. */
    public final double[] spectrum;
    public final double spectrumStartHz, spectrumStepHz;

    PluckResult(Status status, int pluck, double hz, double margin, double prominenceDb, List<Tone> tones,
                double[] spectrum, double spectrumStartHz, double spectrumStepHz) {
        this.status = status;
        this.pluck = pluck;
        this.hz = hz;
        this.margin = margin;
        this.prominenceDb = prominenceDb;
        this.tones = Collections.unmodifiableList(tones);
        this.spectrum = spectrum;
        this.spectrumStartHz = spectrumStartHz;
        this.spectrumStepHz = spectrumStepHz;
    }

    static PluckResult none(Status status, int pluck) {
        return new PluckResult(status, pluck, Double.NaN, Double.NaN, Double.NaN, Collections.emptyList(), new double[0], 0, 1);
    }
}
