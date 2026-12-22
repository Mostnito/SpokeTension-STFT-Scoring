package com.spoketension.stft.ui;

import android.content.Context;
import android.content.SharedPreferences;

import com.spoketension.stft.model.Material;
import com.spoketension.stft.model.Spoke;

/** The last used values. */
final class Settings {
    static final int LENGTH_MIN = 150, LENGTH_MAX = 320;    // mm
    static final int DIAMETER_MIN = 20, DIAMETER_MAX = 60;  // steps of 0.05 mm: 1.0 to 3.0 mm
    static final int TARGET_MIN = 30, TARGET_MAX = 190;     // kgf, what the analyzer can read

    private final SharedPreferences prefs;

    Settings(Context context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static double diameterMm(int steps) {
        return steps * 5 / 100.0;
    }

    static int diameterSteps(double mm) {
        return (int) Math.round(mm * 20);
    }

    Spoke spoke() {
        return new Spoke(prefs.getBoolean("rear", false),
                Material.valueOf(prefs.getString("material", Spoke.TESTED.material.name())),
                prefs.getInt("length", (int) Spoke.TESTED.lengthMm),
                diameterMm(prefs.getInt("diameter", diameterSteps(Spoke.TESTED.diameterMm))));
    }

    void save(Spoke s) {
        prefs.edit().putBoolean("rear", s.rear).putString("material", s.material.name())
                .putInt("length", (int) s.lengthMm).putInt("diameter", diameterSteps(s.diameterMm)).apply();
    }

    int target() {
        return prefs.getInt("target", 110);
    }

    void saveTarget(int kgf) {
        prefs.edit().putInt("target", kgf).apply();
    }
}
