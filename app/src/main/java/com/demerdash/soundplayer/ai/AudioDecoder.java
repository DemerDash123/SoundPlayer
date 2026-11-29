package com.demerdash.soundplayer.ai;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** Decodes short pieces of any song Android can play into 16 kHz mono floats for the AI models. */
public final class AudioDecoder {

    public static final int RATE = 16000;

    private AudioDecoder() {
    }

    /** Duration in ms read from the file (0 if unknown). */
    public static long durationMs(Context c, Uri uri) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(c, uri, null);
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/") && f.containsKey(MediaFormat.KEY_DURATION)) {
                    return f.getLong(MediaFormat.KEY_DURATION) / 1000L;
                }
            }
        } catch (Exception ignored) {
        } finally {
            ex.release();
        }
        return 0;
    }

    /**
     * Decodes {@code lenMs} of audio at each start position. Entries may be null/short when the file
     * ends early. Returns null when the file cannot be decoded at all.
     */
    public static float[][] decode(Context ctx, Uri uri, long[] startsMs, long lenMs) {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(ctx, uri, null);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    fmt = f;
                    break;
                }
            }
            if (track < 0) return null;
            ex.selectTrack(track);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();
            int srcRate = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            int ch = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
            int enc = AudioFormat.ENCODING_PCM_16BIT;
            float[][] out = new float[startsMs.length][];
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            for (int s = 0; s < startsMs.length; s++) {
                long startUs = Math.max(0, startsMs[s]) * 1000L;
                ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                if (s > 0) codec.flush();
                FloatList mono = new FloatList();
                long needed = -1;
                boolean inputDone = false;
                boolean done = false;
                int guard = 0;
                while (!done && guard++ < 40000) {
                    if (!inputDone) {
                        int ii = codec.dequeueInputBuffer(5000);
                        if (ii >= 0) {
                            ByteBuffer ib = codec.getInputBuffer(ii);
                            int n = ib == null ? -1 : ex.readSampleData(ib, 0);
                            if (n < 0) {
                                codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                codec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                                ex.advance();
                            }
                        }
                    }
                    int oi = codec.dequeueOutputBuffer(info, 5000);
                    if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat of = codec.getOutputFormat();
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) srcRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) enc = of.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    } else if (oi >= 0) {
                        if (needed < 0) needed = lenMs * srcRate / 1000L;
                        ByteBuffer ob = codec.getOutputBuffer(oi);
                        if (ob != null && info.size > 0) {
                            ob.position(info.offset);
                            ob.limit(info.offset + info.size);
                            ob = ob.slice().order(ByteOrder.nativeOrder());
                            int channels = Math.max(1, ch);
                            long skip = info.presentationTimeUs < startUs ? (startUs - info.presentationTimeUs) * srcRate / 1000000L : 0;
                            if (enc == AudioFormat.ENCODING_PCM_FLOAT) {
                                FloatBuffer fb = ob.asFloatBuffer();
                                int frames = fb.remaining() / channels;
                                for (int f = (int) Math.min(skip, frames); f < frames && mono.size < needed; f++) {
                                    float sum = 0;
                                    for (int k = 0; k < channels; k++) sum += fb.get(f * channels + k);
                                    mono.add(sum / channels);
                                }
                            } else {
                                ShortBuffer sb = ob.asShortBuffer();
                                int frames = sb.remaining() / channels;
                                for (int f = (int) Math.min(skip, frames); f < frames && mono.size < needed; f++) {
                                    float sum = 0;
                                    for (int k = 0; k < channels; k++) sum += sb.get(f * channels + k);
                                    mono.add(sum / (channels * 32768f));
                                }
                            }
                        }
                        codec.releaseOutputBuffer(oi, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true;
                        if (needed > 0 && mono.size >= needed) done = true;
                    }
                }
                out[s] = mono.size > 0 ? resample(mono.data, mono.size, srcRate, RATE) : null;
            }
            return out;
        } catch (Throwable t) {
            return null;
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Throwable ignored) {
                }
                try {
                    codec.release();
                } catch (Throwable ignored) {
                }
            }
            ex.release();
        }
    }

    /** Box low-pass + linear interpolation. Good enough for classification. */
    static float[] resample(float[] in, int n, int from, int to) {
        if (from == to) {
            float[] r = new float[n];
            System.arraycopy(in, 0, r, 0, n);
            return r;
        }
        float[] src = in;
        if (from > to) {
            int k = Math.max(1, Math.round((float) from / to));
            if (k > 1) {
                src = new float[n];
                float acc = 0;
                for (int i = 0; i < n; i++) {
                    acc += in[i];
                    if (i >= k) acc -= in[i - k];
                    src[i] = acc / Math.min(i + 1, k);
                }
            }
        }
        int outLen = (int) ((long) n * to / from);
        float[] out = new float[outLen];
        double step = (double) from / to;
        for (int i = 0; i < outLen; i++) {
            double p = i * step;
            int a = (int) p;
            int b = Math.min(n - 1, a + 1);
            float t = (float) (p - a);
            out[i] = src[a] * (1 - t) + src[b] * t;
        }
        return out;
    }

    static final class FloatList {
        float[] data = new float[16000];
        int size;

        void add(float v) {
            if (size == data.length) {
                float[] d = new float[data.length * 2];
                System.arraycopy(data, 0, d, 0, size);
                data = d;
            }
            data[size++] = v;
        }
    }
}
