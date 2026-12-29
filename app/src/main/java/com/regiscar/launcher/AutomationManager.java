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

    public static final int CAM_MODE_NO_360 = 0;         // Só câmera de ré ou ré + dianteira (NÃO chama RegisCar 360)
    public static final int CAM_MODE_360_REGISCAR = 1;   // Possui Câmera 360° -> abre RegisCar 360 ao engatar a Ré
    public static final int CAM_MODE_360_ORIGINAL = 2;   // Possui Câmera 360° -> mantém app 360 original na Ré

    /** Returns camera setup mode: 0=No 360 (Rear/Front only), 1=Has 360 (RegisCar 360 on reverse), 2=Has 360 (OEM on reverse). */
    public int getVehicleCameraMode() {
        if (prefs.contains("vehicle_camera_mode")) {
            return prefs.getInt("vehicle_camera_mode", CAM_MODE_NO_360);
        }
        // Smart default: only default to NO_360 unless user explicitly activates 360° (or reverse flag was already enabled)
        String raw = readReverseFlagRaw();
        if (raw != null && raw.startsWith("1")) return CAM_MODE_360_REGISCAR;
        return CAM_MODE_NO_360;
    }

    public void setVehicleCameraMode(int mode) {
        int clamped = (mode < 0 || mode > 2) ? CAM_MODE_NO_360 : mode;
        prefs.edit().putInt("vehicle_camera_mode", clamped).apply();
        boolean openRegis360 = (clamped == CAM_MODE_360_REGISCAR);
        prefs.edit().putBoolean("reverse_open_360", openRegis360).apply();
        int delaySec = getReverseExitFrontDelaySec();
        try {
            java.io.File dir = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "RegisCar");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "reverse_360.flag");
            java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
            fos.write(((openRegis360 ? "1" : "0") + ":" + delaySec).getBytes("UTF-8"));
            fos.close();
        } catch (Exception ignored) {}
    }

    public boolean hasCamera360() {
        int m = getVehicleCameraMode();
        return m == CAM_MODE_360_REGISCAR || m == CAM_MODE_360_ORIGINAL;
    }

    /** True ONLY when the car has 360° camera configured AND set to launch RegisCar 360 on Reverse! */
    public boolean isReverse360Enabled() {
        return getVehicleCameraMode() == CAM_MODE_360_REGISCAR;
    }

    public int getReverseExitFrontDelaySec() {
        String raw = readReverseFlagRaw();
        if (raw != null && raw.contains(":")) {
            try {
                return Integer.parseInt(raw.substring(raw.indexOf(':') + 1).trim());
            } catch (Exception ignored) {}
        }
        return 0;
    }

    private String readReverseFlagRaw() {
        try {
            java.io.File f = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "RegisCar/reverse_360.flag");
            if (f.exists() && f.length() > 0) {
                java.io.FileInputStream fis = new java.io.FileInputStream(f);
                byte[] b = new byte[(int) Math.min(16, f.length())];
                int n = fis.read(b);
                fis.close();
                if (n > 0) return new String(b, 0, n, "UTF-8").trim();
            }
        } catch (Exception ignored) {}
        return null;
    }

    public void setReverse360Enabled(boolean enabled) {
        setVehicleCameraMode(enabled ? CAM_MODE_360_REGISCAR : CAM_MODE_NO_360);
    }

    // =========================================================================
    // BOOT / ACC-ON GUARD (PREVENT OEM RADIO FROM TAKING OVER ON CAR STARTUP)
    // =========================================================================
    public boolean isBootKeepLauncherEnabled() {
        return prefs.getBoolean("boot_keep_launcher", true);
    }

    public void setBootKeepLauncherEnabled(boolean enabled) {
        prefs.edit().putBoolean("boot_keep_launcher", enabled).apply();
    }

    public int getBootGuardDurationSec() {
        return prefs.getInt("boot_guard_sec", 14);
    }

    public void setBootGuardDurationSec(int sec) {
        prefs.edit().putInt("boot_guard_sec", Math.max(6, Math.min(30, sec))).apply();
    }

    public void recordBootAccTrigger(String reason) {
        prefs.edit()
                .putLong("last_boot_acc_ms", System.currentTimeMillis())
                .putString("last_boot_acc_reason", reason == null ? "" : reason)
                .apply();
    }

    public long getLastBootAccMs() {
        return prefs.getLong("last_boot_acc_ms", 0L);
    }

    public String getLastBootAccReason() {
        return prefs.getString("last_boot_acc_reason", "");
    }
}
