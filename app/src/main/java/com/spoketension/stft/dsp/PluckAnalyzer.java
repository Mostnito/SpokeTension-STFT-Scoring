package com.spoketension.stft.dsp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pluck sound to frequency. A line-by-line port of reference/scoring_clean.py (steps 2 to 4):
 * find the pluck, take the 6 strongest STFT peaks, follow each one, score 7 features, pick one.
 *
 * Two things are added on top of the script, and neither changes which tone it picks for the tested spoke:
 *  - pitchScale: the script's search range and pitch features are in Hz for a 263 mm, 2.0 mm steel spoke.
 *    For another spoke they are shifted to the frequencies that give the same tension. It is exactly 1 for the tested spoke.
 *  - NO_TONE, BACKGROUND, BELOW_RANGE: the script always answers, also for a knock, a humming fan or a spoke that is
 *    looser than it can read. A live microphone needs to say so. The tone itself is still reported.
 *
 * Not thread-safe: use one instance per thread.
 */
public final class PluckAnalyzer {
    /** Changes whenever the numbers could change. Saved with every reading. */
    public static final String VERSION = "stft-scoring-1";
    public static final int FS = 44100;

    static final int BLOCK = 256;
    static final double JUMP = 2.0;
    static final double MIN_RMS = .0005;
    private static final double FLOOR_X_MEDIAN = 3;

    private static final int SKIP_MS = 40, FRAME = 4096, HOP = 1024, NFFT = 16384, MAX_FRAMES = 8, MIN_FRAMES = 4, N_TONES = 6;
    private static final double TRACK = .015;

    private static final int LATE_MS = 150, MEASURE = 8192, MEASURE_NFFT = 4 * MEASURE;
    private static final double[] WEIGHTS = {1.29, .76, 1.61, .11, .17, -.06, -.50};
    private static final double HALF = .03;

    /** 30 to 200 kgf on the old front length (27 cm, 2 mm steel), as in the script: about 202 to 522 Hz. */
    private static final double F_LO = stringHz(30), F_HI = stringHz(200);

    /** On 173 real plucks 4 were below this; of knocks and noise bursts, 95 % or more were. */
    private static final double MIN_PROMINENCE_DB = 11;
    /** A plucked tone is louder after the pluck than before it. Real plucks: 8 dB or more, 6 dB when the spoke
     *  still rings from the last pluck. A steady hum: 4.5 dB or less. */
    private static final double MIN_RISE_DB = 5;
    /** Tones closer than this count as the same tone when the margin is computed. */
    private static final double SAME_TONE = .03;

    private final Fft frameFft = new Fft(NFFT), measureFft = new Fft(MEASURE_NFFT);
    private final double[] frameWindow = hann(FRAME), measureWindow = hann(MEASURE);

    /** Number of samples needed after the pluck for every measurement to be complete. */
    static final int SAMPLES_AFTER_PLUCK = ms(LATE_MS) + MEASURE;

    /**
     * @param pcm        44.1 kHz mono
     * @param pitchScale multiplies a frequency to get the frequency of the same tension on the tested spoke
     */
    public PluckResult analyze(short[] pcm, double pitchScale) {
        double[] x = new double[pcm.length];
        for (int i = 0; i < x.length; i++) x[i] = pcm[i] / 32768.0;

        int pluck = findPluck(x);
        if (pluck < 0) return PluckResult.none(PluckResult.Status.NO_PLUCK, -1);

        int start = pluck + ms(SKIP_MS);
        int frameCount = Math.min(MAX_FRAMES, Math.floorDiv(x.length - start - FRAME, HOP) + 1);
        if (frameCount < MIN_FRAMES) return PluckResult.none(PluckResult.Status.TOO_SHORT, pluck);
        double[][] frames = new double[frameCount][];
        for (int j = 0; j < frameCount; j++) frames[j] = frameSpectrum(x, start + j * HOP);

        double fLo = F_LO / pitchScale, fHi = F_HI / pitchScale;
        int lo = Math.max(2, (int) (fLo * NFFT / FS));
        int hi = Math.min(NFFT / 2 - 3, (int) Math.ceil(fHi * NFFT / FS));
        List<Track> tracks = follow(frames, lo, hi);
        if (tracks.isEmpty()) return PluckResult.none(PluckResult.Status.NO_TONE, pluck);

        double[] early = measureSpectrum(x, pluck + ms(SKIP_MS)), late = measureSpectrum(x, pluck + ms(LATE_MS));
        List<Tone> tones = score(tracks, early, late, pitchScale);
        int best = pick(tones);
        Tone chosen = tones.get(best);

        double margin = Double.POSITIVE_INFINITY;
        for (Tone t : tones)
            if (Math.abs(t.hz / chosen.hz - 1) > SAME_TONE) margin = Math.min(margin, chosen.score - t.score);

        int from = (int) (fLo / FS * MEASURE_NFFT), to = (int) (fHi / FS * MEASURE_NFFT);
        double prominence = levelDb(late, chosen.hz) - 20 * Math.log10(median(Arrays.copyOfRange(late, from, to)));

        PluckResult.Status status = prominence < MIN_PROMINENCE_DB ? PluckResult.Status.NO_TONE
                : wasThereBefore(x, pluck, late, chosen.hz) ? PluckResult.Status.BACKGROUND
                : isOvertoneOfLooseSpoke(early, late, chosen.hz, fLo) ? PluckResult.Status.BELOW_RANGE
                : PluckResult.Status.OK;
        return new PluckResult(status, pluck, chosen.hz, margin, prominence, tones,
                average(frames, lo, hi), (double) lo * FS / NFFT, (double) FS / NFFT);
    }

    /** Needs 0.19 s before the pluck. The live detector always keeps that much. */
    private boolean wasThereBefore(double[] x, int pluck, double[] late, double hz) {
        int start = pluck - BLOCK - MEASURE;
        return start >= 0 && levelDb(late, hz) - levelDb(measureSpectrum(x, start), hz) < MIN_RISE_DB;
    }

    /**
     * A spoke below about 28 kgf rings below the search range, so an overtone is found: 25 kgf would read as 100.
     * Its real tone, at a half or a third, is then at least as loud. That fits 1 of the 169 accepted real clips.
     */
    private static boolean isOvertoneOfLooseSpoke(double[] early, double[] late, double hz, double fLo) {
        for (int n = 2; n <= 3; n++)
            if (hz / n < fLo && levelDb(early, hz / n) >= levelDb(early, hz) && levelDb(late, hz / n) >= levelDb(late, hz)) return true;
        return false;
    }

    private static double[] average(double[][] frames, int lo, int hi) {
        double[] out = new double[hi - lo + 1];
        for (double[] m : frames) for (int k = lo; k <= hi; k++) out[k - lo] += m[k] / frames.length;
        return out;
    }

    // ---- step 2: pluck

    /** Sample where the loudness jumps most sharply, -1 if it never at least doubles. */
    static int findPluck(double[] x) {
        int n = x.length / BLOCK;
        if (n < 5) return -1;
        double[] rms = new double[n];
        for (int i = 0; i < n; i++) {
            double sum = 0;
            for (int k = i * BLOCK; k < (i + 1) * BLOCK; k++) sum += x[k] * x[k];
            rms[i] = Math.sqrt(sum / BLOCK);
        }
        double floor = Math.max(MIN_RMS, FLOOR_X_MEDIAN * median(rms));
        double best = 0;
        int bestBlock = 0;
        for (int i = 4; i < n; i++) {
            if (rms[i] < floor) continue;
            double ratio = jump(rms[i], Math.max(Math.max(rms[i - 4], rms[i - 3]), Math.max(rms[i - 2], rms[i - 1])));
            if (ratio > best) {
                best = ratio;
                bestBlock = i;
            }
        }
        return best >= JUMP ? bestBlock * BLOCK : -1;
    }

    static double jump(double rms, double loudestBefore) {
        return rms / (loudestBefore + 1e-4);
    }

    // ---- step 3: candidate tones

    private static final class Track {
        double hz, mag, spread, decay;
    }

    private List<Track> follow(double[][] frames, int lo, int hi) {
        double[] first = frames[0];
        List<Integer> seeds = new ArrayList<>();
        for (int k = lo; k <= hi; k++) if (isPeak(first, k)) seeds.add(k);
        seeds.sort((a, b) -> Double.compare(first[b], first[a]));

        List<Track> out = new ArrayList<>();
        for (int seed : seeds.subList(0, Math.min(N_TONES, seeds.size()))) {
            double[] hz = new double[frames.length], amp = new double[frames.length], t = new double[frames.length];
            hz[0] = peakHz(first, seed);
            amp[0] = first[seed];
            int n = 1;
            for (int j = 1; j < frames.length; j++) {
                double[] m = frames[j];
                int a = (int) (hz[n - 1] * (1 - TRACK) * NFFT / FS), b = (int) Math.ceil(hz[n - 1] * (1 + TRACK) * NFFT / FS);
                int k = a;
                for (int i = a + 1; i <= b; i++) if (m[i] > m[k]) k = i;
                if (!isPeak(m, k)) continue;
                hz[n] = peakHz(m, k);
                amp[n] = m[k];
                t[n++] = (double) (j * HOP) / FS;
            }
            hz = Arrays.copyOf(hz, n);
            double[] db = new double[n];
            for (int i = 0; i < n; i++) db[i] = 20 * Math.log10(amp[i] + 1e-12);
            Track track = new Track();
            track.hz = median(hz);
            track.mag = mean(amp, n);
            double mean = mean(hz, n), var = 0;
            for (double h : hz) var += (h - mean) * (h - mean);
            track.spread = Math.sqrt(var / n) / mean;
            track.decay = n > 1 ? slope(t, db, n) : 0;
            out.add(track);
        }
        return out;
    }

    private double[] frameSpectrum(double[] x, int start) {
        double mean = 0;
        for (int i = 0; i < FRAME; i++) mean += x[start + i];
        mean /= FRAME;
        double[] seg = new double[FRAME];
        for (int i = 0; i < FRAME; i++) seg[i] = (x[start + i] - mean) * frameWindow[i];
        return Arrays.copyOf(frameFft.magnitude(seg), NFFT / 2);
    }

    private static boolean isPeak(double[] m, int k) {
        return k > 0 && k < m.length - 1 && m[k] > m[k - 1] && m[k] >= m[k + 1];
    }

    /** Peak position between bins: a parabola through the 3 bins around k, on a log scale. */
    private static double peakHz(double[] m, int k) {
        double a = Math.log(m[k - 1] + 1e-20), b = Math.log(m[k] + 1e-20), c = Math.log(m[k + 1] + 1e-20);
        double den = a - 2 * b + c;
        double shift = Math.abs(den) >= 1e-12 ? clip(.5 * (a - c) / den, -.5, .5) : 0;
        return (k + shift) * FS / NFFT;
    }

    // ---- step 4: score and pick

    private static List<Tone> score(List<Track> tracks, double[] early, double[] late, double pitchScale) {
        int n = tracks.size(), loudest = 0;
        for (int i = 1; i < n; i++) if (tracks.get(i).mag > tracks.get(loudest).mag) loudest = i;
        double loudestDb = 20 * Math.log10(tracks.get(loudest).mag);
        double earlyDb = levelDb(early, tracks.get(loudest).hz);
        double lateMax = Double.NEGATIVE_INFINITY;
        for (Track t : tracks) lateMax = Math.max(lateMax, levelDb(late, t.hz));

        List<Tone> out = new ArrayList<>();
        for (Track t : tracks) {
            double db = 20 * Math.log10(t.mag) - loudestDb;
            double p = (t.hz * pitchScale - 450) / 100;
            double[] features = {
                    db / 10,                                          // loudness
                    (levelDb(early, 2 * t.hz) - earlyDb) / 10,        // loudness at twice the pitch
                    (levelDb(late, t.hz) - lateMax) / 10,             // loudness 150 ms after the pluck
                    clip(t.decay, -150, 50) / 50,                     // decay (positive = grows)
                    clip(100 * t.spread, 0, 3),                       // pitch variation, %
                    p, p * p                                          // pitch and pitch squared
            };
            double sum = 0;
            for (int i = 0; i < features.length; i++) sum += features[i] * WEIGHTS[i];
            out.add(new Tone(t.hz, db, sum));
        }
        return out;
    }

    /** Highest score. Then, if a tone sits at half that pitch and is at least as loud, take that one. */
    private static int pick(List<Tone> tones) {
        int best = 0;
        for (int i = 1; i < tones.size(); i++) if (tones.get(i).score > tones.get(best).score) best = i;
        Tone top = tones.get(best);
        int half = -1;
        for (int j = 0; j < tones.size(); j++) {
            Tone t = tones.get(j);
            if (Math.abs(2 * t.hz / top.hz - 1) < HALF && t.levelDb >= top.levelDb
                    && (half < 0 || t.levelDb > tones.get(half).levelDb)) half = j;
        }
        return half >= 0 ? half : best;
    }

    private double[] measureSpectrum(double[] x, int start) {
        double[] seg = new double[MEASURE];
        for (int i = 0; i < MEASURE && start + i < x.length; i++) seg[i] = x[start + i] * measureWindow[i];
        double[] mag = measureFft.magnitude(seg);
        for (int i = 0; i < mag.length; i++) mag[i] += 1e-9;
        return mag;
    }

    /** Loudest bin within 1.5 % of hz, dB. */
    private static double levelDb(double[] spectrum, double hz) {
        int a = (int) (hz * .985 / FS * MEASURE_NFFT), b = (int) (hz * 1.015 / FS * MEASURE_NFFT) + 2;
        double max = 0;
        for (int i = a; i < b; i++) max = Math.max(max, spectrum[i]);
        return 20 * Math.log10(max);
    }

    // ---- small helpers

    private static double stringHz(double kgf) {
        return Math.sqrt(kgf * 9.80665 / (Math.PI * 7850.0)) / (.002 * .27);
    }

    private static int ms(int ms) {
        return (int) (ms / 1000.0 * FS);
    }

    private static double[] hann(int n) {
        double[] w = new double[n];
        for (int i = 0; i < n; i++) w[i] = .5 - .5 * Math.cos(2 * Math.PI * i / (n - 1));
        return w;
    }

    private static double clip(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double mean(double[] v, int n) {
        double sum = 0;
        for (int i = 0; i < n; i++) sum += v[i];
        return sum / n;
    }

    static double median(double[] v) {
        double[] s = v.clone();
        Arrays.sort(s);
        int mid = s.length / 2;
        return s.length % 2 == 1 ? s[mid] : (s[mid - 1] + s[mid]) / 2;
    }

    /** Least-squares slope of y over x. */
    private static double slope(double[] x, double[] y, int n) {
        double mx = mean(x, n), my = mean(y, n), xy = 0, xx = 0;
        for (int i = 0; i < n; i++) {
            xy += (x[i] - mx) * (y[i] - my);
            xx += (x[i] - mx) * (x[i] - mx);
        }
        return xy / xx;
    }
}
