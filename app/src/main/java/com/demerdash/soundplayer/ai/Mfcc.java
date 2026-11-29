package com.demerdash.soundplayer.ai;

/** 13 MFCCs (mean + standard deviation over time) describing the sound's timbre. Pure Java. */
public final class Mfcc {

    public static final int N = 13;
    private static final int FFT = 512;
    private static final int WIN = 400;
    private static final int HOP = 160;
    private static final int MELS = 40;
    private static float[][] melBank;
    private static float[] hann;

    private Mfcc() {
    }

    private static synchronized void init() {
        if (melBank != null) return;
        hann = new float[WIN];
        for (int i = 0; i < WIN; i++) hann[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (WIN - 1)));
        int bins = FFT / 2 + 1;
        melBank = new float[MELS][bins];
        double lo = mel(20), hi = mel(8000);
        double[] pts = new double[MELS + 2];
        for (int i = 0; i < pts.length; i++) pts[i] = imel(lo + (hi - lo) * i / (MELS + 1));
        for (int m = 0; m < MELS; m++) {
            for (int b = 0; b < bins; b++) {
                double f = (double) b * AudioDecoder.RATE / FFT;
                double w = 0;
                if (f >= pts[m] && f <= pts[m + 1]) w = (f - pts[m]) / (pts[m + 1] - pts[m]);
                else if (f > pts[m + 1] && f <= pts[m + 2]) w = (pts[m + 2] - f) / (pts[m + 2] - pts[m + 1]);
                melBank[m][b] = (float) w;
            }
        }
    }

    private static double mel(double f) {
        return 2595 * Math.log10(1 + f / 700);
    }

    private static double imel(double m) {
        return 700 * (Math.pow(10, m / 2595) - 1);
    }

    /** @return 2*N values: means then standard deviations (null if too little audio). */
    public static float[] stats(float[][] pieces) {
        init();
        double[] sum = new double[N];
        double[] sq = new double[N];
        int frames = 0;
        double[] re = new double[FFT];
        double[] im = new double[FFT];
        double[] melE = new double[MELS];
        for (float[] x : pieces) {
            if (x == null) continue;
            for (int start = 0; start + WIN <= x.length; start += HOP) {
                for (int i = 0; i < FFT; i++) {
                    re[i] = i < WIN ? x[start + i] * hann[i] : 0;
                    im[i] = 0;
                }
                fft(re, im);
                for (int m = 0; m < MELS; m++) {
                    double e = 0;
                    float[] w = melBank[m];
                    for (int b = 0; b < w.length; b++) if (w[b] != 0) e += w[b] * (re[b] * re[b] + im[b] * im[b]);
                    melE[m] = Math.log(e + 1e-10);
                }
                for (int k = 0; k < N; k++) {
                    double c = 0;
                    for (int m = 0; m < MELS; m++) c += melE[m] * Math.cos(Math.PI * k * (m + 0.5) / MELS);
                    sum[k] += c;
                    sq[k] += c * c;
                }
                frames++;
            }
        }
        if (frames < 5) return null;
        float[] out = new float[2 * N];
        for (int k = 0; k < N; k++) {
            double mean = sum[k] / frames;
            out[k] = (float) mean;
            out[N + k] = (float) Math.sqrt(Math.max(0, sq[k] / frames - mean * mean));
        }
        return out;
    }

    /** In-place radix-2 FFT. */
    static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i];
                re[i] = re[j];
                re[j] = t;
                t = im[i];
                im[i] = im[j];
                im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            double wr = Math.cos(ang), wi = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double cr = 1, ci = 0;
                for (int j = 0; j < len / 2; j++) {
                    int a = i + j, b = i + j + len / 2;
                    double xr = re[b] * cr - im[b] * ci;
                    double xi = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - xr;
                    im[b] = im[a] - xi;
                    re[a] += xr;
                    im[a] += xi;
                    double t = cr * wr - ci * wi;
                    ci = cr * wi + ci * wr;
                    cr = t;
                }
            }
        }
    }
}
