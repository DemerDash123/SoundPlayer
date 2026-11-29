package com.demerdash.soundplayer.ai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import com.demerdash.soundplayer.R;
import com.demerdash.soundplayer.SmartActivity;
import com.demerdash.soundplayer.data.MusicLibrary;
import com.demerdash.soundplayer.model.Song;

import java.util.ArrayList;
import java.util.List;

/** Listens to the library in the background (on the phone, no internet) and fills the {@link AiIndex}. */
public final class AnalysisService extends Service {

    public static final String TAG = "SoundAI";
    private static final String ACTION_START = "com.demerdash.soundplayer.ai.START";
    private static final String ACTION_STOP = "com.demerdash.soundplayer.ai.STOP";
    private static final String CHANNEL = "ai";
    /** Must differ from the music notification (PlaybackService uses 7), or finishing the analysis removes it. */
    private static final int NOTIF_ID = 1207;

    public static volatile boolean running;
    public static volatile int done;
    public static volatile int total;
    public static volatile String current;
    /** Set when the AI models are missing from this build. */
    public static volatile boolean unavailable;
    public static volatile boolean noLanguage;

    private volatile boolean cancel;
    private Thread worker;
    private PowerManager.WakeLock wake;
    private long lastNotif;

    public static void start(Context c) {
        Intent i = new Intent(c, AnalysisService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void stop(Context c) {
        if (!running) return;
        c.startService(new Intent(c, AnalysisService.class).setAction(ACTION_STOP));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(a)) {
            cancel = true;
            if (worker == null) finish();
            return START_NOT_STICKY;
        }
        goForeground(getString(R.string.ai_preparing), 0, 0);
        if (worker == null) {
            cancel = false;
            running = true;
            worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    work();
                }
            }, "ai-analysis");
            worker.start();
        }
        return START_NOT_STICKY;
    }

    /** Android 15+: data-sync services get a daily time limit. */
    public void onTimeout(int startId, int fgsType) {
        cancel = true;
    }

    @Override
    public void onDestroy() {
        cancel = true;
        running = false;
        super.onDestroy();
    }

    private void goForeground(String text, int progress, int max) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.ai_channel), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        int pf = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, SmartActivity.class), pf);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, AnalysisService.class).setAction(ACTION_STOP), pf);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat_music)
                .setContentTitle(getString(R.string.ai_analyzing_title))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, getString(R.string.ai_pause), stop).build());
        if (max > 0) b.setProgress(max, progress, false);
        else b.setProgress(0, 0, true);
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(NOTIF_ID, n);
    }

    private void work() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SoundPlayer:ai");
        wake.acquire(6 * 3600 * 1000L);
        Yamnet yam = null;
        NativeAi whisper = null;
        try {
            MusicLibrary lib = MusicLibrary.get(this);
            long until = SystemClock.uptimeMillis() + 20000;
            while (!lib.isLoaded() && SystemClock.uptimeMillis() < until && !cancel) SystemClock.sleep(200);
            AiIndex index = AiIndex.get(this);
            List<Song> todo = new ArrayList<>();
            for (Song s : new ArrayList<>(lib.songs())) if (!s.isExternal() && !index.isAnalyzed(s)) todo.add(s);
            total = todo.size();
            done = 0;
            if (todo.isEmpty()) {
                Log.i(TAG, "analysis done: nothing to do");
                return;
            }
            long t0 = SystemClock.uptimeMillis();
            yam = Yamnet.load(this);
            whisper = NativeAi.load(getAssets());
            unavailable = yam == null;
            noLanguage = whisper == null;
            Log.i(TAG, "models: yamnet=" + (yam != null) + " whisper=" + (whisper != null) + " in " + (SystemClock.uptimeMillis() - t0) + " ms");
            if (yam == null) return;
            Analyzer.loadLabels(this);
            Analyzer an = new Analyzer(this, yam, whisper);
            int sinceSave = 0;
            for (Song s : todo) {
                if (cancel) break;
                current = s.title;
                notifyProgress(s.title);
                long t = SystemClock.uptimeMillis();
                AiRecord r;
                try {
                    r = an.analyze(s);
                } catch (Throwable e) {
                    Log.w(TAG, "analyze failed for " + s.title + ": " + e);
                    r = new AiRecord();
                    r.id = s.id;
                    r.sig = AiIndex.sig(s);
                }
                index.put(r);
                done++;
                Log.i(TAG, "result: " + s.title + " | " + Analyzer.describe(r) + " | " + (SystemClock.uptimeMillis() - t) + " ms");
                if (++sinceSave >= 10) {
                    index.save();
                    sinceSave = 0;
                }
            }
            index.save();
            Log.i(TAG, (cancel ? "analysis paused" : "analysis done") + ": " + done + "/" + total + " in "
                    + (SystemClock.uptimeMillis() - t0) / 1000 + " s");
        } catch (Throwable t) {
            Log.e(TAG, "analysis error", t);
        } finally {
            if (yam != null) yam.close();
            if (whisper != null) whisper.close();
            if (wake.isHeld()) wake.release();
            current = null;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    worker = null;
                    finish();
                }
            });
        }
    }

    private void notifyProgress(String title) {
        long now = SystemClock.uptimeMillis();
        if (now - lastNotif < 700 && done > 0) return;
        lastNotif = now;
        try {
            goForeground(getString(R.string.ai_progress, done, total) + " • " + title, done, total);
        } catch (Throwable ignored) {
        }
    }

    private void finish() {
        running = false;
        AiIndex.get(this).notifyNow();
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        stopSelf();
    }
}
