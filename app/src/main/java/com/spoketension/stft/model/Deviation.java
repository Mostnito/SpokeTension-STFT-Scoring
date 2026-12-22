package com.spoketension.stft.model;

/** Distance from the target. Works on whole kgf and whole percent, so the colour always agrees with the text. */
public final class Deviation {
    public enum Band { NEAR, OFF, FAR }

    public final int kgf, target;

    public Deviation(double kgf, int target) {
        this.kgf = (int) Math.round(kgf);
        this.target = target;
    }

    public int difference() {
        return kgf - target;
    }

    public int percent() {
        return Integer.signum(difference()) * (int) Math.round(100.0 * Math.abs(difference()) / target);
    }

    /** Green up to 10 %, amber up to 20 %, red beyond. */
    public Band band() {
        int p = Math.abs(percent());
        return p <= 10 ? Band.NEAR : p <= 20 ? Band.OFF : Band.FAR;
    }
}
