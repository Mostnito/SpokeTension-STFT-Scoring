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
    public int target;
    public Status status;
    /** Name of PluckResult.Status when rejected, otherwise empty. */
    public String reason = "";
    public Warning warning = Warning.NONE;
    /** NaN when there is no reading. */
    public double hz = Double.NaN, kgf = Double.NaN, margin = Double.NaN, prominenceDb = Double.NaN;
    /** All candidate tones and their scores, separated by spaces. */
    public String candidatesHz = "", scores = "";
    public String micSource = "", phone = "", algorithm = "", appVersion = "";
}
