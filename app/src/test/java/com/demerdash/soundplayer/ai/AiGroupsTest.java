package com.demerdash.soundplayer.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class AiGroupsTest {

    private static AiRecord rec(long id, float vocal, String lang, float prob, int... strong) {
        AiRecord r = new AiRecord();
        r.id = id;
        r.frames = 60;
        r.vocal = vocal;
        r.scores = new float[Yamnet.CLASSES];
        for (int i = 0; i < r.scores.length; i++) r.scores[i] = 0.001f;
        r.scores[132] = 0.8f;
        for (int c : strong) r.scores[c] = 0.3f;
        if (lang != null) {
            r.langs = new String[]{lang, "en"};
            r.langProbs = new float[]{prob, 0.05f};
        }
        r.mfcc = new float[26];
        for (int i = 0; i < 26; i++) r.mfcc[i] = (float) Math.sin(id * 7 + i);
        return r;
    }

    @Test
    public void languageNeedsVoiceAndConfidence() {
        assertEquals("ar", AiGroups.language(rec(1, 0.6f, "ar", 0.8f)));
        assertEquals("ar", AiGroups.language(rec(2, 0.05f, "ar", 0.9f)));
        assertEquals("vocals", AiGroups.sound(rec(2, 0.05f, "ar", 0.9f)));
        assertNull(AiGroups.language(rec(3, 0.6f, "ar", 0.2f)));
        assertNull(AiGroups.language(rec(4, 0.6f, null, 0f)));
    }

    @Test
    public void soundGroups() {
        assertEquals("instrumental", AiGroups.sound(rec(1, 0.02f, null, 0)));
        assertEquals("vocals", AiGroups.sound(rec(2, 0.7f, "en", 0.9f)));
        AiRecord talk = rec(3, 0.9f, "en", 0.9f);
        talk.speech = 0.8f;
        assertEquals("speech", AiGroups.sound(talk));
        AiRecord broken = new AiRecord();
        assertNull(AiGroups.sound(broken));
    }

    @Test
    public void stylesAndMoods() {
        AiRecord r = rec(1, 0.5f, "ar", 0.9f, 229, 271);
        List<String> st = AiGroups.styles(r);
        assertEquals("middle_eastern", st.get(0));
        assertEquals("happy", AiGroups.mood(r));
        AiRecord rock = rec(2, 0.5f, "en", 0.9f, 215);
        assertEquals(Arrays.asList("rock"), AiGroups.styles(rock));
        AiRecord none = rec(3, 0.5f, "en", 0.9f);
        assertTrue(AiGroups.styles(none).isEmpty());
        assertNull(AiGroups.mood(none));
    }

    @Test
    public void groupKeys() {
        List<AiRecord> rs = new ArrayList<>();
        rs.add(rec(1, 0.6f, "ar", 0.9f, 229));
        rs.add(rec(2, 0.6f, "ar", 0.9f, 211));
        rs.add(rec(3, 0.6f, "en", 0.9f, 211));
        rs.add(rec(4, 0.01f, null, 0f, 232));
        Map<String, List<Long>> g = AiGroups.group(rs);
        assertEquals(Arrays.asList(1L, 2L), g.get("lang:ar"));
        assertEquals(Arrays.asList(3L), g.get("lang:en"));
        assertEquals(Arrays.asList(2L, 3L), g.get("style:pop"));
        assertEquals(Arrays.asList(4L), g.get("sound:instrumental"));
        assertEquals(Arrays.asList(4L), g.get("style:classical"));
    }

    @Test
    public void similarRanksClosestAndPrefersSeedLanguage() {
        List<AiRecord> rs = new ArrayList<>();
        rs.add(rec(1, 0.6f, "ar", 0.9f, 229, 165));
        rs.add(rec(2, 0.6f, "ar", 0.9f, 229, 165));      // same sound, same language
        rs.add(rec(3, 0.6f, "en", 0.9f, 229, 165));      // same sound, other language
        rs.add(rec(4, 0.6f, "en", 0.9f, 215, 136));      // different sound
        rs.add(rec(5, 0.6f, "ar", 0.9f, 215, 136));      // different sound, same language
        AiGroups.Space space = new AiGroups.Space(rs);
        List<Long> out = AiGroups.similar(space, Arrays.asList(1L), 10);
        assertEquals(Long.valueOf(1), out.get(0));
        assertEquals(Long.valueOf(2), out.get(1));
        assertEquals(Long.valueOf(3), out.get(2));
        assertEquals(5, out.size());
        assertEquals(3, AiGroups.similar(space, Arrays.asList(1L), 3).size());
    }

    @Test
    public void recordRoundTrip() throws Exception {
        AiRecord r = rec(42, 0.5f, "ar", 0.77f, 229);
        r.speech = 0.25f;
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        r.write(new java.io.DataOutputStream(bo));
        AiRecord b = AiRecord.read(new java.io.DataInputStream(new java.io.ByteArrayInputStream(bo.toByteArray())));
        assertEquals(42, b.id);
        assertEquals("ar", b.topLang());
        assertEquals(0.77f, b.topLangProb(), 1e-6);
        assertEquals(0.3f, b.scores[229], 1e-4);
        assertEquals(r.mfcc[5], b.mfcc[5], 1e-6);
        assertEquals(0.25f, b.speech, 1e-6);
    }

    @Test
    public void mfccAndResample() {
        float[] x = new float[48000];
        for (int i = 0; i < x.length; i++) x[i] = (float) Math.sin(2 * Math.PI * 440 * i / 48000.0);
        float[] y = AudioDecoder.resample(x, x.length, 48000, 16000);
        assertEquals(16000, y.length);
        // still a 440 Hz sine: zero crossings ~ 880 per second
        int zc = 0;
        for (int i = 1; i < y.length; i++) if ((y[i - 1] < 0) != (y[i] < 0)) zc++;
        assertTrue("zero crossings " + zc, zc > 860 && zc < 900);
        float[] m = Mfcc.stats(new float[][]{y});
        assertNotNull(m);
        assertEquals(26, m.length);
        assertNull(Mfcc.stats(new float[][]{new float[100]}));
    }

    @Test
    public void fft() {
        double[] re = new double[8], im = new double[8];
        for (int i = 0; i < 8; i++) re[i] = Math.cos(2 * Math.PI * i / 8);
        Mfcc.fft(re, im);
        assertEquals(4, re[1], 1e-9);
        assertEquals(4, re[7], 1e-9);
        assertEquals(0, re[0], 1e-9);
    }

    @Test
    public void pieceStarts() {
        assertEquals(1, Analyzer.starts(15000).length);
        assertEquals(4, Analyzer.starts(45000).length);
        long[] s = Analyzer.starts(240000);
        assertEquals(6, s.length);
        assertEquals(24000, s[0]);
        assertEquals(240000 * 85 / 100 - 10000, s[5]);
    }
}
