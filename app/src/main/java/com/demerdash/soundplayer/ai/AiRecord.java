package com.demerdash.soundplayer.ai;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/** What the AI heard in one song. */
public final class AiRecord {

    public long id;
    /** Changes when the file changes (size + duration), so edited songs are analysed again. */
    public long sig;
    /** Number of 1-second frames that were analysed (0 = the file could not be decoded). */
    public int frames;
    /** Average YAMNet score of each of the 521 sound classes. */
    public float[] scores;
    /** Timbre: MFCC means and deviations. */
    public float[] mfcc;
    /** Fraction of frames with a human voice (singing or speech). */
    public float vocal;
    /** Fraction of frames that are mostly talking rather than singing or music. */
    public float speech;
    /** Top languages (ISO 639-1 codes as used by Whisper) and their probabilities; null if no voice. */
    public String[] langs;
    public float[] langProbs;

    public String topLang() {
        return langs != null && langs.length > 0 ? langs[0] : null;
    }

    public float topLangProb() {
        return langProbs != null && langProbs.length > 0 ? langProbs[0] : 0f;
    }

    void write(DataOutputStream o) throws IOException {
        o.writeLong(id);
        o.writeLong(sig);
        o.writeInt(frames);
        o.writeFloat(vocal);
        o.writeFloat(speech);
        int n = scores == null ? 0 : scores.length;
        o.writeShort(n);
        for (int i = 0; i < n; i++) o.writeShort(Math.round(Math.max(0f, Math.min(1f, scores[i])) * 65535f));
        int m = mfcc == null ? 0 : mfcc.length;
        o.writeByte(m);
        for (int i = 0; i < m; i++) o.writeFloat(mfcc[i]);
        int l = langs == null ? 0 : langs.length;
        o.writeByte(l);
        for (int i = 0; i < l; i++) {
            o.writeUTF(langs[i] == null ? "" : langs[i]);
            o.writeFloat(langProbs[i]);
        }
    }

    static AiRecord read(DataInputStream in) throws IOException {
        AiRecord r = new AiRecord();
        r.id = in.readLong();
        r.sig = in.readLong();
        r.frames = in.readInt();
        r.vocal = in.readFloat();
        r.speech = in.readFloat();
        int n = in.readUnsignedShort();
        if (n > 0) {
            r.scores = new float[n];
            for (int i = 0; i < n; i++) r.scores[i] = in.readUnsignedShort() / 65535f;
        }
        int m = in.readUnsignedByte();
        if (m > 0) {
            r.mfcc = new float[m];
            for (int i = 0; i < m; i++) r.mfcc[i] = in.readFloat();
        }
        int l = in.readUnsignedByte();
        if (l > 0) {
            r.langs = new String[l];
            r.langProbs = new float[l];
            for (int i = 0; i < l; i++) {
                r.langs[i] = in.readUTF();
                r.langProbs[i] = in.readFloat();
            }
        }
        return r;
    }
}
