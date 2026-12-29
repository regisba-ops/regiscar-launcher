package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * REGISCAR Drive-Safe UI 4.0 ergonomic settings (NHTSA / ISO 15005 automotive guidelines):
 * - Large touch targets (56-68dp+) with generous dead-zone spacing (10-14dp)
 * - Clean Top Bar with max 5 large controls + 3x3 Giant Quick-Actions Drawer
 * - Simplified 2-row XL Audio & Volume controls to prevent fat-finger mis-taps in motion
 * - Optional tactile/audio confirmation tick on tap
 */
public class DriveSafeConfig {
    private static final String PREFS = "regiscar_drivesafe_prefs";
    private static final String KEY_ENABLED = "drive_safe_enabled";
    private static final String KEY_TAP_SOUND = "drive_safe_tap_sound";
    private static final String KEY_AUTO_SPEED = "drive_safe_auto_speed";

    private final SharedPreferences prefs;

    public DriveSafeConfig(Context ctx) {
        this.prefs = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean isEnabled() {
        return prefs.getBoolean(KEY_ENABLED, true); // Default ON in REGISCAR 4.0!
    }

    public void setEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public boolean isTapSoundEnabled() {
        return prefs.getBoolean(KEY_TAP_SOUND, false);
    }

    public void setTapSoundEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_TAP_SOUND, enabled).apply();
    }

    public boolean isAutoSpeedGuardEnabled() {
        return prefs.getBoolean(KEY_AUTO_SPEED, false);
    }

    public void setAutoSpeedGuardEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_SPEED, enabled).apply();
    }

    public void triggerTapFeedback(View v) {
        try {
            if (v != null) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            }
        } catch (Throwable ignored) {}
        if (isTapSoundEnabled()) {
            try {
                final ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_SYSTEM, 35);
                tg.startTone(ToneGenerator.TONE_PROP_BEEP, 35);
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override public void run() {
                        try { tg.release(); } catch (Throwable ignored) {}
                    }
                }, 80);
            } catch (Throwable ignored) {}
        }
    }
}
