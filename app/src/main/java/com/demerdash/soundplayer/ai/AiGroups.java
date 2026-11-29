package com.demerdash.soundplayer.ai;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns AI records into groups (language, style, mood, sound) and ranks songs by similarity. Pure Java. */
public final class AiGroups {

    public static final String LANG = "lang:";
    public static final String STYLE = "style:";
    public static final String MOOD = "mood:";
    public static final String SOUND = "sound:";

    public static final float MIN_VOCAL = 0.08f;
    public static final float MIN_LANG_PROB = 0.40f;
    static final float MIN_STYLE = 0.035f;
    static final float MIN_MOOD = 0.04f;

    /** YAMNet classes that are a human voice. */
    static final int[] VOICE = {0, 1, 2, 3, 24, 25, 27, 29, 31};
    static final int SPEECH = 0;
    static final int SINGING = 24;
    static final int MUSIC = 132;

    /** Style key -> YAMNet genre classes it covers. Order = display order. */
    public static final LinkedHashMap<String, int[]> STYLES = new LinkedHashMap<>();
    public static final LinkedHashMap<String, int[]> MOODS = new LinkedHashMap<>();

    static {
        STYLES.put("pop", new int[]{211});
        STYLES.put("middle_eastern", new int[]{229});
        STYLES.put("hiphop", new int[]{212, 31, 213});
        STYLES.put("rock", new int[]{214, 215, 216, 217, 218, 219, 220});
        STYLES.put("rnb", new int[]{221, 222, 227});
        STYLES.put("electronic", new int[]{234, 235, 236, 237, 238, 239, 240, 242, 231, 269});
        STYLES.put("classical", new int[]{232, 233, 179});
        STYLES.put("jazz", new int[]{230, 225, 246});
        STYLES.put("latin", new int[]{243, 244, 245});
        STYLES.put("folk", new int[]{228, 224, 226, 259});
        STYLES.put("african", new int[]{251, 252});
        STYLES.put("asian", new int[]{255, 256, 257});
        STYLES.put("religious", new int[]{253, 254, 27, 28});
        STYLES.put("reggae", new int[]{223, 258});
        STYLES.put("ambient", new int[]{241, 248});
        STYLES.put("kids", new int[]{247, 266});
        MOODS.put("happy", new int[]{271});
        MOODS.put("sad", new int[]{272});
        MOODS.put("tender", new int[]{273});
        MOODS.put("exciting", new int[]{274});
        MOODS.put("angry", new int[]{275});
    }

    private AiGroups() {
    }

    /** Per-frame voice score. */
    static float voice(float[] s) {
        float v = 0;
        for (int i : VOICE) v = Math.max(v, s[i]);
        return v;
    }

    /** True when a frame is mostly talking (podcast, news, recitation without music). */
    static boolean talking(float[] s) {
        return s[SPEECH] >= 0.5f && s[SPEECH] > s[SINGING] * 1.5f && s[MUSIC] < 0.45f;
    }

    /** Whisper only runs when enough frames contain a voice, so a confident answer is trusted. */
    public static String language(AiRecord r) {
        if (r == null || r.topLang() == null || r.topLangProb() < MIN_LANG_PROB) return null;
        return r.topLang();
    }

    public static String sound(AiRecord r) {
        if (r == null || r.frames == 0 || r.scores == null) return null;
        if (r.vocal < MIN_VOCAL && language(r) == null) return "instrumental";
        if (r.speech >= 0.5f) return "speech";
        return "vocals";
    }

    private static float groupScore(AiRecord r, int[] classes) {
        float m = 0;
        for (int c : classes) m = Math.max(m, r.scores[c]);
        return m;
    }

    /** Up to two styles, best first. */
    public static List<String> styles(AiRecord r) {
        List<String> out = new ArrayList<>(2);
        if (r == null || r.scores == null || r.scores.length < 300) return out;
        String best = null, second = null;
        float b = 0, s2 = 0;
        for (Map.Entry<String, int[]> e : STYLES.entrySet()) {
            float v = groupScore(r, e.getValue());
            if (v > b) {
                second = best;
                s2 = b;
                best = e.getKey();
                b = v;
            } else if (v > s2) {
                second = e.getKey();
                s2 = v;
            }
        }
        if (best != null && b >= MIN_STYLE) {
            out.add(best);
            if (second != null && s2 >= MIN_STYLE && s2 >= b * 0.75f) out.add(second);
        }
        return out;
    }

    public static String mood(AiRecord r) {
        if (r == null || r.scores == null || r.scores.length < 300) return null;
        String best = null;
        float b = 0;
        for (Map.Entry<String, int[]> e : MOODS.entrySet()) {
            float v = groupScore(r, e.getValue());
            if (v > b) {
                b = v;
                best = e.getKey();
            }
        }
        return b >= MIN_MOOD ? best : null;
    }

    /** All group keys a song belongs to. */
    public static List<String> keys(AiRecord r) {
        List<String> k = new ArrayList<>();
        String l = language(r);
        if (l != null) k.add(LANG + l);
        for (String s : styles(r)) k.add(STYLE + s);
        String m = mood(r);
        if (m != null) k.add(MOOD + m);
        String so = sound(r);
        if (so != null) k.add(SOUND + so);
        return k;
    }

    /** key -> song ids, keeping the order of {@code records}. */
    public static Map<String, List<Long>> group(Collection<AiRecord> records) {
        Map<String, List<Long>> g = new HashMap<>();
        for (AiRecord r : records) {
            for (String k : keys(r)) {
                List<Long> l = g.get(k);
                if (l == null) g.put(k, l = new ArrayList<>());
                l.add(r.id);
            }
        }
        return g;
    }

    // ------------------------------------------------------------------ similarity

    /** Normalised feature vectors of a set of records (computed together so timbre can be standardised). */
    public static final class Space {
        final Map<Long, float[]> sound = new HashMap<>();
        final Map<Long, float[]> timbre = new HashMap<>();
        final Map<Long, String> lang = new HashMap<>();

        public Space(Collection<AiRecord> records) {
            int dims = 0;
            List<AiRecord> withMfcc = new ArrayList<>();
            for (AiRecord r : records) {
                if (r.scores == null || r.frames == 0) continue;
                float[] v = new float[r.scores.length];
                for (int i = 0; i < v.length; i++) v[i] = (float) Math.sqrt(r.scores[i]);
                // Ignore the generic "Music" classes that every song has; keep everything else.
                v[MUSIC] = 0;
                v[MUSIC + 1] = 0;
                sound.put(r.id, unit(v));
                String l = language(r);
                if (l != null) lang.put(r.id, l);
                if (r.mfcc != null) {
                    withMfcc.add(r);
                    dims = r.mfcc.length;
                }
            }
            if (withMfcc.size() > 0 && dims > 0) {
                double[] mean = new double[dims];
                double[] sd = new double[dims];
                for (AiRecord r : withMfcc) for (int i = 0; i < dims; i++) mean[i] += r.mfcc[i];
                for (int i = 0; i < dims; i++) mean[i] /= withMfcc.size();
                for (AiRecord r : withMfcc) for (int i = 0; i < dims; i++) sd[i] += (r.mfcc[i] - mean[i]) * (r.mfcc[i] - mean[i]);
                for (int i = 0; i < dims; i++) sd[i] = Math.sqrt(sd[i] / withMfcc.size()) + 1e-6;
                for (AiRecord r : withMfcc) {
                    if (r.mfcc.length != dims) continue;
                    float[] z = new float[dims];
                    for (int i = 0; i < dims; i++) z[i] = (float) ((r.mfcc[i] - mean[i]) / sd[i]);
                    timbre.put(r.id, unit(z));
                }
            }
        }

        public boolean has(long id) {
            return sound.containsKey(id);
        }

        /** Similarity in [-1, 1.15]. */
        public float similarity(long a, long b, String seedLang) {
            float[] sa = sound.get(a), sb = sound.get(b);
            if (sa == null || sb == null) return -2;
            float s = dot(sa, sb);
            float[] ta = timbre.get(a), tb = timbre.get(b);
            float sim = ta != null && tb != null ? 0.65f * s + 0.35f * dot(ta, tb) : s;
            if (seedLang != null && seedLang.equals(lang.get(b))) sim += 0.15f;
            return sim;
        }
    }

    /**
     * Songs most like the seeds, best first (seeds first). When most seeds share a language, songs in that
     * language are preferred, which lets "a few Iraqi songs" pull in other Arabic songs of the same sound.
     */
    public static List<Long> similar(Space space, final List<Long> seeds, int limit) {
        List<Long> usable = new ArrayList<>();
        Map<String, Integer> langVotes = new HashMap<>();
        for (Long s : seeds) {
            if (!space.has(s)) continue;
            usable.add(s);
            String l = space.lang.get(s);
            if (l != null) langVotes.put(l, (langVotes.containsKey(l) ? langVotes.get(l) : 0) + 1);
        }
        String seedLang = null;
        for (Map.Entry<String, Integer> e : langVotes.entrySet()) {
            if (e.getValue() * 2 > usable.size()) seedLang = e.getKey();
        }
        final Map<Long, Float> score = new HashMap<>();
        for (Long id : space.sound.keySet()) {
            if (seeds.contains(id)) continue;
            float sum = 0;
            for (Long s : usable) sum += space.similarity(s, id, seedLang);
            score.put(id, usable.isEmpty() ? -2 : sum / usable.size());
        }
        List<Long> others = new ArrayList<>(score.keySet());
        Collections.sort(others, new Comparator<Long>() {
            @Override
            public int compare(Long a, Long b) {
                int c = Float.compare(score.get(b), score.get(a));
                return c != 0 ? c : Long.compare(a, b);
            }
        });
        List<Long> out = new ArrayList<>(seeds);
        for (Long id : others) {
            if (out.size() >= limit) break;
            if (score.get(id) > -1.5f) out.add(id);
        }
        return out;
    }

    static float[] unit(float[] v) {
        double n = 0;
        for (float x : v) n += x * x;
        n = Math.sqrt(n);
        if (n < 1e-9) return v;
        for (int i = 0; i < v.length; i++) v[i] = (float) (v[i] / n);
        return v;
    }

    static float dot(float[] a, float[] b) {
        int n = Math.min(a.length, b.length);
        float s = 0;
        for (int i = 0; i < n; i++) s += a[i] * b[i];
        return s;
    }
}
