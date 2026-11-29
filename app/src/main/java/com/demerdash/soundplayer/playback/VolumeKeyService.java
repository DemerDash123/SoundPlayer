package com.demerdash.soundplayer.playback;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import com.demerdash.soundplayer.data.Prefs;

/**
 * Optional accessibility service so Volume Up + Volume Down works while SoundPlayer is in the
 * background. It only looks at the two volume keys and reads no screen content.
 */
public final class VolumeKeyService extends AccessibilityService {

    private final VolumeCombo combo = new VolumeCombo();

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (!Prefs.volumeCombo(this)) return false;
        return combo.handle(this, event);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        android.util.Log.i("VolumeKeyService", "connected, filter flags=" + getServiceInfo().flags);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    public static boolean isEnabled(Context c) {
        String list = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return false;
        String me = new ComponentName(c, VolumeKeyService.class).flattenToString();
        String meShort = new ComponentName(c, VolumeKeyService.class).flattenToShortString();
        for (String s : list.split(":")) {
            if (s.equalsIgnoreCase(me) || s.equalsIgnoreCase(meShort)) return true;
        }
        return false;
    }
}
