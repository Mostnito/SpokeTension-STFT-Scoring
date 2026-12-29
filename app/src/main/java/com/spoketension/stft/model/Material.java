package com.spoketension.stft.model;

/** Spoke material, textbook values. The density is for the string model, the rest for {@link Temperature}. */
public enum Material {
    STEEL(7850, 200e9, 11.5e-6),        // the values used in docs/tuning_bundle_v2
    ALUMINIUM(2810, 71.7e9, 23.6e-6),   // 7075 alloy
    TITANIUM(4430, 113.8e9, 8.6e-6);    // Ti-6Al-4V

    public final double density;    // kg/m^3
    public final double modulus;    // Pa
    public final double expansion;  // per C

    Material(double density, double modulus, double expansion) {
        this.density = density;
        this.modulus = modulus;
        this.expansion = expansion;
    }
}
