package com.demerdash.soundplayer.ai;

import android.content.Context;

import com.demerdash.soundplayer.model.Song;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Listens to one song: YAMNet on ~60 s of audio, Whisper on the parts with a voice, MFCC for timbre. */
public final class Analyzer {

    private static final int PIECES = 6;
    private static final long PIECE_MS = 10000;
    private static final int MAX_VOICE_FRAMES = 30;
    private static final int MIN_VOICE_FRAMES = 4;
    /** A frame counts as "voice" (YAMNet speech/singing score); voices under music often score only 0.2-0.4. */
    private static final float VOICED = 0.2f;
    /** Frames given to Whisper. */
    private static final float WHISPER_VOICE = 0.15f;

    private final Context ctx;
    private final Yamnet yamnet;
    private final NativeAi whisper;
    private final int threads;

    public Analyzer(Context c, Yamnet y, NativeAi w) {
        ctx = c;
        yamnet = y;
        whisper = w;
        threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
    }

    public boolean hasLanguage() {
        return whisper != null;
    }

    static long[] starts(long durationMs) {
        if (durationMs <= PIECES * PIECE_MS + 10000) {
            long n = Math.max(1, Math.min(PIECES, durationMs / PIECE_MS));
            long[] s = new long[(int) n];
            for (int i = 0; i < n; i++) s[i] = i * PIECE_MS;
            return s;
        }
        long a = durationMs / 10;
        long b = durationMs * 85 / 100 - PIECE_MS;
        long[] s = new long[PIECES];
        for (int i = 0; i < PIECES; i++) s[i] = a + (b - a) * i / (PIECES - 1);
        return s;
    }

    public AiRecord analyze(Song song) {
        AiRecord r = new AiRecord();
        r.id = song.id;
        r.sig = AiIndex.sig(song);
        long dur = song.duration > 0 ? song.duration : AudioDecoder.durationMs(ctx, song.uri);
        float[][] pieces = AudioDecoder.decode(ctx, song.uri, starts(dur), PIECE_MS);
        if (pieces == null) return r;

        final List<float[]> frameScores = new ArrayList<>();
        final List<float[]> framePcm = new ArrayList<>();
        float[] mean = new float[Yamnet.CLASSES];
        for (float[] p : pieces) {
            if (p == null) continue;
            for (int off = 0; off + Yamnet.FRAME <= p.length; off += Yamnet.FRAME) {
                float[] s = yamnet.classify(p, off);
                frameScores.add(s);
                framePcm.add(Arrays.copyOfRange(p, off, off + Yamnet.FRAME));
                for (int i = 0; i < mean.length; i++) mean[i] += s[i];
            }
        }
        int n = frameScores.size();
        r.frames = n;
        if (n == 0) return r;
        for (int i = 0; i < mean.length; i++) mean[i] /= n;
        r.scores = mean;
        r.mfcc = Mfcc.stats(pieces);

        int voiced = 0, talk = 0;
        final float[] voice = new float[n];
        for (int i = 0; i < n; i++) {
            float[] s = frameScores.get(i);
            voice[i] = AiGroups.voice(s);
            if (voice[i] >= VOICED) voiced++;
            if (AiGroups.talking(s)) talk++;
        }
        r.vocal = voiced / (float) n;
        r.speech = voiced == 0 ? 0 : talk / (float) voiced;

        if (whisper != null) {
            List<Integer> idx = new ArrayList<>();
            for (int i = 0; i < n; i++) if (voice[i] >= WHISPER_VOICE) idx.add(i);
            if (idx.size() >= MIN_VOICE_FRAMES) {
                Collections.sort(idx, new Comparator<Integer>() {
                    @Override
                    public int compare(Integer a, Integer b) {
                        return Float.compare(voice[b], voice[a]);
                    }
                });
                List<Integer> use = new ArrayList<>(idx.subList(0, Math.min(MAX_VOICE_FRAMES, idx.size())));
                Collections.sort(use);
                float[] pcm = new float[use.size() * Yamnet.FRAME];
                for (int k = 0; k < use.size(); k++) System.arraycopy(framePcm.get(use.get(k)), 0, pcm, k * Yamnet.FRAME, Yamnet.FRAME);
                float[] probs = whisper.detect(pcm, threads);
                if (probs != null) top3(r, probs);
            }
        }
        return r;
    }

    private void top3(AiRecord r, float[] p) {
        int[] best = {-1, -1, -1};
        for (int i = 0; i < p.length; i++) {
            for (int k = 0; k < 3; k++) {
                if (best[k] < 0 || p[i] > p[best[k]]) {
                    for (int j = 2; j > k; j--) best[j] = best[j - 1];
                    best[k] = i;
                    break;
                }
            }
        }
        List<String> codes = new ArrayList<>();
        List<Float> probs = new ArrayList<>();
        for (int b : best) {
            if (b < 0 || whisper.code(b) == null) continue;
            codes.add(whisper.code(b));
            probs.add(p[b]);
        }
        r.langs = codes.toArray(new String[0]);
        r.langProbs = new float[probs.size()];
        for (int i = 0; i < probs.size(); i++) r.langProbs[i] = probs.get(i);
    }

    private static String[] labels;

    /** Loads YAMNet's class names (for logs). */
    public static synchronized void loadLabels(Context c) {
        if (labels != null) return;
        List<String> l = new ArrayList<>();
        try {
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(c.getAssets().open("yamnet_labels.txt"), "UTF-8"));
            for (String line; (line = br.readLine()) != null; ) l.add(line);
            br.close();
        } catch (Exception ignored) {
        }
        labels = l.toArray(new String[0]);
    }

    public static String describe(AiRecord r) {
        StringBuilder b = new StringBuilder();
        b.append("frames=").append(r.frames).append(" vocal=").append(String.format(java.util.Locale.US, "%.2f", r.vocal))
                .append(" speech=").append(String.format(java.util.Locale.US, "%.2f", r.speech)).append(" lang=");
        if (r.langs == null) b.append("none");
        else for (int i = 0; i < r.langs.length; i++)
            b.append(i > 0 ? "," : "").append(r.langs[i]).append(String.format(java.util.Locale.US, "(%.2f)", r.langProbs[i]));
        b.append(" groups=").append(AiGroups.keys(r));
        if (r.scores != null && labels != null && labels.length == r.scores.length) {
            b.append(" top=");
            boolean[] used = new boolean[r.scores.length];
            for (int k = 0; k < 6; k++) {
                int best = -1;
                for (int i = 0; i < r.scores.length; i++) if (!used[i] && (best < 0 || r.scores[i] > r.scores[best])) best = i;
                used[best] = true;
                b.append(k > 0 ? "," : "").append(labels[best]).append(String.format(java.util.Locale.US, "(%.2f)", r.scores[best]));
            }
        }
        return b.toString();
    }
}
