package com.demerdash.soundplayer.ai;

import android.content.Context;
import android.content.res.AssetFileDescriptor;

import org.tensorflow.lite.Interpreter;

import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;

/** Google's YAMNet sound classifier (521 AudioSet classes) running on the phone with TensorFlow Lite. */
public final class Yamnet {

    public static final String ASSET = "yamnet.tflite";
    public static final int FRAME = 15600; // 0.975 s at 16 kHz
    public static final int CLASSES = 521;

    private final Interpreter interpreter;
    private final ByteBuffer in;
    private final ByteBuffer out;
    private final int outIndex;

    private Yamnet(Interpreter it) {
        interpreter = it;
        int[] shape = it.getInputTensor(0).shape();
        int n = 1;
        for (int d : shape) n *= d;
        if (n != FRAME) {
            it.resizeInput(0, new int[]{FRAME});
            it.allocateTensors();
        }
        int found = 0;
        for (int i = 0; i < it.getOutputTensorCount(); i++) {
            int[] s = it.getOutputTensor(i).shape();
            if (s.length > 0 && s[s.length - 1] == CLASSES) {
                found = i;
                break;
            }
        }
        outIndex = found;
        in = ByteBuffer.allocateDirect(FRAME * 4).order(ByteOrder.nativeOrder());
        out = ByteBuffer.allocateDirect(CLASSES * 4).order(ByteOrder.nativeOrder());
    }

    /** @return null when the model or TensorFlow Lite is not part of this build. */
    public static Yamnet load(Context c) {
        try {
            AssetFileDescriptor fd = c.getAssets().openFd(ASSET);
            FileInputStream fis = new FileInputStream(fd.getFileDescriptor());
            MappedByteBuffer model = fis.getChannel().map(FileChannel.MapMode.READ_ONLY, fd.getStartOffset(), fd.getDeclaredLength());
            Interpreter.Options o = new Interpreter.Options();
            o.setNumThreads(2);
            return new Yamnet(new Interpreter(model, o));
        } catch (Throwable t) {
            android.util.Log.w("SoundAI", "YAMNet unavailable: " + t);
            return null;
        }
    }

    /** Scores (0..1) for each class of one frame of 15600 samples starting at {@code off}. */
    public float[] classify(float[] pcm, int off) {
        in.clear();
        FloatBuffer fb = in.asFloatBuffer();
        fb.put(pcm, off, FRAME);
        out.clear();
        java.util.Map<Integer, Object> outputs = new java.util.HashMap<>();
        outputs.put(outIndex, out);
        interpreter.runForMultipleInputsOutputs(new Object[]{in}, outputs);
        out.rewind();
        float[] r = new float[CLASSES];
        out.asFloatBuffer().get(r);
        return r;
    }

    public void close() {
        try {
            interpreter.close();
        } catch (Throwable ignored) {
        }
    }
}
