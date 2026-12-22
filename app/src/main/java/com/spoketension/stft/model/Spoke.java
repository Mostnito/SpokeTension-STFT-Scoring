package com.spoketension.stft.model;

/** The spoke being measured, and the string model T = pi * rho * d^2 * L^2 * f^2. */
public final class Spoke {
    /** The spoke that scoring_clean.py was tested on: front wheel, steel, 2.0 mm, 263 mm vibrating length. */
    public static final Spoke TESTED = new Spoke(false, Material.STEEL, 263, 2.0);

    private static final double G = 9.80665;

    public final boolean rear;
    public final Material material;
    public final double lengthMm, diameterMm;

    public Spoke(boolean rear, Material material, double lengthMm, double diameterMm) {
        this.rear = rear;
        this.material = material;
        this.lengthMm = lengthMm;
        this.diameterMm = diameterMm;
    }

    /** kgf per Hz^2. 6.9578e-4 for the tested spoke. */
    private double k() {
        double d = diameterMm / 1000, l = lengthMm / 1000;
        return Math.PI * material.density * d * d * l * l / G;
    }

    public double kgf(double hz) {
        return k() * hz * hz;
    }

    /** Multiplies a frequency of this spoke to get the frequency of the same tension on the tested spoke. */
    public double pitchScale() {
        return Math.sqrt(k() / TESTED.k());
    }

    /** False when the settings differ from the wheel the method was checked on. */
    public boolean isTested() {
        return !rear && material == TESTED.material
                && Math.abs(lengthMm - TESTED.lengthMm) <= 10 && Math.abs(diameterMm - TESTED.diameterMm) <= .101;
    }
}
