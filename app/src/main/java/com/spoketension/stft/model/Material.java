package com.spoketension.stft.model;

/** Spoke material. Only the density matters for the string model. */
public enum Material {
    STEEL(7850),      // the value used in scoring_clean.py
    ALUMINIUM(2810),  // 7075 alloy
    TITANIUM(4430);   // Ti-6Al-4V

    public final double density; // kg/m^3

    Material(double density) {
        this.density = density;
    }
}
