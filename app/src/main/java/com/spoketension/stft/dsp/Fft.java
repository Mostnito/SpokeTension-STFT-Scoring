package com.spoketension.stft.dsp;

/** Radix-2 FFT of a real signal. Returns magnitudes only. One instance per thread. */
final class Fft {
    private final int n;
    private final double[] cos, sin, re, im;

    Fft(int n) {
        if (Integer.bitCount(n) != 1) throw new IllegalArgumentException("FFT size must be a power of two");
        this.n = n;
        cos = new double[n / 2];
        sin = new double[n / 2];
        for (int i = 0; i < n / 2; i++) {
            cos[i] = Math.cos(2 * Math.PI * i / n);
            sin[i] = Math.sin(2 * Math.PI * i / n);
        }
        re = new double[n];
        im = new double[n];
    }

    /** Magnitude of bins 0 .. n/2 (n/2 + 1 values, like numpy rfft). Input shorter than n is zero-padded. */
    double[] magnitude(double[] x) {
        int shift = Integer.numberOfLeadingZeros(n) + 1;
        for (int i = 0; i < n; i++) {
            re[Integer.reverse(i) >>> shift] = i < x.length ? x[i] : 0;
            im[i] = 0;
        }
        for (int size = 2; size <= n; size *= 2) {
            int half = size / 2, step = n / size;
            for (int start = 0; start < n; start += size) {
                for (int k = 0; k < half; k++) {
                    double wr = cos[k * step], wi = -sin[k * step];
                    int a = start + k, b = a + half;
                    double tr = re[b] * wr - im[b] * wi, ti = re[b] * wi + im[b] * wr;
                    re[b] = re[a] - tr;
                    im[b] = im[a] - ti;
                    re[a] += tr;
                    im[a] += ti;
                }
            }
        }
        double[] mag = new double[n / 2 + 1];
        for (int k = 0; k <= n / 2; k++) mag[k] = Math.sqrt(re[k] * re[k] + im[k] * im[k]);
        return mag;
    }
}
