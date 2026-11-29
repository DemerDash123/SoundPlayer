package com.demerdash.soundplayer.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.demerdash.soundplayer.model.Song;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Stores the AI analysis of every song (files/ai_index.bin) and answers group / similarity queries. */
public final class AiIndex {

    public interface Listener {
        void onAiChanged();
    }

    private static final int MAGIC = 0x53504149; // "SPAI"
    private static final int VERSION = 1;
    private static AiIndex instance;

    private final File file;
    private final Map<Long, AiRecord> records = new HashMap<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private AiGroups.Space space;

    private AiIndex(Context c) {
        file = new File(c.getFilesDir(), "ai_index.bin");
        load();
    }

    public static synchronized AiIndex get(Context c) {
        if (instance == null) instance = new AiIndex(c.getApplicationContext());
        return instance;
    }

    public static long sig(Song s) {
        return s.size * 31 + s.duration;
    }

    public void addListener(Listener l) {
        listeners.addIfAbsent(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyChanged() {
        main.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) l.onAiChanged();
            }
        });
    }

    /** Lets screens refresh (e.g. when the analysis stops). */
    public void notifyNow() {
        notifyChanged();
    }

    public synchronized boolean isAnalyzed(Song s) {
        AiRecord r = records.get(s.id);
        return r != null && r.sig == sig(s);
    }

    public synchronized AiRecord record(long id) {
        return records.get(id);
    }

    public synchronized void put(AiRecord r) {
        records.put(r.id, r);
        space = null;
        notifyChanged();
    }

    public synchronized void clear() {
        records.clear();
        space = null;
        //noinspection ResultOfMethodCallIgnored
        file.delete();
        notifyChanged();
    }

    /** Analysed songs among {@code songs}. */
    public synchronized int countAnalyzed(List<Song> songs) {
        int n = 0;
        for (Song s : songs) if (isAnalyzed(s)) n++;
        return n;
    }

    /** Group key -> songs, in the order of {@code songs}. Only songs still in the library are included. */
    public synchronized Map<String, List<Song>> groups(List<Song> songs) {
        List<AiRecord> rs = new ArrayList<>();
        Map<Long, Song> byId = new HashMap<>();
        for (Song s : songs) {
            AiRecord r = records.get(s.id);
            if (r != null) {
                rs.add(r);
                byId.put(s.id, s);
            }
        }
        Map<String, List<Long>> g = AiGroups.group(rs);
        Map<String, List<Song>> out = new HashMap<>();
        for (Map.Entry<String, List<Long>> e : g.entrySet()) {
            List<Song> l = new ArrayList<>();
            for (Long id : e.getValue()) l.add(byId.get(id));
            out.put(e.getKey(), l);
        }
        return out;
    }

    public synchronized List<Long> similar(List<Long> seeds, int limit, List<Song> library) {
        if (space == null) {
            List<AiRecord> rs = new ArrayList<>();
            for (Song s : library) {
                AiRecord r = records.get(s.id);
                if (r != null) rs.add(r);
            }
            space = new AiGroups.Space(rs);
        }
        return AiGroups.similar(space, seeds, limit);
    }

    private synchronized void load() {
        if (!file.exists()) return;
        DataInputStream in = null;
        try {
            in = new DataInputStream(new BufferedInputStream(new FileInputStream(file), 65536));
            if (in.readInt() != MAGIC || in.readInt() != VERSION) return;
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                AiRecord r = AiRecord.read(in);
                records.put(r.id, r);
            }
        } catch (Exception e) {
            android.util.Log.w("SoundAI", "index read failed: " + e);
        } finally {
            if (in != null) try {
                in.close();
            } catch (Exception ignored) {
            }
        }
    }

    public synchronized void save() {
        File tmp = new File(file.getPath() + ".tmp");
        DataOutputStream o = null;
        try {
            o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp), 65536));
            o.writeInt(MAGIC);
            o.writeInt(VERSION);
            o.writeInt(records.size());
            for (AiRecord r : records.values()) r.write(o);
            o.close();
            o = null;
            if (!tmp.renameTo(file)) android.util.Log.w("SoundAI", "index rename failed");
        } catch (Exception e) {
            android.util.Log.w("SoundAI", "index write failed: " + e);
        } finally {
            if (o != null) try {
                o.close();
            } catch (Exception ignored) {
            }
        }
    }
}
