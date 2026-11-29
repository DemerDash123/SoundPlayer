package com.demerdash.soundplayer.playback;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.util.Log;
import android.view.KeyEvent;

/**
 * Detects Volume Up + Volume Down pressed together (within 350 ms) and toggles play/pause.
 * The first key passes through normally; the second key is swallowed and the first key's volume
 * step is undone, so the volume ends exactly where it was.
 */
public final class VolumeCombo {

    private static final long WINDOW_MS = 500;

    private int firstKey;
    private long firstTime;
    private int savedMusicVolume = -1;
    private int consumingKey;

    /** @return true when the event was used by the gesture and must not reach the system. */
    public boolean handle(Context c, KeyEvent e) {
        int code = e.getKeyCode();
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        if (code == consumingKey) {
            if (e.getAction() == KeyEvent.ACTION_UP) consumingKey = 0;
            return true;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0) return false;
        long now = e.getEventTime();
        Log.i("VolumeCombo", "key " + code + " dt=" + (firstKey != 0 ? now - firstTime : -1));
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (firstKey != 0 && firstKey != code && now - firstTime <= WINDOW_MS) {
            consumingKey = code;
            int first = firstKey;
            firstKey = 0;
            try {
                int music = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                if (savedMusicVolume >= 0 && music != savedMusicVolume) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVolume, 0);
                } else {
                    am.adjustSuggestedStreamVolume(first == KeyEvent.KEYCODE_VOLUME_UP
                            ? AudioManager.ADJUST_LOWER : AudioManager.ADJUST_RAISE, AudioManager.USE_DEFAULT_STREAM_TYPE, 0);
                }
            } catch (Exception ex) {
                Log.w("VolumeCombo", "restore volume", ex);
            }
            Log.i("VolumeCombo", "combo -> toggle play/pause");
            toggle(c);
            return true;
        }
        firstKey = code;
        firstTime = now;
        try {
            savedMusicVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        } catch (Exception ex) {
            savedMusicVolume = -1;
        }
        return false;
    }

    static void toggle(Context c) {
        PlaybackService s = PlaybackService.instance();
        if (s != null) {
            s.toggle();
            return;
        }
        try {
            c.startForegroundService(new Intent(c, PlaybackService.class).setAction(PlaybackService.ACTION_TOGGLE));
        } catch (Exception ex) {
            Log.w("VolumeCombo", "cannot start playback", ex);
        }
    }
}
