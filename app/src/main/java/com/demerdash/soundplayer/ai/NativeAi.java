package com.demerdash.soundplayer.ai;

import android.content.res.AssetManager;

/** JNI bridge to whisper.cpp (tiny multilingual model) used to recognise the language that is sung or spoken. */
public final class NativeAi {

    public static final String MODEL_ASSET = "whisper-tiny.bin";
    private static final boolean LOADED;

    static {
        boolean ok;
        try {
            System.loadLibrary("soundai");
            ok = true;
        } catch (Throwable t) {
            ok = false;
        }
        LOADED = ok;
    }

    private long handle;
    private String[] codes;

    private NativeAi(long h) {
        handle = h;
        int n = nLangCount();
        codes = new String[n];
        for (int i = 0; i < n; i++) codes[i] = nLangCode(i);
    }

    public static NativeAi load(AssetManager am) {
        if (!LOADED) return null;
        try {
            long h = nInit(am, MODEL_ASSET);
            return h == 0 ? null : new NativeAi(h);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Language probabilities (index = language id) for up to 30 s of 16 kHz mono audio. */
    public synchronized float[] detect(float[] pcm, int threads) {
        if (handle == 0) return null;
        return nDetect(handle, pcm, threads);
    }

    public String code(int id) {
        return id >= 0 && id < codes.length ? codes[id] : null;
    }

    public synchronized void close() {
        if (handle != 0) nFree(handle);
        handle = 0;
    }

    private static native long nInit(AssetManager am, String asset);

    private static native float[] nDetect(long h, float[] pcm, int threads);

    private static native String nLangCode(int id);

    private static native int nLangCount();

    private static native void nFree(long h);
}
