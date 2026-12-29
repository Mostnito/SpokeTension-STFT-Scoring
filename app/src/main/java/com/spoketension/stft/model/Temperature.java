package com.spoketension.stft.model;

/**
 * Tension at another wheel temperature: T20 = T - k (t - 20), as in docs/tuning_bundle_v2/code/temperature/to_20c.py.
 *
 * The rim grows more than the spokes when a wheel warms up, so every spoke gets tighter. The pluck already sounds higher
 * then, so the tension from the sound is right for the temperature of that moment and needs no correction. Only a
 * comparison with another temperature does, such as a target that is meant for 20 C.
 *
 * k comes from textbook values and an assumed rim, not from a fit. Tried on 3 spokes at 20 and 24 C.
 */
public final class Temperature {
    public static final double REFERENCE = 20;  // C
    /** The range of the trial. */
    public static final double TRIED_MIN = 20, TRIED_MAX = 24;

    /** Aluminium rim, 20 spokes. */
    private static final double RIM_MODULUS = 69e9, RIM_EXPANSION = 23.1e-6, RIM_AREA = 160e-6, RIM_RADIUS = .311;
    private static final int SPOKES = 20;

    private Temperature() { }

    /** Rise in tension when the whole wheel gets 1 C warmer, kgf. 0.612 for the tested spoke. */
    public static double kgfPerDegree(Spoke s) {
        double d = s.diameterMm / 1000, length = s.lengthMm / 1000;
        double stretch = s.material.modulus * Math.PI * d * d / 4;
        double rim = 2 * Math.PI * RIM_MODULUS * RIM_AREA / RIM_RADIUS, spokes = SPOKES * stretch / length;
        return stretch * (RIM_EXPANSION - s.material.expansion) * rim / (rim + spokes) / Spoke.G;
    }

    /** The tension the same spoke has at 20 C. */
    public static double to20(double kgf, Spoke s, double celsius) {
        return kgf - kgfPerDegree(s) * (celsius - REFERENCE);
    }
}
