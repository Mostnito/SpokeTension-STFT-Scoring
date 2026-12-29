package com.spoketension.stft.model;

/** One pluck, exactly as it is stored. Every pluck is kept, also the ones that do not count. */
public final class Pluck {
    public enum Status {
        OK,
        REJECTED,  // the app could not read it
        RETRIED    // the user pressed Retry
    }

    public enum Warning {
        NONE,
        UNSURE,  // two tones were almost equally likely
        JUMP     // far from the previous reading
    }

    public String id, session;
    public long time;
    public Spoke spoke;
    /** Such as "FL-01". Empty when the user did not say which spoke it was. */
    public String spokeName = "";
    /** Wheel temperature. NaN for plucks from before version 1.1. */
    public double celsius = Double.NaN;
    public int target;
    public Status status;
    /** Name of PluckResult.Status when rejected, otherwise empty. */
    public String reason = "";
    public Warning warning = Warning.NONE;
    /** NaN when there is no reading. kgf is what the sound says, before {@link #correct}. */
    public double hz = Double.NaN, kgf = Double.NaN, margin = Double.NaN, prominenceDb = Double.NaN;
    /** All candidate tones and their scores, separated by spaces. */
    public String candidatesHz = "", scores = "";
    /** Gap to the gauge that was added, NaN when this spoke was never compared with one. */
    public double offset = Double.NaN;
    /** The tension at the temperature of the pluck, and what it is at 20 C. at20 is NaN when the temperature is unknown. */
    public double now = Double.NaN, at20 = Double.NaN;
    public String micSource = "", phone = "", algorithm = "", appVersion = "";

    /** Works out now and at20 from kgf. */
    public void correct(double offset) {
        this.offset = offset;
        now = Math.max(0, Double.isNaN(offset) ? kgf : kgf + offset);
        at20 = Temperature.to20(now, spoke, celsius);
    }

    /** The tension to compare with the target: at 20 C if possible. */
    public double comparable() {
        return Double.isNaN(at20) ? now : at20;
    }
}
