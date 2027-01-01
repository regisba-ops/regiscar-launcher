package com.regiscar.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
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
import android.os.IBinder;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Floating Top Audio Control Bar (for touch-only Android head units without physical volume buttons).
 * Icon-only, zero text: Mute | Vol- | Vol+ | Hide/Expand.
 * Uses the exact K4811/NWD MCU hardware broadcast protocol (extra_key_type=0, extra_key_value=14/15
 * & ACTION_SET_MUTE) plus Android AudioManager STREAM_MUSIC so it works over ANY app and FM Radio!
 */
public class FloatingNavBarService extends Service {
    private static final String PREFS = "regiscar_floatbar_prefs";
    private static final String KEY_ENABLED = "floatbar_enabled";
    private static final String KEY_SIDE_LEFT = "floatbar_side_left";
    private static final String KEY_POSITION = "floatbar_position";

    public static final String POS_TOP = "top";
    public static final String POS_BOTTOM = "bottom";
    public static final String POS_LEFT = "left";
    public static final String POS_RIGHT = "right";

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

    public static String getPosition(Context ctx) {
        android.content.SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (sp.contains(KEY_POSITION)) {
            String p = sp.getString(KEY_POSITION, POS_TOP);
            if (POS_TOP.equals(p) || POS_BOTTOM.equals(p) || POS_LEFT.equals(p) || POS_RIGHT.equals(p)) return p;
        }
        return sp.getBoolean(KEY_SIDE_LEFT, false) ? POS_LEFT : POS_TOP;
    }

    public static void setPosition(Context ctx, String pos) {
        String safe = (POS_BOTTOM.equals(pos) || POS_LEFT.equals(pos) || POS_RIGHT.equals(pos)) ? pos : POS_TOP;
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_POSITION, safe)
                .putBoolean(KEY_SIDE_LEFT, POS_LEFT.equals(safe))
                .apply();
        if (isEnabled(ctx)) startIfPermitted(ctx);
    }

    public static boolean isOnLeftSide(Context ctx) {
        return POS_LEFT.equals(getPosition(ctx));
    }

    public static void toggleSide(Context ctx) {
        String cur = getPosition(ctx);
        if (POS_TOP.equals(cur)) setPosition(ctx, POS_BOTTOM);
        else if (POS_BOTTOM.equals(cur)) setPosition(ctx, POS_RIGHT);
        else if (POS_RIGHT.equals(cur)) setPosition(ctx, POS_LEFT);
        else setPosition(ctx, POS_TOP);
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
            Intent svc = new Intent(ctx, FloatingNavBarService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(svc);
            } else {
                ctx.startService(svc);
            }
        } catch (Exception ignored) {
            try { ctx.startService(new Intent(ctx, FloatingNavBarService.class)); } catch (Exception ignored2) {}
        }
    }

    private void ensureForeground() {
        try {
            String chId = "regiscar_floatbar";
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null && nm.getNotificationChannel(chId) == null) {
                    NotificationChannel ch = new NotificationChannel(chId, "Barra de Volume REGISCAR",
                            NotificationManager.IMPORTANCE_MIN);
                    ch.setSound(null, null);
                    ch.enableVibration(false);
                    nm.createNotificationChannel(ch);
                }
                Notification n = new Notification.Builder(this, chId)
                        .setContentTitle("REGISCAR • Barra de Volume")
                        .setContentText("Ativa sobre todos os aplicativos do ecossistema")
                        .setSmallIcon(R.drawable.ic_launcher)
                        .setOngoing(true)
                        .build();
                startForeground(5041, n);
            }
        } catch (Throwable ignored) {}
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
        ensureForeground();
        try {
            int muteSetting = Settings.System.getInt(getContentResolver(), "mcu_mute_state", 0);
            isMuted = (muteSetting == 1);
        } catch (Throwable ignored) {}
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

        String pos = getPosition(this);
        boolean horizontal = POS_TOP.equals(pos) || POS_BOTTOM.equals(pos);
        int type = (Build.VERSION.SDK_INT >= 26)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.TRANSLUCENT);
        if (POS_TOP.equals(pos)) {
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.x = 0;
            lp.y = dp(4);
        } else if (POS_BOTTOM.equals(pos)) {
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.x = 0;
            lp.y = dp(8);
        } else if (POS_RIGHT.equals(pos)) {
            lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            lp.x = dp(6);
            lp.y = 0;
        } else {
            lp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            lp.x = dp(6);
            lp.y = 0;
        }

        if (!expanded) {
            TextView tab = new TextView(this);
            String arrow = POS_TOP.equals(pos) ? "⌄" : (POS_BOTTOM.equals(pos) ? "⌃" : (POS_RIGHT.equals(pos) ? "❮" : "❯"));
            tab.setText(arrow);
            tab.setTextColor(Color.parseColor("#00E5FF"));
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            tab.setTypeface(null, Typeface.BOLD);
            tab.setGravity(Gravity.CENTER);
            tab.setClickable(true);
            tab.setFocusable(false);
            if (horizontal) tab.setPadding(dp(28), dp(2), dp(28), dp(6));
            else tab.setPadding(dp(10), dp(24), dp(10), dp(24));
            tab.setBackground(makeBg(Color.parseColor("#E6081526"), Color.parseColor("#AA00D4FF"), 14));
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
        bar.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(horizontal ? 8 : 5), dp(horizontal ? 5 : 8), dp(horizontal ? 8 : 5), dp(horizontal ? 5 : 8));
        bar.setBackground(makeBg(Color.parseColor("#E6071526"), Color.parseColor("#9900D4FF"), 18));

        // 1. MUDO (Icon only)
        bar.addView(makeIconBtn(isMuted ? R.drawable.ic_float_mute : R.drawable.ic_float_unmute,
                isMuted ? Color.parseColor("#66FFB74D") : Color.parseColor("#AA132845"),
                horizontal, new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMute(); }
        }));
        // 2. VOLUME - (Icon only)
        bar.addView(makeIconBtn(R.drawable.ic_float_vol_down,
                Color.parseColor("#AA132845"), horizontal, new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVol(AudioManager.ADJUST_LOWER); }
        }));
        // 3. VOLUME + (Icon only)
        bar.addView(makeIconBtn(R.drawable.ic_float_vol_up,
                Color.parseColor("#AA132845"), horizontal, new View.OnClickListener() {
            @Override public void onClick(View v) { adjustVol(AudioManager.ADJUST_RAISE); }
        }));
        // 4. ESCONDER (Icon only)
        bar.addView(makeIconBtn(R.drawable.ic_float_hide,
                Color.parseColor("#880D1D33"), horizontal, new View.OnClickListener() {
            @Override public void onClick(View v) {
                expanded = false;
                rebuildOverlay();
            }
        }));

        overlayView = bar;
        wm.addView(overlayView, lp);
    }

    private ImageView makeIconBtn(int resId, int fill, boolean horizontal, final View.OnClickListener click) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(11), dp(8), dp(11), dp(8));
        iv.setClickable(true);
        iv.setFocusable(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(50), dp(40));
        if (horizontal) {
            lp.leftMargin = dp(4);
            lp.rightMargin = dp(4);
        } else {
            lp.topMargin = dp(4);
            lp.bottomMargin = dp(4);
        }
        iv.setLayoutParams(lp);
        iv.setBackground(makeBg(fill, Color.parseColor("#5500D4FF"), 12));
        iv.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    v.setAlpha(0.50f);
                } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    v.setAlpha(1.0f);
                }
                return false;
            }
        });
        iv.setOnClickListener(click);
        return iv;
    }

    private void adjustVol(int dir) {
        // 1. Exact K4811 / NWD MCU hardware volume broadcast (same protocol as MainActivity.adjustVolume!)
        try {
            if (dir == AudioManager.ADJUST_RAISE) {
                if (isMuted) {
                    isMuted = false;
                    rebuildOverlay();
                }
                Intent unmute = new Intent("com.nwd.action.ACTION_SET_MUTE");
                unmute.putExtra("extra_mute", false);
                sendBroadcast(unmute);
            }
            Intent nwd = new Intent("com.nwd.action.ACTION_KEY_VALUE");
            nwd.putExtra("extra_key_type", (byte) 0);
            nwd.putExtra("extra_key_value", (byte) (dir == AudioManager.ADJUST_RAISE ? 14 : 15));
            sendBroadcast(nwd);
        } catch (Throwable ignored) {}

        // 2. Android STREAM_MUSIC volume with system UI bar (works on all non-NWD head units & streaming apps)
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
            }
        } catch (Throwable ignored) {}
    }

    private void toggleMute() {
        isMuted = !isMuted;
        // 1. Exact K4811 / NWD MCU hardware mute broadcast
        try {
            Intent nwd = new Intent("com.nwd.action.ACTION_SET_MUTE");
            nwd.putExtra("extra_mute", isMuted);
            sendBroadcast(nwd);
        } catch (Throwable ignored) {}

        // 2. Android STREAM_MUSIC mute
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                if (Build.VERSION.SDK_INT >= 23) {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            isMuted ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE,
                            AudioManager.FLAG_SHOW_UI);
                } else {
                    am.setStreamMute(AudioManager.STREAM_MUSIC, isMuted);
                }
            }
        } catch (Throwable ignored) {}
        rebuildOverlay();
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
