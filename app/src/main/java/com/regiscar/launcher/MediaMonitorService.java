package com.regiscar.launcher;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.KeyEvent;

import java.util.List;

public class MediaMonitorService extends NotificationListenerService {

    public static class NavState {
        public final String packageName;
        public final String appName;
        public final String title;
        public final String subtitle;
        public final long updatedMs;

        public NavState(String packageName, String appName, String title, String subtitle, long updatedMs) {
            this.packageName = packageName == null ? "" : packageName;
            this.appName = appName == null ? "" : appName;
            this.title = title == null ? "" : title;
            this.subtitle = subtitle == null ? "" : subtitle;
            this.updatedMs = updatedMs;
        }
    }

    private static volatile NavState activeNav = null;

    public static NavState getActiveNavigation() {
        NavState s = activeNav;
        if (s != null && (System.currentTimeMillis() - s.updatedMs) > 120000L) {
            return null;
        }
        return s;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        String pkg = sbn.getPackageName();
        if (!"com.waze".equals(pkg) && !"com.google.android.apps.maps".equals(pkg)) return;
        try {
            Notification n = sbn.getNotification();
            if (n == null || n.extras == null) return;
            Bundle ex = n.extras;
            CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence tx = ex.getCharSequence(Notification.EXTRA_TEXT);
            CharSequence sub = ex.getCharSequence(Notification.EXTRA_SUB_TEXT);
            String titleStr = t != null ? t.toString().trim() : "";
            String textStr = tx != null ? tx.toString().trim() : "";
            String subStr = sub != null ? sub.toString().trim() : "";
            if (titleStr.isEmpty() && textStr.isEmpty()) return;
            String combinedSub = textStr;
            if (!subStr.isEmpty() && !combinedSub.contains(subStr)) {
                combinedSub = combinedSub.isEmpty() ? subStr : (combinedSub + " • " + subStr);
            }
            String appLabel = "com.waze".equals(pkg) ? "Waze" : "Google Maps";
            activeNav = new NavState(pkg, appLabel, titleStr, combinedSub, System.currentTimeMillis());
        } catch (Throwable ignored) {}
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) return;
        String pkg = sbn.getPackageName();
        NavState cur = activeNav;
        if (cur != null && cur.packageName.equals(pkg)) {
            activeNav = null;
        }
    }

    public static class NowPlaying {
        public String packageName = "";
        public String appLabel = "";
        public String title = "";
        public String artist = "";
        public boolean isPlaying = false;
        public Bitmap artwork = null;
        public boolean hasActiveSession = false;
    }

    public static boolean isNotificationAccessEnabled(Context ctx) {
        try {
            String flat = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
            if (TextUtils.isEmpty(flat)) return false;
            return flat.contains(ctx.getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    public static void openNotificationAccessSettings(Context ctx) {
        try {
            Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    public static NowPlaying querySession(Context ctx, String preferredPackage) {
        NowPlaying np = new NowPlaying();
        if (!isNotificationAccessEnabled(ctx)) return np;
        try {
            MediaSessionManager msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return np;
            ComponentName cn = new ComponentName(ctx, MediaMonitorService.class);
            List<MediaController> controllers = msm.getActiveSessions(cn);
            if (controllers == null || controllers.isEmpty()) return np;

            MediaController chosen = null;
            if (!TextUtils.isEmpty(preferredPackage)) {
                for (MediaController mc : controllers) {
                    if (preferredPackage.equals(mc.getPackageName())) {
                        chosen = mc;
                        break;
                    }
                }
            }
            if (chosen == null && TextUtils.isEmpty(preferredPackage)) {
                for (MediaController mc : controllers) {
                    PlaybackState st = mc.getPlaybackState();
                    if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                        chosen = mc;
                        break;
                    }
                }
                if (chosen == null) chosen = controllers.get(0);
            }

            if (chosen != null) {
                np.hasActiveSession = true;
                np.packageName = chosen.getPackageName();
                np.appLabel = resolveAppName(ctx, np.packageName);
                PlaybackState st = chosen.getPlaybackState();
                np.isPlaying = (st != null && st.getState() == PlaybackState.STATE_PLAYING);
                MediaMetadata meta = chosen.getMetadata();
                if (meta != null) {
                    CharSequence t = meta.getText(MediaMetadata.METADATA_KEY_TITLE);
                    CharSequence a = meta.getText(MediaMetadata.METADATA_KEY_ARTIST);
                    if (TextUtils.isEmpty(a)) a = meta.getText(MediaMetadata.METADATA_KEY_ALBUM);
                    np.title = t != null ? t.toString() : "";
                    np.artist = a != null ? a.toString() : "";
                    Bitmap art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                    if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
                    if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                    np.artwork = art;
                }
            }
        } catch (Exception ignored) {
        }
        return np;
    }

    public static void sendMediaCommand(Context ctx, String preferredPackage, int keyCode) {
        // 1. Try direct MediaController transport control if notification access is enabled
        if (isNotificationAccessEnabled(ctx)) {
            try {
                MediaSessionManager msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
                if (msm != null) {
                    ComponentName cn = new ComponentName(ctx, MediaMonitorService.class);
                    List<MediaController> controllers = msm.getActiveSessions(cn);
                    if (controllers != null && !controllers.isEmpty()) {
                        MediaController target = null;
                        if (!TextUtils.isEmpty(preferredPackage)) {
                            for (MediaController mc : controllers) {
                                if (preferredPackage.equals(mc.getPackageName())) {
                                    target = mc;
                                    break;
                                }
                            }
                        }
                        if (target == null) target = controllers.get(0);
                        MediaController.TransportControls tc = target.getTransportControls();
                        if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
                            tc.skipToPrevious();
                            return;
                        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
                            tc.skipToNext();
                            return;
                        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY) {
                            tc.play();
                            return;
                        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                            tc.pause();
                            return;
                        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                            PlaybackState st = target.getPlaybackState();
                            if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                                tc.pause();
                            } else {
                                tc.play();
                            }
                            return;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Fallback: global AudioManager media key dispatch (works without special permissions)
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                long now = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
            }
        } catch (Exception ignored) {
        }
    }

    public static void pauseAllOtherSessions(Context ctx, String exceptPackage) {
        if (isNotificationAccessEnabled(ctx)) {
            try {
                MediaSessionManager msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
                if (msm != null) {
                    ComponentName cn = new ComponentName(ctx, MediaMonitorService.class);
                    List<MediaController> controllers = msm.getActiveSessions(cn);
                    if (controllers != null) {
                        for (MediaController mc : controllers) {
                            String p = mc.getPackageName();
                            if (!TextUtils.isEmpty(exceptPackage) && exceptPackage.equals(p)) continue;
                            PlaybackState st = mc.getPlaybackState();
                            if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                                mc.getTransportControls().pause();
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        // Also dispatch a global PAUSE key when switching away from all streaming apps (e.g. to FM Radio)
        if (TextUtils.isEmpty(exceptPackage)) {
            try {
                AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null && am.isMusicActive()) {
                    long now = SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                    am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                }
            } catch (Throwable ignored) {}
        }
    }

    private static String resolveAppName(Context ctx, String pkg) {
        if (TextUtils.isEmpty(pkg)) return "";
        try {
            PackageManager pm = ctx.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }
}
