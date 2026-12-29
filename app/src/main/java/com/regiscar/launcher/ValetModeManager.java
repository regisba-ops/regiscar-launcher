package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.text.TextUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Gerenciador do Modo Manobrista (Valet Mode) da REGISCAR Launcher.
 * - Armazena a senha numérica (4 a 8 dígitos) com hash SHA-256.
 * - Persiste o estado ativo entre reinicializações da central (ACC OFF/ON).
 * - Registra telemetria da sessão (tempo, distância, velocidade máxima e tentativas de senha erradas)
 *   para apresentar relatório ao proprietário no desbloqueio.
 */
public class ValetModeManager {
    private static final String PREFS = "regiscar_valet_prefs";
    private static final String KEY_PIN_HASH = "pin_hash";
    private static final String KEY_ACTIVE = "valet_active";
    private static final String KEY_MUTE_AUDIO = "valet_mute_audio";
    private static final String KEY_ALLOW_REVERSE = "valet_allow_reverse";
    private static final String KEY_START_MS = "session_start_ms";
    private static final String KEY_MAX_SPEED = "session_max_speed";
    private static final String KEY_DIST_METERS = "session_dist_m";
    private static final String KEY_FAILED_TOTAL = "session_failed_total";
    private static final String KEY_FAILED_STREAK = "session_failed_streak";
    private static final String KEY_LOCKOUT_UNTIL = "session_lockout_until";
    private static final String KEY_LAST_REPORT = "last_report_summary";

    public static final int SPEED_WARNING_KMH = 40;
    public static final int MAX_STREAK_BEFORE_LOCKOUT = 5;
    public static final long LOCKOUT_MS = 30000L;

    public static class SessionReport {
        public long startMs;
        public long endMs;
        public long durationSec;
        public int maxSpeedKmh;
        public double distanceKm;
        public int failedAttempts;
    }

    private final SharedPreferences sp;
    private double lastLat = Double.NaN;
    private double lastLon = Double.NaN;

    public ValetModeManager(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isValetActive(Context ctx) {
        if (ctx == null) return false;
        return ctx.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ACTIVE, false);
    }

    public boolean hasPin() {
        return !TextUtils.isEmpty(sp.getString(KEY_PIN_HASH, ""));
    }

    public boolean setPin(String rawPin) {
        String clean = sanitizePin(rawPin);
        if (clean.length() < 4 || clean.length() > 8) return false;
        sp.edit().putString(KEY_PIN_HASH, sha256("regiscar_valet_v1:" + clean)).apply();
        return true;
    }

    public void clearPin() {
        sp.edit()
                .remove(KEY_PIN_HASH)
                .putBoolean(KEY_ACTIVE, false)
                .apply();
    }

    public boolean verifyPin(String rawPin) {
        String saved = sp.getString(KEY_PIN_HASH, "");
        if (TextUtils.isEmpty(saved)) return false;
        String clean = sanitizePin(rawPin);
        if (clean.isEmpty()) return false;
        return saved.equals(sha256("regiscar_valet_v1:" + clean));
    }

    public boolean isActive() {
        return sp.getBoolean(KEY_ACTIVE, false);
    }

    public boolean isMuteAudioEnabled() {
        return sp.getBoolean(KEY_MUTE_AUDIO, true);
    }

    public void setMuteAudioEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_MUTE_AUDIO, enabled).apply();
    }

    public boolean isAllowReverseCamEnabled() {
        return sp.getBoolean(KEY_ALLOW_REVERSE, true);
    }

    public void setAllowReverseCamEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_ALLOW_REVERSE, enabled).apply();
    }

    public boolean activate() {
        if (!hasPin()) return false;
        lastLat = Double.NaN;
        lastLon = Double.NaN;
        sp.edit()
                .putBoolean(KEY_ACTIVE, true)
                .putLong(KEY_START_MS, System.currentTimeMillis())
                .putInt(KEY_MAX_SPEED, 0)
                .putFloat(KEY_DIST_METERS, 0f)
                .putInt(KEY_FAILED_TOTAL, 0)
                .putInt(KEY_FAILED_STREAK, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .apply();
        return true;
    }

    public SessionReport deactivateWithReport() {
        long now = System.currentTimeMillis();
        long start = sp.getLong(KEY_START_MS, now);
        SessionReport r = new SessionReport();
        r.startMs = start;
        r.endMs = now;
        r.durationSec = Math.max(0L, (now - start) / 1000L);
        r.maxSpeedKmh = sp.getInt(KEY_MAX_SPEED, 0);
        r.distanceKm = sp.getFloat(KEY_DIST_METERS, 0f) / 1000.0;
        r.failedAttempts = sp.getInt(KEY_FAILED_TOTAL, 0);

        String summary = formatReportLine(r);
        sp.edit()
                .putBoolean(KEY_ACTIVE, false)
                .putInt(KEY_FAILED_STREAK, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .putString(KEY_LAST_REPORT, summary)
                .apply();
        lastLat = Double.NaN;
        lastLon = Double.NaN;
        return r;
    }

    public String getLastReportSummary() {
        return sp.getString(KEY_LAST_REPORT, "");
    }

    public long getSessionStartMs() {
        return sp.getLong(KEY_START_MS, System.currentTimeMillis());
    }

    public int getSessionMaxSpeedKmh() {
        return sp.getInt(KEY_MAX_SPEED, 0);
    }

    public double getSessionDistanceKm() {
        return sp.getFloat(KEY_DIST_METERS, 0f) / 1000.0;
    }

    public int getFailedAttemptsTotal() {
        return sp.getInt(KEY_FAILED_TOTAL, 0);
    }

    public int getLockoutRemainingSec() {
        long until = sp.getLong(KEY_LOCKOUT_UNTIL, 0L);
        long rem = until - System.currentTimeMillis();
        if (rem <= 0L) return 0;
        return (int) Math.ceil(rem / 1000.0);
    }

    public int recordFailedAttempt() {
        int total = sp.getInt(KEY_FAILED_TOTAL, 0) + 1;
        int streak = sp.getInt(KEY_FAILED_STREAK, 0) + 1;
        SharedPreferences.Editor ed = sp.edit()
                .putInt(KEY_FAILED_TOTAL, total)
                .putInt(KEY_FAILED_STREAK, streak);
        if (streak >= MAX_STREAK_BEFORE_LOCKOUT) {
            ed.putLong(KEY_LOCKOUT_UNTIL, System.currentTimeMillis() + LOCKOUT_MS);
            ed.putInt(KEY_FAILED_STREAK, 0);
        }
        ed.apply();
        return total;
    }

    public void recordGpsUpdate(double lat, double lon, int speedKmh) {
        if (!isActive()) return;
        SharedPreferences.Editor ed = null;
        int curMax = sp.getInt(KEY_MAX_SPEED, 0);
        if (speedKmh > curMax && speedKmh < 260) {
            ed = sp.edit();
            ed.putInt(KEY_MAX_SPEED, speedKmh);
        }
        if (!Double.isNaN(lastLat) && !Double.isNaN(lastLon)) {
            float[] res = new float[1];
            Location.distanceBetween(lastLat, lastLon, lat, lon, res);
            float d = res[0];
            if (d >= 8f && d <= 1500f) {
                float totalM = sp.getFloat(KEY_DIST_METERS, 0f) + d;
                if (ed == null) ed = sp.edit();
                ed.putFloat(KEY_DIST_METERS, totalM);
                lastLat = lat;
                lastLon = lon;
            }
        } else {
            lastLat = lat;
            lastLon = lon;
        }
        if (ed != null) ed.apply();
    }

    public static String formatDuration(long sec) {
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        if (h > 0) return String.format(Locale.US, "%dh %02dmin", h, m);
        if (m > 0) return String.format(Locale.US, "%dmin %02ds", m, s);
        return s + "s";
    }

    public static String formatReportLine(SessionReport r) {
        if (r == null) return "";
        String dt = new SimpleDateFormat("dd/MM HH:mm", new Locale("pt", "BR")).format(new Date(r.endMs));
        return String.format(new Locale("pt", "BR"),
                "%s • Tempo: %s • Dist.: %.2f km • Vel. máx: %d km/h • Senhas erradas: %d",
                dt, formatDuration(r.durationSec), r.distanceKm, r.maxSpeedKmh, r.failedAttempts);
    }

    public static String sanitizePin(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[^0-9]", "");
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format(Locale.US, "%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(input.hashCode());
        }
    }
}
