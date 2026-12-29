package com.spoketension.stft.ui;

import android.content.Context;
import android.content.SharedPreferences;

import com.spoketension.stft.model.Material;
import com.spoketension.stft.model.Spoke;
import com.spoketension.stft.model.Temperature;

/** The last used values. */
final class Settings {
    static final int LENGTH_MIN = 150, LENGTH_MAX = 320;    // mm
    static final int DIAMETER_MIN = 20, DIAMETER_MAX = 60;  // steps of 0.05 mm: 1.0 to 3.0 mm
    static final int TARGET_MIN = 30, TARGET_MAX = 190;     // kgf, what the analyzer can read

    static final int TEMPERATURE_MIN = 0, TEMPERATURE_MAX = 100;  // steps of 0.5 C: 0 to 50 C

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

    static double celsius(int steps) {
        return steps / 2.0;
    }

    /** In steps. */
    int temperature() {
        return prefs.getInt("temperature", (int) (2 * Temperature.REFERENCE));
    }

    void saveTemperature(int steps) {
        prefs.edit().putInt("temperature", steps).putLong("temperature_time", System.currentTimeMillis()).apply();
    }

    /** When the user set the temperature, 0 if never. Unlike the other settings it is different every day. */
    long temperatureTime() {
        return prefs.getLong("temperature_time", 0);
    }

    int target() {
        return prefs.getInt("target", 110);
    }

    void saveTarget(int kgf) {
        prefs.edit().putInt("target", kgf).apply();
    }
}
