package com.spoketension.stft.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One spoke compared with a tension gauge. Later readings of that spoke get the same gap added:
 * T = app now + (gauge - app when compared), method A1 of docs/tuning_bundle_v2/TEMPERATURE_REPORT.md.
 *
 * The gauge and the plucks must belong together: same day, same temperature, nipple not turned in between.
 */
public final class Calibration {
    /** Plucks that must agree. One stray pluck would spoil every later reading; with 5 the value was within 2.3 % in 99 % of cases. */
    public static final int PLUCKS = 5;
    private static final int LATEST = 7;
    private static final double AGREE = .04;

    /** Dial readings outside this are typing mistakes. */
    private static final double DIAL_MIN = 2, DIAL_MAX = 4.5;  // mm

    public String id = "", spokeName = "";
    public long time;
    /** The settings of that moment. */
    public Spoke spoke;
    public double gaugeKgf = Double.NaN, hz = Double.NaN, celsius = Double.NaN;
    public int plucks;
    /** The dial readings in mm, separated by spaces. Empty when the tension was typed in. */
    public String dial = "";

    /** What to add to a reading of this spoke, kgf. */
    public double offset() {
        return gaugeKgf - spoke.kgf(hz);
    }

    /** With other settings it is probably another wheel. Then the whole error of the settings would end up in the gap. */
    public boolean fits(Spoke now) {
        return now.rear == spoke.rear && now.material == spoke.material
                && Math.abs(now.lengthMm - spoke.lengthMm) < .01 && Math.abs(now.diameterMm - spoke.diameterMm) < .001;
    }

    /** The spoke was turned so far since the comparison that nobody knows whether the gap still fits. */
    public boolean isOld(Pluck now) {
        return Math.abs(now.kgf / now.spoke.kgf(hz) - 1) > .20;
    }

    /**
     * The plucks among the latest good ones that agree with the newest, newest first. Enough for a comparison when there are {@link #PLUCKS}.
     * Not compared with their median: after a turn of the nipple most of them would still be from before.
     */
    public static List<Pluck> agreeing(List<Pluck> plucks) {
        List<Pluck> latest = new ArrayList<>();
        for (int i = plucks.size() - 1; i >= 0 && latest.size() < LATEST; i--)
            if (plucks.get(i).status == Pluck.Status.OK) latest.add(plucks.get(i));
        if (latest.isEmpty()) return latest;
        double newest = latest.get(0).kgf;
        latest.removeIf(p -> Math.abs(p.kgf / newest - 1) > AGREE);
        return latest;
    }

    public static double medianHz(List<Pluck> plucks) {
        return median(plucks.stream().mapToDouble(p -> p.hz).toArray());
    }

    /** The team's gauge curve, meant for 50 to 150 kgf. */
    public static double dialToKgf(double mm) {
        return 24.9188 * mm * mm - 82.7259 * mm + 98.8178;
    }

    /** "312" or "3.12" to 3.12 mm. NaN when it cannot be a dial reading. */
    public static double dialMm(String typed) {
        double v = number(typed);
        if (v > 20) v /= 100;
        return v >= DIAL_MIN && v <= DIAL_MAX ? v : Double.NaN;
    }

    /** NaN when it is not a number. */
    public static double number(String typed) {
        try {
            return Double.parseDouble(typed.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static double median(double[] v) {
        Arrays.sort(v);
        int mid = v.length / 2;
        return v.length == 0 ? Double.NaN : v.length % 2 == 1 ? v[mid] : (v[mid - 1] + v[mid]) / 2;
    }
}
