package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Manages Startup Automations (auto-launch app, auto-play media, safe startup volume)
 * and Steering Wheel Controls (SWC) button actions for K4811 NWD & standard Android head units.
 */
public class AutomationManager {
    private static final String PREFS = "regiscar_automation_prefs";

    public static final String AUTO_APP_NONE = "none";
    public static final String AUTO_APP_COCKPIT = "cockpit";
    public static final String AUTO_APP_WAZE = "com.waze";
    public static final String AUTO_APP_MAPS = "com.google.android.apps.maps";
    public static final String AUTO_APP_RADIO = "com.lelong.k4811.radio";
    public static final String AUTO_APP_PLAYER = "com.regiscar.player";
    public static final String AUTO_APP_360 = "com.regiscar.cam360";
    public static final String AUTO_APP_SPOTIFY = "com.spotify.music";

    public static final String SWC_MODE_CYCLE_AUDIO = "cycle_audio";
    public static final String SWC_MODE_COCKPIT = "open_cockpit";
    public static final String SWC_MODE_360 = "open_360";
    public static final String SWC_MODE_DAY_NIGHT = "toggle_day_night";

    public static final String[][] AUTO_APP_OPTIONS = new String[][]{
            {AUTO_APP_NONE, "Nenhum (Permanecer na Home)"},
            {AUTO_APP_COCKPIT, "Modo Cockpit (Tela Cheia)"},
            {AUTO_APP_WAZE, "Waze (Navegação)"},
            {AUTO_APP_MAPS, "Google Maps"},
            {AUTO_APP_RADIO, "RegisCar Rádio"},
            {AUTO_APP_PLAYER, "RegisCar Player (MP3/USB)"},
            {AUTO_APP_360, "RegisCar 360 (Câmeras/DVR)"},
            {AUTO_APP_SPOTIFY, "Spotify"}
    };

    public static final String[][] SWC_MODE_OPTIONS = new String[][]{
            {SWC_MODE_CYCLE_AUDIO, "Alternar Fonte de Áudio (Rádio → Spotify → YT → MP3)"},
            {SWC_MODE_COCKPIT, "Abrir Modo Cockpit (Tela Cheia)"},
            {SWC_MODE_360, "Abrir RegisCar 360"},
            {SWC_MODE_DAY_NIGHT, "Alternar Tema Dia / Noite"}
    };

    private static boolean startupRanThisProcess = false;

    private final SharedPreferences prefs;

    public AutomationManager(Context ctx) {
        this.prefs = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean shouldRunStartupOnce() {
        if (startupRanThisProcess) return false;
        startupRanThisProcess = true;
        return true;
    }

    public String getAutoLaunchApp() {
        return prefs.getString("auto_app", AUTO_APP_NONE);
    }

    public void setAutoLaunchApp(String id) {
        prefs.edit().putString("auto_app", id == null ? AUTO_APP_NONE : id).apply();
    }

    public String getAutoLaunchAppLabel() {
        String cur = getAutoLaunchApp();
        for (String[] o : AUTO_APP_OPTIONS) if (o[0].equals(cur)) return o[1];
        return AUTO_APP_OPTIONS[0][1];
    }

    public int getStartupDelaySec() {
        return prefs.getInt("startup_delay_sec", 5);
    }

    public void setStartupDelaySec(int sec) {
        prefs.edit().putInt("startup_delay_sec", Math.max(2, Math.min(20, sec))).apply();
    }

    public boolean isAutoPlayMedia() {
        return prefs.getBoolean("auto_play_media", false);
    }

    public void setAutoPlayMedia(boolean enabled) {
        prefs.edit().putBoolean("auto_play_media", enabled).apply();
    }

    /** 0 = disabled, >0 = target Android STREAM_MUSIC level on startup (e.g. 5, 8, 10, 12). */
    public int getStartupVolumeLevel() {
        return prefs.getInt("startup_volume", 0);
    }

    public void setStartupVolumeLevel(int level) {
        prefs.edit().putInt("startup_volume", Math.max(0, Math.min(15, level))).apply();
    }

    public boolean isSwcEnabled() {
        return prefs.getBoolean("swc_enabled", true);
    }

    public void setSwcEnabled(boolean enabled) {
        prefs.edit().putBoolean("swc_enabled", enabled).apply();
    }

    public String getSwcModeAction() {
        return prefs.getString("swc_mode_action", SWC_MODE_CYCLE_AUDIO);
    }

    public void setSwcModeAction(String action) {
        prefs.edit().putString("swc_mode_action", action == null ? SWC_MODE_CYCLE_AUDIO : action).apply();
    }

    public String getSwcModeActionLabel() {
        String cur = getSwcModeAction();
        for (String[] o : SWC_MODE_OPTIONS) if (o[0].equals(cur)) return o[1];
        return SWC_MODE_OPTIONS[0][1];
    }

    public boolean isSwcVoiceSummaryEnabled() {
        return prefs.getBoolean("swc_voice_summary", true);
    }

    public void setSwcVoiceSummaryEnabled(boolean enabled) {
        prefs.edit().putBoolean("swc_voice_summary", enabled).apply();
    }

    public String getLastSwcEvent() {
        return prefs.getString("last_swc_event", "Nenhum botão pressionado ainda");
    }

    public void recordSwcEvent(String desc) {
        prefs.edit().putString("last_swc_event", desc).apply();
    }

    /** Whether shifting into Reverse (K4811 ACTION_BACKCAR_STATE_CHANGE) should automatically open RegisCar 360. */
    public boolean isReverse360Enabled() {
        try {
            java.io.File f = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "RegisCar/reverse_360.flag");
            if (f.exists() && f.length() > 0) {
                java.io.FileInputStream fis = new java.io.FileInputStream(f);
                byte[] b = new byte[(int) Math.min(8, f.length())];
                int n = fis.read(b);
                fis.close();
                if (n > 0) return new String(b, 0, n, "UTF-8").trim().equals("1");
            }
        } catch (Exception ignored) {}
        return prefs.getBoolean("reverse_open_360", true);
    }

    public void setReverse360Enabled(boolean enabled) {
        prefs.edit().putBoolean("reverse_open_360", enabled).apply();
        try {
            java.io.File dir = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "RegisCar");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "reverse_360.flag");
            java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
            fos.write((enabled ? "1" : "0").getBytes("UTF-8"));
            fos.close();
        } catch (Exception ignored) {}
    }
}
