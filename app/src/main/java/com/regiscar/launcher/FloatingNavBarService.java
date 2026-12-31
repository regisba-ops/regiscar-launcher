package com.regiscar.launcher;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Floating Side Control Bar (for touch-only Android head units without physical hardware buttons!).
 * Mirrors the classic K4811 side bar: Mute | Screen Off | Vol+ | Vol- | Home | Collapse/Expand
 * and stays accessible over ANY app (Launcher, Waze, Maps, YouTube, Netflix, Spotify, Radio).
 */
public class FloatingNavBarService extends Service {
    private static final String PREFS = "regiscar_floatbar_prefs";
    private static final String KEY_ENABLED = "floatbar_enabled";
    private static final String KEY_SIDE_LEFT = "floatbar_side_left";

    private WindowManager wm;
    private View overlayView;
    private boolean expanded = true;
    private boolean isMuted = false;

    public static boolean isEnabled(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context ctx, boolean en) {
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ENABLED, en).apply();
        if (en) {
            startIfPermitted(ctx);
        } else {
            try { ctx.stopService(new Intent(ctx, FloatingNavBarService.class)); } catch (Exception ignored) {}
        }
    }

    public static boolean isOnLeftSide(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_SIDE_LEFT, false);
    }

    public static void toggleSide(Context ctx) {
        boolean next = !isOnLeftSide(ctx);
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_SIDE_LEFT, next).apply();
        if (isEnabled(ctx)) startIfPermitted(ctx);
    }

    public static boolean canDrawOverlays(Context ctx) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx);
    }

    public static void openOverlayPermissionSettings(Context ctx) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + ctx.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception ignored) {}
    }

    public static void startIfPermitted(Context ctx) {
        if (!isEnabled(ctx)) return;
        if (!canDrawOverlays(ctx)) return;
        try {
            ctx.startService(new Intent(ctx, FloatingNavBarService.class));
        } catch (Exception ignored) {}
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!isEnabled(this) || !canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        rebuildOverlay();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        removeOverlay();
        super.onDestroy();
    }

    private void removeOverlay() {
        if (wm != null && overlayView != null) {
            try { wm.removeView(overlayView); } catch (Exception ignored) {}
            overlayView = null;
        }
    }

    private void rebuildOverlay() {
        removeOverlay();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (wm == null) return;

        boolean topMode = !isOnLeftSide(this); // Default: TOP horizontal bar (never blocks side buttons!)
        int type = (Build.VERSION.SDK_INT >= 26)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        if (topMode) {
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.x = 0;
            lp.y = dp(4);
        } else {
            lp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            lp.x = dp(4);
            lp.y = 0;
        }

        if (!expanded) {
            TextView tab = new TextView(this);
            tab.setText(topMode ? "⌄" : "❯");
            tab.setTextColor(Color.parseColor("#00E5FF"));
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            tab.setTypeface(null, Typeface.BOLD);
            tab.setGravity(Gravity.CENTER);
            if (topMode) tab.setPadding(dp(24), dp(3), dp(24), dp(5));
            else tab.setPadding(dp(8), dp(22), dp(8), dp(22));
            tab.setBackground(makeBg(Color.parseColor("#CC081526"), Color.parseColor("#8800D4FF"), 14));
            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    expanded = true;
                    rebuildOverlay();
                }
            });
            overlayView = tab;
            wm.addView(overlayView, lp);
            return;
        }

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(topMode ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(topMode ? 8 : 5), dp(topMode ? 4 : 8), dp(topMode ? 8 : 5), dp(topMode ? 4 : 8));
        bar.setBackground(makeBg(Color.parseColor("#E0081424"), Color.parseColor("#7700D4FF"), 18));

        bar.addView(makeBarBtn(isMuted ? "🔇" : "🔈", Color.parseColor("#FFB74D"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMute(); }
        }));
        bar.addView(makeBarBtn("🔉−", Color.parseColor("#00E5FF"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVol(AudioManager.ADJUST_LOWER); }
        }));
        bar.addView(makeBarBtn("🔊+", Color.parseColor("#00E5FF"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVol(AudioManager.ADJUST_RAISE); }
        }));
        bar.addView(makeBarBtn("🏠", Color.parseColor("#2EE59D"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { goHome(); }
        }));
        bar.addView(makeBarBtn("🌙", Color.parseColor("#CBD5E1"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { triggerScreenOff(); }
        }));
        bar.addView(makeBarBtn(topMode ? "⌃" : "❮", Color.parseColor("#94A3B8"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) {
                expanded = false;
                rebuildOverlay();
            }
        }));

        overlayView = bar;
        wm.addView(overlayView, lp);
    }

    private TextView makeBarBtn(String txt, int fg, boolean horizontal, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(46), dp(38));
        if (horizontal) {
            lp.leftMargin = dp(4);
            lp.rightMargin = dp(4);
        } else {
            lp.topMargin = dp(4);
            lp.bottomMargin = dp(4);
        }
        tv.setLayoutParams(lp);
        tv.setBackground(makeBg(Color.parseColor("#8811223A"), Color.parseColor("#3300D4FF"), 11));
        tv.setOnClickListener(click);
        return tv;
    }

    private void adjustVol(int dir) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
            }
        } catch (Exception ignored) {}
    }

    private void toggleMute() {
        isMuted = !isMuted;
        try {
            Intent nwd = new Intent("com.nwd.action.ACTION_SET_MUTE");
            nwd.putExtra("extra_mute", isMuted);
            sendBroadcast(nwd);
        } catch (Exception ignored) {}
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                if (Build.VERSION.SDK_INT >= 23) {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            isMuted ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI);
                } else {
                    am.setStreamMute(AudioManager.STREAM_MUSIC, isMuted);
                }
            }
        } catch (Exception ignored) {}
        rebuildOverlay();
    }

    private void goHome() {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
        } catch (Exception ignored) {}
    }

    private void triggerScreenOff() {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            i.putExtra("extra_trigger_screen_off", true);
            startActivity(i);
        } catch (Exception ignored) {}
    }

    private GradientDrawable makeBg(int fill, int stroke, int radDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(dp(radDp));
        gd.setStroke(dp(1), stroke);
        return gd;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
