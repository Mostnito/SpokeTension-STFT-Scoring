package com.spoketension.stft.ui;

import android.content.Context;

import com.spoketension.stft.R;
import com.spoketension.stft.dsp.PluckResult;
import com.spoketension.stft.model.Deviation;
import com.spoketension.stft.model.Material;
import com.spoketension.stft.model.Pluck;
import com.spoketension.stft.model.Spoke;

import java.util.Locale;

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

    /** "Front · 263 mm · 2.0 mm · Steel" */
    static String spec(Context c, Spoke s) {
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

    /** "Target 110 kgf · Loose 13 (−12%)", empty when there is no reading */
    static String target(Context c, Pluck p) {
        return p.status == Pluck.Status.REJECTED ? ""
                : c.getString(R.string.target, p.target) + " · " + deviation(c, new Deviation(p.kgf, p.target));
    }

    static int color(Deviation.Band band) {
        return band == Deviation.Band.NEAR ? R.color.near : band == Deviation.Band.OFF ? R.color.off : R.color.far;
    }

    /** "97 kgf · 373.3 Hz", or that there is no number. */
    static String reading(Context c, Pluck p) {
        if (p.status == Pluck.Status.REJECTED) return c.getString(R.string.rejected);
        String s = c.getString(R.string.value_kgf, Math.round(p.kgf)) + " · " + c.getString(R.string.value_hz, hz(p.hz));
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
