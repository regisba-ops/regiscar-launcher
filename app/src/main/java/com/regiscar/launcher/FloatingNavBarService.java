package com.regiscar.launcher;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Floating Top Control Bar (for touch-only Android head units without physical hardware buttons!).
 * Buttons: Mute | Vol- | Vol+ | Home | Back | Collapse/Expand
 * Stays accessible over ANY app (Launcher, Waze, Maps, YouTube, Netflix, Spotify, Radio)
 * and avoids the top system status-bar gesture zone so every tap responds immediately.
 */
public class FloatingNavBarService extends Service {
    private static final String PREFS = "regiscar_floatbar_prefs";
    private static final String KEY_ENABLED = "floatbar_enabled";
    private static final String KEY_SIDE_LEFT = "floatbar_side_left";

    private WindowManager wm;
    private View overlayView;
    private boolean expanded = true;
    private boolean isMuted = false;
    private final Handler ui = new Handler(Looper.getMainLooper());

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

        boolean topMode = !isOnLeftSide(this); // Default: TOP horizontal bar
        int type = (Build.VERSION.SDK_INT >= 26)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        // IMPORTANT: Do NOT use FLAG_LAYOUT_IN_SCREEN at y=0..4dp, because head-unit SystemUI
        // intercepts touches in the top status-bar pull-down strip! Placing below status bar
        // with FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL ensures 100% responsive taps.
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        if (topMode) {
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.x = 0;
            lp.y = dp(10);
        } else {
            lp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            lp.x = dp(6);
            lp.y = 0;
        }

        if (!expanded) {
            TextView tab = new TextView(this);
            tab.setText(topMode ? "⌄" : "❯");
            tab.setTextColor(Color.parseColor("#00E5FF"));
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            tab.setTypeface(null, Typeface.BOLD);
            tab.setGravity(Gravity.CENTER);
            tab.setClickable(true);
            tab.setFocusable(false);
            if (topMode) tab.setPadding(dp(28), dp(6), dp(28), dp(8));
            else tab.setPadding(dp(10), dp(24), dp(10), dp(24));
            tab.setBackground(makeBg(Color.parseColor("#E6081526"), Color.parseColor("#AA00D4FF"), 16));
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
        bar.setPadding(dp(topMode ? 10 : 6), dp(topMode ? 6 : 10), dp(topMode ? 10 : 6), dp(topMode ? 6 : 10));
        bar.setBackground(makeBg(Color.parseColor("#EB081424"), Color.parseColor("#AA00D4FF"), 20));

        // 1. MUDO
        bar.addView(makeBarBtn(isMuted ? "🔇" : "🔈", Color.parseColor("#FFB74D"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMute(); }
        }));
        // 2. ABAIXAR VOLUME
        bar.addView(makeBarBtn("🔉−", Color.parseColor("#00E5FF"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVol(AudioManager.ADJUST_LOWER); }
        }));
        // 3. AUMENTAR VOLUME
        bar.addView(makeBarBtn("🔊+", Color.parseColor("#00E5FF"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVol(AudioManager.ADJUST_RAISE); }
        }));
        // 4. HOME
        bar.addView(makeBarBtn("🏠", Color.parseColor("#2EE59D"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { goHome(); }
        }));
        // 5. VOLTAR (BACK)
        bar.addView(makeBarBtn("◀", Color.parseColor("#F8FAFC"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) { triggerBack(); }
        }));
        // 6. RECOLHER
        bar.addView(makeBarBtn(topMode ? "⌃" : "❮", Color.parseColor("#94A3B8"), topMode, new View.OnClickListener() {
            @Override public void onClick(View v) {
                expanded = false;
                rebuildOverlay();
            }
        }));

        overlayView = bar;
        wm.addView(overlayView, lp);
    }

    private TextView makeBarBtn(String txt, int fg, boolean horizontal, final View.OnClickListener click) {
        final TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setClickable(true);
        tv.setFocusable(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(52), dp(42));
        if (horizontal) {
            lp.leftMargin = dp(4);
            lp.rightMargin = dp(4);
        } else {
            lp.topMargin = dp(4);
            lp.bottomMargin = dp(4);
        }
        tv.setLayoutParams(lp);
        tv.setBackground(makeBg(Color.parseColor("#AA132845"), Color.parseColor("#5500D4FF"), 12));
        tv.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    v.setAlpha(0.55f);
                } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    v.setAlpha(1.0f);
                }
                return false; // allow OnClickListener to fire!
            }
        });
        tv.setOnClickListener(click);
        return tv;
    }

    private void adjustVol(int dir) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
                try {
                    am.adjustVolume(dir, AudioManager.FLAG_SHOW_UI);
                } catch (Throwable ignored) {}
            }
        } catch (Exception ignored) {}
        // Also send NWD/K4811 MCU volume broadcast for FM Radio / hardware amp!
        try {
            Intent nwd = new Intent(dir == AudioManager.ADJUST_RAISE
                    ? "com.nwd.action.ACTION_VOLUME_ADD"
                    : "com.nwd.action.ACTION_VOLUME_SUB");
            sendBroadcast(nwd);
        } catch (Exception ignored) {}
        try {
            Intent swc = new Intent("com.nwd.action.ACTION_KEY_VALUE");
            swc.putExtra("key_value", dir == AudioManager.ADJUST_RAISE ? 24 : 25);
            sendBroadcast(swc);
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
            return;
        } catch (Exception ignored) {}
        try {
            Intent h = new Intent(Intent.ACTION_MAIN);
            h.addCategory(Intent.CATEGORY_HOME);
            h.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(h);
        } catch (Exception ignored) {}
    }

    private void triggerBack() {
        // 1. NWD / FYT / Topway head-unit MCU Back broadcast (works across all apps on Chinese head units)
        try { sendBroadcast(new Intent("com.nwd.action.ACTION_KEY_BACK")); } catch (Throwable ignored) {}
        try { sendBroadcast(new Intent("com.android.action.ACTION_BACK")); } catch (Throwable ignored) {}
        // 2. Shell keyevent fallback (works on permissive/rooted head units)
        new Thread(new Runnable() {
            @Override public void run() {
                boolean sent = false;
                try {
                    Process p = Runtime.getRuntime().exec(new String[]{"input", "keyevent", "4"});
                    int rc = p.waitFor();
                    if (rc == 0) sent = true;
                } catch (Throwable ignored) {}
                if (!sent) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            // Safe fallback if Android blocks cross-app BACK without Accessibility:
                            // if REGISCAR is not foreground, notify briefly or let user return Home
                            try {
                                Intent b = new Intent("com.regiscar.launcher.ACTION_FLOAT_BACK");
                                b.setPackage(getPackageName());
                                sendBroadcast(b);
                            } catch (Throwable ignored) {}
                        }
                    });
                }
            }
        }).start();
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
