package com.spoketension.stft.ui;

import android.content.Context;

import com.spoketension.stft.R;
import com.spoketension.stft.dsp.PluckResult;
import com.spoketension.stft.model.Deviation;
import com.spoketension.stft.model.Material;
import com.spoketension.stft.model.Pluck;
import com.spoketension.stft.model.Spoke;
import com.spoketension.stft.model.Temperature;

import java.util.Locale;
import java.util.StringJoiner;

/** How values are written, the same on every screen. */
final class Texts {
    private Texts() { }

    static String hz(double hz) {
        return String.format(Locale.ROOT, "%.1f", hz);
    }

    static String length(Context c, double mm) {
        return c.getString(R.string.value_mm, String.valueOf(Math.round(mm)));
    }

    static String diameter(Context c, double mm) {
        return c.getString(R.string.value_mm, diameterNumber(mm));
    }

    /** 2.0, but 1.85 */
    static String diameterNumber(double mm) {
        String s = String.format(Locale.ROOT, "%.2f", mm);
        return s.endsWith("0") ? s.substring(0, s.length() - 1) : s;
    }

    /** 24, but 24.5 */
    static String celsiusNumber(double celsius) {
        return celsius == Math.rint(celsius) ? String.valueOf((int) celsius) : String.format(Locale.ROOT, "%.1f", celsius);
    }

    static String celsius(Context c, double celsius) {
        return c.getString(R.string.value_c, celsiusNumber(celsius));
    }

    static String kgf(double kgf) {
        return String.format(Locale.ROOT, "%.1f", kgf);
    }

    /** +3.2 or −0.8 */
    static String signed(double kgf) {
        String s = kgf(Math.abs(kgf));
        return s.equals("0.0") ? s : (kgf < 0 ? "−" : "+") + s;
    }

    /** "Front · 263 mm · 2.0 mm · Steel · 24 °C" */
    static String spec(Context c, Spoke s, double celsius) {
        String spec = spec(c, s);
        return Double.isNaN(celsius) ? spec : spec + " · " + celsius(c, celsius);
    }

    private static String spec(Context c, Spoke s) {
        int material = s.material == Material.ALUMINIUM ? R.string.aluminium
                : s.material == Material.TITANIUM ? R.string.titanium : R.string.steel;
        return c.getString(R.string.spec, c.getString(s.rear ? R.string.rear_short : R.string.front),
                length(c, s.lengthMm), diameter(c, s.diameterMm), c.getString(material));
    }

    /** "Loose 13 (−12%)" */
    static String deviation(Context c, Deviation d) {
        int percent = d.percent();
        String p = (percent > 0 ? "+" : percent < 0 ? "−" : "") + Math.abs(percent) + "%";
        if (d.band() == Deviation.Band.NEAR) return c.getString(R.string.near, p);
        return c.getString(d.difference() < 0 ? R.string.loose : R.string.tight, Math.abs(d.difference()), p);
    }

    static Deviation deviation(Pluck p, int target) {
        return new Deviation(p.comparable(), target);
    }

    /** The reading and its target are only written out at 20 °C when that is not the temperature of the pluck anyway. */
    static boolean converted(double celsius) {
        return !Double.isNaN(celsius) && celsius != Temperature.REFERENCE;
    }

    static String target(Context c, int target, double celsius) {
        return c.getString(converted(celsius) ? R.string.target_20 : R.string.target, target);
    }

    /** "At 20 °C: 88 kgf · Loose 22 (−20%)", or without the first part when the wheel was at 20 °C */
    static String compared(Context c, Pluck p, int target) {
        Deviation d = deviation(p, target);
        return converted(p.celsius) ? c.getString(R.string.at_20, d.kgf) + " · " + deviation(c, d) : deviation(c, d);
    }

    /** "Sound 87.7 kgf · gauge +3.2 · to 20 °C −2.4": how the numbers came about. Empty when nothing was added. */
    static String steps(Context c, Pluck p) {
        StringJoiner s = new StringJoiner(" · ");
        s.setEmptyValue("");
        if (p.status == Pluck.Status.REJECTED) return "";
        if (!Double.isNaN(p.offset)) s.add(c.getString(R.string.step_gauge, signed(p.offset)));
        if (converted(p.celsius)) s.add(c.getString(R.string.step_20, signed(p.at20 - p.now)));
        return s.length() == 0 ? "" : c.getString(R.string.step_sound, kgf(p.kgf)) + " · " + s;
    }

    /** "Target 110 kgf · Loose 13 (−12%)", empty when there is no reading */
    static String target(Context c, Pluck p) {
        return p.status == Pluck.Status.REJECTED ? "" : target(c, p.target, Double.NaN) + " · " + compared(c, p, p.target);
    }

    static int color(Deviation.Band band) {
        return band == Deviation.Band.NEAR ? R.color.near : band == Deviation.Band.OFF ? R.color.off : R.color.far;
    }

    /** "FL-01 · 97 kgf · 373.3 Hz", or that there is no number. */
    static String reading(Context c, Pluck p) {
        String name = p.spokeName.isEmpty() ? "" : p.spokeName + " · ";
        if (p.status == Pluck.Status.REJECTED) return name + c.getString(R.string.rejected);
        String s = name + c.getString(R.string.value_kgf, Math.round(p.now)) + " · " + c.getString(R.string.value_hz, hz(p.hz));
        return p.status == Pluck.Status.RETRIED ? s + " · " + c.getString(R.string.retried) : s;
    }

    /** The message that belongs to a pluck, 0 if there is none. */
    static int message(Pluck p) {
        if (p.status == Pluck.Status.REJECTED) {
            switch (PluckResult.Status.valueOf(p.reason)) {
                case TOO_SHORT: return R.string.too_short;
                case NO_TONE: return R.string.no_tone;
                case BACKGROUND: return R.string.background;
                case BELOW_RANGE: return R.string.below_range;
                default: return R.string.no_pluck;
            }
        }
        switch (p.warning) {
            case UNSURE: return R.string.unsure;
            case JUMP: return R.string.jump;
            default: return 0;
        }
    }
}
