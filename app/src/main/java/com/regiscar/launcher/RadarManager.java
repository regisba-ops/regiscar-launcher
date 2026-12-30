package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Environment;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Real-time Speed Camera (Radar), Lombada Eletrônica & Road Speed Limit Engine for REGISCAR Launcher v4.4.0.
 *
 * 4 Data Sources (100% open, legal, free & offline-capable):
 * 1. OpenStreetMap Overpass API (25 km radius across 4 mirrors):
 *      - Speed cameras (node/way highway=speed_camera)
 *      - Lombadas Eletrônicas / Redutores (node highway=speed_display)
 *      - Enforcement RELATIONS (relation[type=enforcement] — primary format used in OSM Brazil!)
 *      - Semáforos com Radar (enforcement=traffic_signals) & Velocidade Média (enforcement=average_speed)
 *      - Optional physical speed bumps (traffic_calming=bump|hump|table)
 * 2. Rede Colaborativa REGISCAR (Waze-style crowdsourcing via Firebase RTDB community_radars, cached offline)
 * 3. Auto-imported MapaRadar / iGO / CSV files from /sdcard/RegisCar/ AND /sdcard/Download/
 * 4. User-marked radars saved directly on the head unit (/sdcard/RegisCar/radares_user.json)
 *
 * Supports 3 progressive alert aggressiveness levels based on GPS speed vs limit:
 * - LEVEL_INFO (1): Safe speed below limit -> clean informative radar sign + gentle chime
 * - LEVEL_WARN_NEAR (2): Speed approaching limit (within 10 km/h) -> amber pulsing alert + double beep
 * - LEVEL_CRITICAL_OVER (3): Speed ABOVE limit (+ tolerance) -> intense flashing red alert + urgent alarm beeps + TTS voice!
 */
public class RadarManager {
    private static final String PREFS = "regiscar_radar_prefs";

    public static final int LEVEL_NONE = 0;
    public static final int LEVEL_INFO = 1;
    public static final int LEVEL_WARN_NEAR = 2;
    public static final int LEVEL_CRITICAL_OVER = 3;

    public static final int CAT_RADAR = 1;
    public static final int CAT_SPEED_LIMIT = 2;
    public static final int CAT_BUMP = 3;

    public static class RadarPoint {
        public final String id;
        public final double lat;
        public final double lon;
        public final int limitKmh;
        public final String typeLabel; // "Radar Fixo", "Lombada Eletrônica", "Semáforo c/ Radar", "Radar Móvel", "Lombada Física"
        public final int directionDeg; // -1 = all directions
        public final boolean bidirectional; // true = matches directionDeg AND directionDeg+180
        public final boolean isPhysicalBump;

        public RadarPoint(String id, double lat, double lon, int limitKmh, String typeLabel, int directionDeg) {
            this(id, lat, lon, limitKmh, typeLabel, directionDeg, false, false);
        }

        public RadarPoint(String id, double lat, double lon, int limitKmh, String typeLabel,
                          int directionDeg, boolean bidirectional, boolean isPhysicalBump) {
            this.id = id;
            this.lat = lat;
            this.lon = lon;
            this.limitKmh = limitKmh > 0 ? limitKmh : (isPhysicalBump ? 30 : 60);
            this.typeLabel = TextUtils.isEmpty(typeLabel) ? "Radar Fixo" : typeLabel;
            this.directionDeg = directionDeg;
            this.bidirectional = bidirectional;
            this.isPhysicalBump = isPhysicalBump;
        }
    }

    public static class AlertState {
        public final int level;              // 0..3
        public final boolean isRadar;        // true = speed camera / lombada ahead, false = road speed limit alert
        public final int limitKmh;
        public final int currentSpeedKmh;
        public final int distanceMeters;     // -1 when road limit only
        public final String title;
        public final String subtitle;
        public final String roadName;
        public final int roadSpeedLimitKmh;  // always populated if known (>0)
        public final String radarId;
        public final int category;           // CAT_RADAR, CAT_SPEED_LIMIT, CAT_BUMP
        public final boolean isPhysicalBump; // true = quebra-molas / lombada física (placa A-18)

        public AlertState(int level, boolean isRadar, int limitKmh, int currentSpeedKmh,
                          int distanceMeters, String title, String subtitle,
                          String roadName, int roadSpeedLimitKmh, String radarId) {
            this(level, isRadar, limitKmh, currentSpeedKmh, distanceMeters, title, subtitle,
                    roadName, roadSpeedLimitKmh, radarId,
                    isRadar ? CAT_RADAR : CAT_SPEED_LIMIT, false);
        }

        public AlertState(int level, boolean isRadar, int limitKmh, int currentSpeedKmh,
                          int distanceMeters, String title, String subtitle,
                          String roadName, int roadSpeedLimitKmh, String radarId,
                          int category, boolean isPhysicalBump) {
            this.level = level;
            this.isRadar = isRadar;
            this.limitKmh = limitKmh;
            this.currentSpeedKmh = currentSpeedKmh;
            this.distanceMeters = distanceMeters;
            this.title = title;
            this.subtitle = subtitle;
            this.roadName = roadName == null ? "" : roadName;
            this.roadSpeedLimitKmh = roadSpeedLimitKmh;
            this.radarId = radarId == null ? "" : radarId;
            this.category = category;
            this.isPhysicalBump = isPhysicalBump;
        }

        public static AlertState none(int speedKmh, int roadLimitKmh, String roadName) {
            return new AlertState(LEVEL_NONE, false, roadLimitKmh, speedKmh, -1, "", "", roadName, roadLimitKmh, "", CAT_SPEED_LIMIT, false);
        }
    }

    public interface SyncCallback {
        void onSyncFinished(boolean ok, int totalRadars, String message);
    }

    private static RadarManager instance;

    private final Context ctx;
    private final SharedPreferences prefs;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final ExecutorService audioBg = Executors.newSingleThreadExecutor();

    private final List<RadarPoint> osmRadars = new CopyOnWriteArrayList<RadarPoint>();
    private final List<RadarPoint> communityRadars = new CopyOnWriteArrayList<RadarPoint>();
    private final List<RadarPoint> customRadars = new CopyOnWriteArrayList<RadarPoint>();
    private final List<RadarPoint> userRadars = new CopyOnWriteArrayList<RadarPoint>();

    private volatile double lastOsmFetchLat = Double.NaN;
    private volatile double lastOsmFetchLon = Double.NaN;
    private volatile long lastOsmFetchMs = 0L;
    private volatile long lastOsmAttemptMs = 0L;
    private volatile boolean isFetchingOsm = false;
    private volatile long lastCommunityFetchMs = 0L;

    private volatile String lastSyncStatusMsg = "Aguardando sinal GPS para sincronizar radares da região...";
    private volatile String loadedCustomFilesSummary = "Nenhum arquivo .txt encontrado";

    private volatile double lastRoadQueryLat = Double.NaN;
    private volatile double lastRoadQueryLon = Double.NaN;
    private volatile long lastRoadQueryMs = 0L;
    private volatile int currentRoadLimitKmh = 0;
    private volatile String currentRoadName = "";

    private long lastBeepMs = 0L;
    private String lastBeepKey = "";
    private long lastVoiceMs = 0L;
    private String lastVoicedKey = "";
    private String dismissedRadarId = "";
    private long dismissedUntilMs = 0L;

    // Demo test override (when user tests alerts from Config without driving!)
    private volatile AlertState demoOverride = null;
    private volatile long demoExpiresMs = 0L;

    public static synchronized RadarManager getInstance(Context ctx) {
        if (instance == null) {
            instance = new RadarManager(ctx.getApplicationContext());
        }
        return instance;
    }

    private RadarManager(Context ctx) {
        this.ctx = ctx;
        this.prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        loadOfflineCaches();
        // Pull collaborative REGISCAR community radars in background right on startup
        fetchCommunityRadarsAsync();
    }

    // ---- SETTINGS ----
    public boolean isRadarAlertsEnabled() {
        return prefs.getBoolean("radar_enabled", true);
    }

    public void setRadarAlertsEnabled(boolean enabled) {
        prefs.edit().putBoolean("radar_enabled", enabled).apply();
    }

    public boolean isRoadLimitAlertsEnabled() {
        return prefs.getBoolean("road_limit_enabled", true);
    }

    public void setRoadLimitAlertsEnabled(boolean enabled) {
        prefs.edit().putBoolean("road_limit_enabled", enabled).apply();
    }

    public boolean isPhysicalBumpsEnabled() {
        return prefs.getBoolean("physical_bumps_enabled", true);
    }

    public void setPhysicalBumpsEnabled(boolean enabled) {
        prefs.edit().putBoolean("physical_bumps_enabled", enabled).apply();
    }

    public boolean isCommunityShareEnabled() {
        return prefs.getBoolean("community_share_enabled", true);
    }

    public void setCommunityShareEnabled(boolean enabled) {
        prefs.edit().putBoolean("community_share_enabled", enabled).apply();
    }

    // ---- INDEPENDENT BEEP & VOLUME SETTINGS PER CATEGORY (v4.8.0) ----
    public boolean isRadarBeepEnabled() {
        return prefs.getBoolean("beep_radar_enabled", prefs.getBoolean("sound_enabled", true));
    }

    public void setRadarBeepEnabled(boolean enabled) {
        prefs.edit().putBoolean("beep_radar_enabled", enabled).apply();
    }

    public int getRadarBeepVolume() {
        return prefs.getInt("beep_radar_vol", 85);
    }

    public void setRadarBeepVolume(int pct) {
        prefs.edit().putInt("beep_radar_vol", Math.max(0, Math.min(100, pct))).apply();
    }

    public boolean isSpeedLimitBeepEnabled() {
        return prefs.getBoolean("beep_speed_enabled", prefs.getBoolean("sound_enabled", true));
    }

    public void setSpeedLimitBeepEnabled(boolean enabled) {
        prefs.edit().putBoolean("beep_speed_enabled", enabled).apply();
    }

    public int getSpeedLimitBeepVolume() {
        return prefs.getInt("beep_speed_vol", 85);
    }

    public void setSpeedLimitBeepVolume(int pct) {
        prefs.edit().putInt("beep_speed_vol", Math.max(0, Math.min(100, pct))).apply();
    }

    public boolean isBumpBeepEnabled() {
        return prefs.getBoolean("beep_bump_enabled", prefs.getBoolean("sound_enabled", true));
    }

    public void setBumpBeepEnabled(boolean enabled) {
        prefs.edit().putBoolean("beep_bump_enabled", enabled).apply();
    }

    public int getBumpBeepVolume() {
        return prefs.getInt("beep_bump_vol", 80);
    }

    public void setBumpBeepVolume(int pct) {
        prefs.edit().putInt("beep_bump_vol", Math.max(0, Math.min(100, pct))).apply();
    }

    public boolean isSoundAlertsEnabled() {
        return isRadarBeepEnabled() || isSpeedLimitBeepEnabled() || isBumpBeepEnabled();
    }

    public void setSoundAlertsEnabled(boolean enabled) {
        prefs.edit()
                .putBoolean("sound_enabled", enabled)
                .putBoolean("beep_radar_enabled", enabled)
                .putBoolean("beep_speed_enabled", enabled)
                .putBoolean("beep_bump_enabled", enabled)
                .apply();
    }

    public void testCategoryBeep(int category) {
        int vol = (category == CAT_BUMP) ? getBumpBeepVolume()
                : (category == CAT_SPEED_LIMIT ? getSpeedLimitBeepVolume() : getRadarBeepVolume());
        if (vol <= 0) vol = 50;
        int lvl = (category == CAT_SPEED_LIMIT) ? LEVEL_CRITICAL_OVER : LEVEL_WARN_NEAR;
        playCategoryBeep(category, lvl, vol);
    }

    public boolean isVoiceAlertsEnabled() {
        return prefs.getBoolean("voice_enabled", false);
    }

    public void setVoiceAlertsEnabled(boolean enabled) {
        prefs.edit().putBoolean("voice_enabled", enabled).apply();
    }

    public int getAlertDistanceMeters() {
        return prefs.getInt("alert_dist_m", 50);
    }

    public void setAlertDistanceMeters(int meters) {
        prefs.edit().putInt("alert_dist_m", Math.max(50, Math.min(1500, meters))).apply();
    }

    public int getSpeedToleranceKmh() {
        return prefs.getInt("speed_tol_kmh", 3);
    }

    public void setSpeedToleranceKmh(int kmh) {
        prefs.edit().putInt("speed_tol_kmh", Math.max(0, Math.min(15, kmh))).apply();
    }

    public int getTotalKnownRadarsCount() {
        return osmRadars.size() + communityRadars.size() + customRadars.size() + userRadars.size();
    }

    public int getOsmRadarsCount() { return osmRadars.size(); }
    public int getCommunityRadarsCount() { return communityRadars.size(); }
    public int getCustomRadarsCount() { return customRadars.size(); }
    public int getUserRadarsCount() { return userRadars.size(); }
    public int getCurrentRoadLimitKmh() { return currentRoadLimitKmh; }
    public String getCurrentRoadName() { return currentRoadName; }
    public String getLastSyncStatusMessage() { return lastSyncStatusMsg; }
    public String getLoadedCustomFilesSummary() { return loadedCustomFilesSummary; }

    public void dismissCurrentAlert(String radarId) {
        this.dismissedRadarId = radarId == null ? "" : radarId;
        this.dismissedUntilMs = System.currentTimeMillis() + 30000L;
        this.demoOverride = null;
        this.demoExpiresMs = 0L;
    }

    public void setDemoAlert(AlertState state, long durationMs) {
        this.demoOverride = state;
        this.demoExpiresMs = System.currentTimeMillis() + durationMs;
        if (state != null && state.level > LEVEL_NONE) {
            triggerAudioAndVoiceForState(state, true);
        }
    }

    public AlertState getActiveDemoAlert() {
        if (demoOverride != null && System.currentTimeMillis() < demoExpiresMs) {
            return demoOverride;
        }
        demoOverride = null;
        return null;
    }

    // ---- REAL-TIME EVALUATION ----
    public AlertState evaluateLocation(double lat, double lon, float bearingDeg, boolean hasBearing, int speedKmh) {
        AlertState demo = getActiveDemoAlert();
        if (demo != null) return demo;

        if (!isRadarAlertsEnabled() && !isRoadLimitAlertsEnabled()) {
            return AlertState.none(speedKmh, 0, "");
        }

        // Trigger background OSM + Community radar refresh smartly:
        // - Immediately on first GPS fix
        // - Every 10 km driven (since we now load a 25 km radius!)
        // - Fast 30-second retry whenever osmRadars is still empty (e.g. car booted before 4G/Wi-Fi connected!)
        if (Math.abs(lat) > 0.01 && Math.abs(lon) > 0.01) {
            long now = System.currentTimeMillis();
            boolean movedFar = !Double.isNaN(lastOsmFetchLat)
                    && haversineMeters(lat, lon, lastOsmFetchLat, lastOsmFetchLon) > 10000.0;
            boolean emptyRetry = osmRadars.isEmpty() && (now - lastOsmAttemptMs > 30000L);
            boolean neverFetched = Double.isNaN(lastOsmFetchLat) && (now - lastOsmAttemptMs > 30000L);
            boolean staleCache = (now - lastOsmFetchMs > 60L * 60L * 1000L) && (now - lastOsmAttemptMs > 60000L);

            if ((neverFetched || movedFar || emptyRetry || staleCache) && !isFetchingOsm) {
                fetchNearbyRadarsAsync(lat, lon, false, null);
            }

            // Refresh REGISCAR community radars every 15 minutes
            if (now - lastCommunityFetchMs > 15L * 60L * 1000L) {
                fetchCommunityRadarsAsync();
            }

            // Refresh current road maxspeed every ~150m and at most every 15s when moving
            boolean needRoad = isRoadLimitAlertsEnabled() && (Double.isNaN(lastRoadQueryLat)
                    || (haversineMeters(lat, lon, lastRoadQueryLat, lastRoadQueryLon) > 150.0
                    && now - lastRoadQueryMs > 15000L));
            if (needRoad) {
                fetchRoadSpeedLimitAsync(lat, lon);
            }
        }

        int maxDist = getAlertDistanceMeters();
        int tol = getSpeedToleranceKmh();
        boolean bumpsEnabled = isPhysicalBumpsEnabled();
        // Treat bearing == 0.0 on slow/cheap GPS units carefully
        boolean reliableBearing = hasBearing && speedKmh >= 15 && Math.abs(bearingDeg) > 0.01f;

        // 1. Find closest speed camera / lombada eletrônica ahead within alert radius
        if (isRadarAlertsEnabled()) {
            RadarPoint best = null;
            double bestDist = Double.MAX_VALUE;
            List<RadarPoint> all = getAllRadarsSnapshot();
            for (RadarPoint rp : all) {
                if (rp.isPhysicalBump && !bumpsEnabled) continue;
                int pointMaxDist = rp.isPhysicalBump ? Math.min(250, maxDist) : maxDist;
                double dist = haversineMeters(lat, lon, rp.lat, rp.lon);
                if (dist > pointMaxDist) continue;

                // If driving (>=15 km/h) with valid GPS bearing, ignore cameras clearly behind us (>115° off heading) unless <100m
                if (reliableBearing && dist > 100.0) {
                    double toCam = bearingDegrees(lat, lon, rp.lat, rp.lon);
                    double diff = angleDiffDeg(bearingDeg, toCam);
                    if (diff > 115.0) continue;
                }

                // Check optional directional radar cone (only from explicit MapaRadar/iGO direction metadata)
                if (rp.directionDeg >= 0 && reliableBearing && dist > 80.0) {
                    double dDiff = angleDiffDeg(bearingDeg, rp.directionDeg);
                    double oppDiff = angleDiffDeg(bearingDeg, (rp.directionDeg + 180) % 360);
                    if (rp.bidirectional) {
                        if (Math.min(dDiff, oppDiff) > 85.0) continue;
                    } else {
                        if (dDiff > 85.0) continue;
                    }
                }

                if (dist < bestDist) {
                    bestDist = dist;
                    best = rp;
                }
            }

            if (best != null) {
                if (best.id.equals(dismissedRadarId) && System.currentTimeMillis() < dismissedUntilMs) {
                    return AlertState.none(speedKmh, currentRoadLimitKmh, currentRoadName);
                }
                int distM = Math.max(10, (int) Math.round(bestDist / 10.0) * 10);
                int lim = best.limitKmh;
                int level;
                String title;
                String sub;

                boolean isBumpType = best.isPhysicalBump
                        || best.typeLabel.toLowerCase(Locale.US).contains("lombada")
                        || best.typeLabel.toLowerCase(Locale.US).contains("quebra");
                int cat = isBumpType ? CAT_BUMP : CAT_RADAR;

                if (best.isPhysicalBump) {
                    if (speedKmh > lim + tol) {
                        level = LEVEL_CRITICAL_OVER;
                        title = "QUEBRA-MOLAS À FRENTE! REDUZA";
                        sub = best.typeLabel + " a " + distM + " m  •  GPS: " + speedKmh + " km/h";
                    } else {
                        level = LEVEL_WARN_NEAR;
                        title = "QUEBRA-MOLAS / LOMBADA À FRENTE";
                        sub = "Atenção a " + distM + " m  •  GPS: " + speedKmh + " km/h";
                    }
                } else if (speedKmh > lim + tol) {
                    level = LEVEL_CRITICAL_OVER;
                    int over = speedKmh - lim;
                    title = "ACIMA DO LIMITE (+" + over + " km/h)! REDUZA AGORA";
                    sub = best.typeLabel + " a " + distM + " m  •  GPS: " + speedKmh + " km/h";
                } else if (speedKmh >= Math.max(20, lim - 10)) {
                    level = LEVEL_WARN_NEAR;
                    title = "ATENÇÃO • " + best.typeLabel.toUpperCase(Locale.US);
                    sub = "Limite " + lim + " km/h a " + distM + " m  •  GPS: " + speedKmh + " km/h";
                } else {
                    level = LEVEL_INFO;
                    title = best.typeLabel.toUpperCase(Locale.US) + " À FRENTE";
                    sub = "Limite " + lim + " km/h  •  a " + distM + " m  •  GPS: " + speedKmh + " km/h";
                }

                AlertState st = new AlertState(level, true, lim, speedKmh, distM, title, sub,
                        currentRoadName, currentRoadLimitKmh, best.id, cat, best.isPhysicalBump);
                triggerAudioAndVoiceForState(st, false);
                return st;
            }
        }

        // 2. No speed camera nearby -> check road speed limit alert!
        if (isRoadLimitAlertsEnabled() && currentRoadLimitKmh > 0 && speedKmh >= 20) {
            int lim = currentRoadLimitKmh;
            String roadTag = TextUtils.isEmpty(currentRoadName) ? "Via atual" : currentRoadName;
            if (speedKmh > lim + tol) {
                int over = speedKmh - lim;
                AlertState st = new AlertState(
                        LEVEL_CRITICAL_OVER, false, lim, speedKmh, -1,
                        "ACIMA DO LIMITE DA VIA (+" + over + " km/h)!",
                        roadTag + "  •  Limite " + lim + " km/h  •  GPS: " + speedKmh + " km/h",
                        currentRoadName, lim, "road:" + lim, CAT_SPEED_LIMIT, false);
                triggerAudioAndVoiceForState(st, false);
                return st;
            } else if (speedKmh >= lim - 5) {
                AlertState st = new AlertState(
                        LEVEL_WARN_NEAR, false, lim, speedKmh, -1,
                        "PRÓXIMO DO LIMITE DA VIA",
                        roadTag + "  •  Limite " + lim + " km/h  •  GPS: " + speedKmh + " km/h",
                        currentRoadName, lim, "road_near:" + lim, CAT_SPEED_LIMIT, false);
                triggerAudioAndVoiceForState(st, false);
                return st;
            }
        }

        return AlertState.none(speedKmh, currentRoadLimitKmh, currentRoadName);
    }

    private void triggerAudioAndVoiceForState(AlertState st, boolean forceNow) {
        long now = System.currentTimeMillis();

        // 1. Category-specific PCM audible beeps with independent ON/OFF & Volume (0-100%)!
        boolean beepEnabled = false;
        int beepVolume = 85;
        long beepCooldown = 6000L;

        if (st.category == CAT_BUMP) {
            beepEnabled = isBumpBeepEnabled();
            beepVolume = getBumpBeepVolume();
            beepCooldown = (st.level == LEVEL_CRITICAL_OVER) ? 2000L : 4500L;
        } else if (st.category == CAT_SPEED_LIMIT) {
            // Road speed limit beep triggers when EXCEEDING the road limit (LEVEL_CRITICAL_OVER)
            beepEnabled = isSpeedLimitBeepEnabled() && (st.level == LEVEL_CRITICAL_OVER || forceNow);
            beepVolume = getSpeedLimitBeepVolume();
            beepCooldown = 2600L;
        } else {
            // CAT_RADAR (speed camera, traffic-light radar, mobile radar)
            beepEnabled = isRadarBeepEnabled();
            beepVolume = getRadarBeepVolume();
            beepCooldown = (st.level == LEVEL_CRITICAL_OVER) ? 1600L
                    : (st.level == LEVEL_WARN_NEAR ? 3800L : 9500L);
        }

        if (beepEnabled && beepVolume > 0) {
            String beepKey = st.radarId + ":" + st.level;
            boolean newEventOrEscalated = !beepKey.equals(lastBeepKey);
            if (forceNow || newEventOrEscalated || (now - lastBeepMs >= beepCooldown)) {
                lastBeepMs = now;
                lastBeepKey = beepKey;
                playCategoryBeep(st.category, st.level, beepVolume);
            }
        }

        // 2. Portuguese Voice TTS alert via VoiceAssistant
        if (isVoiceAlertsEnabled()) {
            String key = st.radarId + ":" + st.level;
            long voiceCooldown = (st.level == LEVEL_CRITICAL_OVER) ? 7500L
                    : (st.level == LEVEL_WARN_NEAR ? 14000L : 28000L);
            boolean levelEscalated = !key.equals(lastVoicedKey);
            if (forceNow || levelEscalated || (now - lastVoiceMs >= voiceCooldown)) {
                lastVoiceMs = now;
                lastVoicedKey = key;
                String spokenType = "radar";
                String upper = (st.title + " " + st.subtitle).toUpperCase(Locale.US);
                if (st.isPhysicalBump || upper.contains("QUEBRA-MOLAS") || upper.contains("LOMBADA F")) spokenType = "quebra-molas";
                else if (upper.contains("LOMBADA ELETR")) spokenType = "lombada eletrônica";
                else if (upper.contains("SEMÁFORO") || upper.contains("SEMAFORO")) spokenType = "semáforo com radar";
                else if (upper.contains("MÓVEL") || upper.contains("MOVEL")) spokenType = "radar móvel";
                else if (upper.contains("POLÍCIA") || upper.contains("POLICIA")) spokenType = "posto policial";

                String phrase;
                if (st.isPhysicalBump) {
                    phrase = st.level == LEVEL_CRITICAL_OVER
                            ? "Atenção! Quebra-molas a " + st.distanceMeters + " metros. Reduza a velocidade!"
                            : "Atenção, quebra-molas a " + st.distanceMeters + " metros.";
                } else if (st.level == LEVEL_CRITICAL_OVER) {
                    if (st.isRadar) {
                        phrase = "Atenção! Velocidade acima do limite de " + st.limitKmh + " quilômetros por hora! Reduza agora!";
                    } else {
                        phrase = "Atenção! Você está acima do limite da via de " + st.limitKmh + " quilômetros por hora!";
                    }
                } else if (st.level == LEVEL_WARN_NEAR) {
                    if (st.isRadar) {
                        phrase = "Atenção, " + spokenType + " de " + st.limitKmh + " à frente, próximo do limite.";
                    } else {
                        phrase = "Atenção, próximo do limite de " + st.limitKmh + " quilômetros por hora.";
                    }
                } else {
                    phrase = "Atenção, " + spokenType + " de " + st.limitKmh + " quilômetros por hora a " + st.distanceMeters + " metros.";
                }
                try {
                    VoiceAssistant.getInstance(ctx).speakNow(phrase, st.level == LEVEL_CRITICAL_OVER);
                } catch (Exception ignored) {}
            }
        }
    }

    /**
     * Pure PCM 16-bit AudioTrack beep synthesizer (non-intrusive mixing!).
     * Never requests AudioFocus so FM Radio, MP3, Spotify and YouTube NEVER pause or duck!
     * Provides exact per-category volume control (0-100%) and distinct sonic signatures.
     */
    private void playCategoryBeep(final int category, final int level, final int volumePct) {
        if (volumePct <= 0) return;
        audioBg.execute(new Runnable() {
            @Override public void run() {
                try {
                    float gain = Math.max(0.05f, Math.min(1.0f, volumePct / 100f));
                    int[][] pattern;
                    if (category == CAT_BUMP) {
                        // Distinct low-mid double bump alert ("tum-tum")
                        pattern = (level == LEVEL_CRITICAL_OVER)
                                ? new int[][]{{940, 115, 55}, {660, 145, 55}, {940, 115, 0}}
                                : new int[][]{{700, 125, 65}, {520, 165, 0}};
                    } else if (category == CAT_SPEED_LIMIT) {
                        // Distinct urgent over-speed triple chime
                        pattern = new int[][]{{1080, 115, 55}, {1580, 115, 55}, {1080, 150, 0}};
                    } else {
                        // CAT_RADAR: crisp high detector tones escalating with urgency
                        if (level == LEVEL_CRITICAL_OVER) {
                            pattern = new int[][]{{2350, 110, 50}, {2350, 110, 50}, {2350, 150, 0}};
                        } else if (level == LEVEL_WARN_NEAR) {
                            pattern = new int[][]{{1850, 110, 60}, {2200, 140, 0}};
                        } else {
                            pattern = new int[][]{{1480, 110, 60}, {1860, 130, 0}};
                        }
                    }
                    playPcmPattern(pattern, gain);
                } catch (Throwable ignored) {}
            }
        });
    }

    private void playPcmPattern(int[][] steps, float gain) {
        final int sampleRate = 44100;
        int totalSamples = 0;
        for (int[] s : steps) {
            totalSamples += (int) ((s[1] + s[2]) * sampleRate / 1000L);
        }
        if (totalSamples <= 0) return;

        short[] pcm = new short[totalSamples];
        int offset = 0;
        for (int[] s : steps) {
            int freq = s[0];
            int toneSamples = (int) (s[1] * sampleRate / 1000L);
            int gapSamples = (int) (s[2] * sampleRate / 1000L);
            int fadeSamples = Math.min(toneSamples / 5, (int) (sampleRate * 0.012));
            for (int i = 0; i < toneSamples && (offset + i) < pcm.length; i++) {
                double env = 1.0;
                if (i < fadeSamples) env = (double) i / fadeSamples;
                else if (i > toneSamples - fadeSamples) env = (double) (toneSamples - i) / fadeSamples;
                // Fundamental + subtle 2nd harmonic so it cuts cleanly through car cabin/road noise
                double phase = 2.0 * Math.PI * freq * i / sampleRate;
                double wave = 0.80 * Math.sin(phase) + 0.20 * Math.sin(2.0 * phase);
                pcm[offset + i] = (short) Math.round(wave * env * gain * 29000.0);
            }
            offset += toneSamples + gapSamples;
        }

        AudioTrack track = null;
        try {
            int byteLen = pcm.length * 2;
            if (Build.VERSION.SDK_INT >= 21) {
                // CRITICAL: Pure USAGE_MEDIA + CONTENT_TYPE_MUSIC with ZERO AudioFocus!
                // On K4811/NWD Android 10 head units, USAGE_ASSISTANCE_SONIFICATION or TTS triggers
                // CarAudio/Navi-Mix policy that pauses Spotify/Netflix/YouTube/Radio.
                // Pure USAGE_MEDIA mixes directly inside AudioFlinger over any playing audio!
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build();
                AudioFormat fmt = new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build();
                track = new AudioTrack(attrs, fmt, byteLen, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
            } else {
                track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        byteLen, AudioTrack.MODE_STATIC);
            }
            if (track.getState() == AudioTrack.STATE_INITIALIZED) {
                track.write(pcm, 0, pcm.length);
                track.play();
                long waitMs = (long) (pcm.length * 1000L / sampleRate) + 70L;
                Thread.sleep(waitMs);
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                if (track != null) {
                    if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.stop();
                    track.release();
                }
            } catch (Throwable ignored) {}
        }
    }

    // ---- ONLINE SYNC (OPENSTREETMAP OVERPASS API + REGISCAR COMMUNITY FIREBASE) ----
    public void fetchNearbyRadarsAsync(final double lat, final double lon, final boolean force, final SyncCallback cb) {
        if (isFetchingOsm && !force) return;
        isFetchingOsm = true;
        lastOsmAttemptMs = System.currentTimeMillis();
        bg.execute(new Runnable() {
            @Override public void run() {
                try {
                    // Always refresh community radars too when syncing
                    fetchCommunityRadarsSync();

                    // 25 km radius: speed cameras + lombadas eletrônicas (speed_display) + enforcement RELATIONS (crucial in Brazil!) + traffic_signals!
                    StringBuilder q = new StringBuilder();
                    q.append("[out:json][timeout:20];(");
                    q.append("node[\"highway\"=\"speed_camera\"](around:25000,").append(lat).append(",").append(lon).append(");");
                    q.append("way[\"highway\"=\"speed_camera\"](around:25000,").append(lat).append(",").append(lon).append(");");
                    q.append("node[\"highway\"=\"speed_display\"](around:25000,").append(lat).append(",").append(lon).append(");");
                    q.append("node[\"camera:type\"=\"speed\"](around:25000,").append(lat).append(",").append(lon).append(");");
                    q.append("node[\"enforcement\"~\"maxspeed|traffic_signals|average_speed\"](around:25000,").append(lat).append(",").append(lon).append(");");
                    q.append("relation[\"type\"=\"enforcement\"][\"enforcement\"~\"maxspeed|traffic_signals|average_speed\"](around:25000,").append(lat).append(",").append(lon).append(");");
                    if (isPhysicalBumpsEnabled()) {
                        q.append("node[\"traffic_calming\"~\"bump|hump|table|rumble_strip|cushion\"](around:10000,").append(lat).append(",").append(lon).append(");");
                    }
                    q.append(");out center;");

                    OverpassResult res = postOverpass(q.toString());
                    String timeStr = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
                    if (res != null && !TextUtils.isEmpty(res.body)) {
                        List<RadarPoint> parsed = parseOverpassRadars(res.body);
                        osmRadars.clear();
                        osmRadars.addAll(parsed);
                        lastOsmFetchLat = lat;
                        lastOsmFetchLon = lon;
                        lastOsmFetchMs = System.currentTimeMillis();
                        saveOsmCache(lat, lon, parsed);

                        String msg = "Sincronizado às " + timeStr + " (" + res.mirrorHost + "): "
                                + parsed.size() + " radares/lombadas OSM (25 km) + "
                                + communityRadars.size() + " Comunidade + "
                                + customRadars.size() + " MapaRadar + "
                                + userRadars.size() + " seus.";
                        lastSyncStatusMsg = msg;
                        if (cb != null) cb.onSyncFinished(true, getTotalKnownRadarsCount(), msg);
                    } else {
                        String msg = "Sem resposta do OpenStreetMap às " + timeStr
                                + " (sem internet ou servidor ocupado). Usando "
                                + getTotalKnownRadarsCount() + " pontos em cache/offline.";
                        lastSyncStatusMsg = msg;
                        if (cb != null) cb.onSyncFinished(false, getTotalKnownRadarsCount(), msg);
                    }
                } catch (Exception e) {
                    String msg = "Falha na busca online (" + e.getClass().getSimpleName() + "). Base offline ativa (" + getTotalKnownRadarsCount() + ").";
                    lastSyncStatusMsg = msg;
                    if (cb != null) cb.onSyncFinished(false, getTotalKnownRadarsCount(), msg);
                } finally {
                    isFetchingOsm = false;
                }
            }
        });
    }

    /**
     * Fetches Waze-style collaborative REGISCAR community radars from Firebase RTDB (cached offline).
     */
    public void fetchCommunityRadarsAsync() {
        bg.execute(new Runnable() {
            @Override public void run() {
                fetchCommunityRadarsSync();
            }
        });
    }

    private void fetchCommunityRadarsSync() {
        lastCommunityFetchMs = System.currentTimeMillis();
        HttpURLConnection conn = null;
        try {
            String base = RegisCarCloudManager.DEFAULT_FIREBASE_DB_URL;
            try {
                String cfg = RegisCarCloudManager.getInstance(ctx).getAccount().firebaseDbUrl;
                if (!TextUtils.isEmpty(cfg) && cfg.startsWith("https://")) base = cfg;
            } catch (Throwable ignored) {}
            URL url = new URL(base + "/community_radars.json");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(9000);
            if (conn.getResponseCode() == 200) {
                String raw = readStream(conn.getInputStream());
                if (!TextUtils.isEmpty(raw) && !"null".equals(raw.trim())) {
                    List<RadarPoint> parsed = parseCommunityJson(raw);
                    if (!parsed.isEmpty()) {
                        communityRadars.clear();
                        communityRadars.addAll(parsed);
                        writeFileStr(getRegisFile("radar_community_cache.json"), raw);
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private List<RadarPoint> parseCommunityJson(String raw) {
        List<RadarPoint> out = new ArrayList<RadarPoint>();
        try {
            JSONObject obj = new JSONObject(raw);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                JSONObject item = obj.optJSONObject(k);
                if (item == null) continue;
                double lat = item.optDouble("lat", Double.NaN);
                double lon = item.optDouble("lon", Double.NaN);
                if (Double.isNaN(lat) || Double.isNaN(lon)) continue;
                int lim = item.optInt("limit", 60);
                String type = item.optString("type", "Radar Comunidade");
                boolean isBump = type.toLowerCase(Locale.US).contains("física") || type.toLowerCase(Locale.US).contains("quebra");
                out.add(new RadarPoint("com:" + k, lat, lon, lim, type, -1, false, isBump));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private void publishCommunityRadarAsync(final RadarPoint rp) {
        bg.execute(new Runnable() {
            @Override public void run() {
                HttpURLConnection conn = null;
                try {
                    RegisCarCloudManager cm = RegisCarCloudManager.getInstance(ctx);
                    RegisCarCloudManager.CloudAccount acc = cm.getAccount();
                    String base = (!TextUtils.isEmpty(acc.firebaseDbUrl) && acc.firebaseDbUrl.startsWith("https://"))
                            ? acc.firebaseDbUrl : RegisCarCloudManager.DEFAULT_FIREBASE_DB_URL;
                    String token = cm.getFreshIdTokenSync();
                    String key = "r_" + System.currentTimeMillis() + "_" + Math.abs((rp.lat + "," + rp.lon).hashCode() % 9999);
                    String endpoint = base + "/community_radars/" + key + ".json";
                    if (!TextUtils.isEmpty(token)) {
                        endpoint += "?auth=" + URLEncoder.encode(token, "UTF-8");
                    }

                    JSONObject payload = new JSONObject();
                    payload.put("lat", rp.lat);
                    payload.put("lon", rp.lon);
                    payload.put("limit", rp.limitKmh);
                    payload.put("type", rp.typeLabel);
                    payload.put("by", !TextUtils.isEmpty(acc.userName) ? acc.userName : "Motorista REGISCAR");
                    payload.put("ts", System.currentTimeMillis());

                    URL url = new URL(endpoint);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("PUT");
                    conn.setDoOutput(true);
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                    OutputStream os = conn.getOutputStream();
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                    os.flush();
                    os.close();
                    int code = conn.getResponseCode();
                    if (code >= 200 && code < 300) {
                        communityRadars.add(new RadarPoint("com:" + key, rp.lat, rp.lon, rp.limitKmh, rp.typeLabel, -1, false, rp.isPhysicalBump));
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        });
    }

    private void fetchRoadSpeedLimitAsync(final double lat, final double lon) {
        lastRoadQueryLat = lat;
        lastRoadQueryLon = lon;
        lastRoadQueryMs = System.currentTimeMillis();
        bg.execute(new Runnable() {
            @Override public void run() {
                try {
                    String query = "[out:json][timeout:8];way[\"highway\"][\"maxspeed\"](around:60,"
                            + lat + "," + lon + ");out tags 5;";
                    OverpassResult res = postOverpass(query);
                    if (res == null || TextUtils.isEmpty(res.body)) return;
                    JSONObject root = new JSONObject(res.body);
                    JSONArray elems = root.optJSONArray("elements");
                    if (elems == null || elems.length() == 0) {
                        currentRoadLimitKmh = 0;
                        return;
                    }
                    for (int i = 0; i < elems.length(); i++) {
                        JSONObject el = elems.optJSONObject(i);
                        if (el == null) continue;
                        JSONObject tags = el.optJSONObject("tags");
                        if (tags == null) continue;
                        int spd = parseSpeedKmh(tags.optString("maxspeed", ""));
                        if (spd >= 20 && spd <= 140) {
                            currentRoadLimitKmh = spd;
                            currentRoadName = tags.optString("name", tags.optString("ref", ""));
                            return;
                        }
                    }
                } catch (Exception ignored) {}
            }
        });
    }

    private static class OverpassResult {
        final String body;
        final String mirrorHost;
        OverpassResult(String body, String mirrorHost) {
            this.body = body;
            this.mirrorHost = mirrorHost;
        }
    }

    private OverpassResult postOverpass(String ql) {
        String[] endpoints = new String[]{
                "https://overpass-api.de/api/interpreter",
                "https://overpass.private.coffee/api/interpreter",
                "https://lz4.overpass-api.de/api/interpreter",
                "https://maps.mail.ru/osm/tools/overpass/api/interpreter"
        };
        for (String ep : endpoints) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(ep);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(16000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                conn.setRequestProperty("User-Agent", "RegisCarLauncher/4.4.0 (Automotive GPS Radar Alert)");
                byte[] body = ("data=" + URLEncoder.encode(ql, "UTF-8")).getBytes(StandardCharsets.UTF_8);
                OutputStream os = conn.getOutputStream();
                os.write(body);
                os.flush();
                os.close();
                if (conn.getResponseCode() == 200) {
                    String txt = readStream(conn.getInputStream());
                    if (!TextUtils.isEmpty(txt) && txt.contains("\"elements\"")) {
                        return new OverpassResult(txt, url.getHost());
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return null;
    }

    private List<RadarPoint> parseOverpassRadars(String json) {
        List<RadarPoint> out = new ArrayList<RadarPoint>();
        try {
            JSONObject root = new JSONObject(json);
            JSONArray elems = root.optJSONArray("elements");
            if (elems == null) return out;
            for (int i = 0; i < elems.length(); i++) {
                JSONObject el = elems.optJSONObject(i);
                if (el == null) continue;
                double lat = el.optDouble("lat", Double.NaN);
                double lon = el.optDouble("lon", Double.NaN);
                // Relations & ways returned with `out center;` store coords inside "center"!
                if (Double.isNaN(lat) || Double.isNaN(lon)) {
                    JSONObject center = el.optJSONObject("center");
                    if (center != null) {
                        lat = center.optDouble("lat", Double.NaN);
                        lon = center.optDouble("lon", Double.NaN);
                    }
                }
                if (Double.isNaN(lat) || Double.isNaN(lon)) continue;

                long id = el.optLong("id", i);
                String elType = el.optString("type", "node");
                JSONObject tags = el.optJSONObject("tags");
                int spd = 0;
                String type = "Radar Fixo";
                boolean isBump = false;

                if (tags != null) {
                    String hw = tags.optString("highway", "");
                    String enf = tags.optString("enforcement", "");
                    String calming = tags.optString("traffic_calming", "");
                    String nameDesc = (tags.optString("name", "") + " " + tags.optString("description", "")).toLowerCase(Locale.US);

                    if (!TextUtils.isEmpty(calming)) {
                        isBump = true;
                        type = "Lombada Física";
                    } else if ("speed_display".equalsIgnoreCase(hw)
                            || nameDesc.contains("lombada") || nameDesc.contains("redutor") || nameDesc.contains("eletr")) {
                        type = "Lombada Eletrônica";
                    } else if ("traffic_signals".equalsIgnoreCase(enf)) {
                        type = "Semáforo c/ Radar";
                    } else if ("average_speed".equalsIgnoreCase(enf)) {
                        type = "Radar Vel. Média";
                    } else if (tags.has("ref") && !TextUtils.isEmpty(tags.optString("ref", ""))) {
                        type = "Radar " + tags.optString("ref", "");
                    }

                    // Try all standard OSM speed tags in priority order
                    String[] spdKeys = new String[]{"maxspeed", "maxspeed:forward", "maxspeed:backward", "maxspeed:advisory", "speed_limit"};
                    for (String sk : spdKeys) {
                        int parsed = parseSpeedKmh(tags.optString(sk, ""));
                        if (parsed >= 20 && parsed <= 140) {
                            spd = parsed;
                            break;
                        }
                    }
                    if (spd == 0 && !TextUtils.isEmpty(nameDesc)) {
                        int parsed = parseSpeedKmh(nameDesc);
                        if (parsed >= 20 && parsed <= 120) spd = parsed;
                    }
                }

                if (spd == 0) {
                    if (isBump) spd = 30;
                    else if ("Lombada Eletrônica".equals(type)) spd = 40;
                    else spd = 60;
                }

                // Deduplicate overlapping node + relation mapped at the same pole (within 30m)
                boolean dup = false;
                for (int j = 0; j < out.size(); j++) {
                    RadarPoint prev = out.get(j);
                    if (prev.isPhysicalBump == isBump && haversineMeters(lat, lon, prev.lat, prev.lon) < 30.0) {
                        // Prefer the entry with an explicit non-default speed or richer type
                        if (spd != 60 && prev.limitKmh == 60) {
                            out.set(j, new RadarPoint("osm:" + elType + ":" + id, lat, lon, spd, type, -1, false, isBump));
                        }
                        dup = true;
                        break;
                    }
                }
                if (!dup) {
                    // Do NOT restrict OSM directionDeg: OSM Brazil often stores camera-facing azimuth (180° opposite to car!)
                    out.add(new RadarPoint("osm:" + elType + ":" + id, lat, lon, spd, type, -1, false, isBump));
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    // ---- USER RADARS + OFFLINE MAPARADAR / IGO AUTO-IMPORT ----
    public boolean addUserRadar(double lat, double lon, int limitKmh, String typeLabel) {
        return addUserRadar(lat, lon, limitKmh, typeLabel, isCommunityShareEnabled());
    }

    public boolean addUserRadar(double lat, double lon, int limitKmh, String typeLabel, boolean shareWithCommunity) {
        if (Math.abs(lat) < 0.001 && Math.abs(lon) < 0.001) return false;
        boolean isBump = typeLabel != null && (typeLabel.toLowerCase(Locale.US).contains("física") || typeLabel.toLowerCase(Locale.US).contains("quebra"));
        RadarPoint rp = new RadarPoint("usr:" + System.currentTimeMillis(), lat, lon, limitKmh, typeLabel, -1, false, isBump);
        userRadars.add(rp);
        saveUserRadarsFile();
        if (shareWithCommunity) {
            publishCommunityRadarAsync(rp);
        }
        return true;
    }

    /**
     * Imports a user-selected MapaRadar / iGO speedcam.txt file into /sdcard/RegisCar/radares_custom.txt
     * and immediately reloads all offline radar files!
     */
    public int importMapaRadarFile(File srcFile) {
        if (srcFile == null || !srcFile.exists() || !srcFile.isFile()) return 0;
        try {
            File dst = getRegisFile("radares_custom.txt");
            if (!srcFile.getAbsolutePath().equalsIgnoreCase(dst.getAbsolutePath())) {
                FileInputStream fis = new FileInputStream(srcFile);
                FileOutputStream fos = new FileOutputStream(dst);
                byte[] buf = new byte[16384];
                int n;
                while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
                fos.flush();
                fos.close();
                fis.close();
            }
            loadOfflineCustomFiles();
            return customRadars.size();
        } catch (Exception e) {
            return 0;
        }
    }

    public void reloadOfflineFiles() {
        loadOfflineCaches();
    }

    private void loadOfflineCaches() {
        // 1. Cached OSM radars
        try {
            File f = getRegisFile("radar_cache.json");
            if (f.exists() && f.length() > 10) {
                JSONObject root = new JSONObject(readFileStr(f));
                lastOsmFetchLat = root.optDouble("centerLat", Double.NaN);
                lastOsmFetchLon = root.optDouble("centerLon", Double.NaN);
                lastOsmFetchMs = root.optLong("fetchedAt", 0L);
                JSONArray arr = root.optJSONArray("radars");
                if (arr != null) {
                    osmRadars.clear();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        osmRadars.add(new RadarPoint(
                                o.optString("id", "c:" + i),
                                o.optDouble("lat"), o.optDouble("lon"),
                                o.optInt("limit", 60),
                                o.optString("type", "Radar Fixo"),
                                o.optInt("dir", -1),
                                o.optBoolean("bidir", false),
                                o.optBoolean("bump", false)));
                    }
                }
            }
        } catch (Exception ignored) {}

        // 2. Cached REGISCAR community radars
        try {
            File f = getRegisFile("radar_community_cache.json");
            if (f.exists() && f.length() > 4) {
                List<RadarPoint> parsed = parseCommunityJson(readFileStr(f));
                if (!parsed.isEmpty()) {
                    communityRadars.clear();
                    communityRadars.addAll(parsed);
                }
            }
        } catch (Exception ignored) {}

        // 3. User-marked radars
        try {
            File f = getRegisFile("radares_user.json");
            if (f.exists() && f.length() > 4) {
                JSONArray arr = new JSONArray(readFileStr(f));
                userRadars.clear();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String t = o.optString("type", "Radar Cadastrado");
                    boolean isBump = t.toLowerCase(Locale.US).contains("física") || t.toLowerCase(Locale.US).contains("quebra");
                    userRadars.add(new RadarPoint(
                            o.optString("id", "u:" + i),
                            o.optDouble("lat"), o.optDouble("lon"),
                            o.optInt("limit", 60),
                            t,
                            o.optInt("dir", -1),
                            false, isBump));
                }
            }
        } catch (Exception ignored) {}

        // 4. Auto-scan MapaRadar / iGO / CSV files in /sdcard/RegisCar/ AND /sdcard/Download/!
        loadOfflineCustomFiles();
    }

    private void loadOfflineCustomFiles() {
        List<File> candidates = new ArrayList<File>();
        File ext = Environment.getExternalStorageDirectory();
        File[] dirs = new File[]{
                new File(ext, "RegisCar"),
                new File(ext, "Download"),
                new File(ext, "Downloads")
        };
        for (File dir : dirs) {
            if (dir == null || !dir.exists() || !dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f == null || !f.isFile() || f.length() < 12) continue;
                String low = f.getName().toLowerCase(Locale.US);
                if ((low.endsWith(".txt") || low.endsWith(".csv"))
                        && (low.contains("radar") || low.contains("speedcam") || low.contains("maparadar") || low.contains("lombada"))) {
                    candidates.add(f);
                }
            }
        }

        List<RadarPoint> parsed = new ArrayList<RadarPoint>();
        StringBuilder names = new StringBuilder();
        int idx = 0;
        for (File f : candidates) {
            int before = parsed.size();
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) {
                    // Strip UTF-8 BOM if present
                    if (line.length() > 0 && line.charAt(0) == '\uFEFF') line = line.substring(1);
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
                    String up = line.toUpperCase(Locale.US);
                    if (up.startsWith("X,Y") || up.startsWith("X;Y") || up.startsWith("LON") || up.startsWith("LAT")) continue;

                    String sep = (line.indexOf(';') >= 0 && line.indexOf(',') < 0) ? ";" : ",";
                    String[] p = line.split(sep);
                    if (p.length >= 4) {
                        try {
                            double v0 = Double.parseDouble(p[0].trim().replace("\"", ""));
                            double v1 = Double.parseDouble(p[1].trim().replace("\"", ""));
                            // Auto-detect Brazil X=lon (-75..-33), Y=lat (-35..+6) vs swapped lat,lon!
                            double lon, lat;
                            if (v0 < -32.0 && v0 > -76.0 && v1 >= -35.0 && v1 <= 6.0) {
                                lon = v0; lat = v1;
                            } else if (v1 < -32.0 && v1 > -76.0 && v0 >= -35.0 && v0 <= 6.0) {
                                lat = v0; lon = v1;
                            } else {
                                lon = v0; lat = v1;
                            }
                            int typeCode = Integer.parseInt(p[2].trim().replaceAll("[^0-9]", ""));
                            int spd = parseSpeedKmh(p[3].trim());
                            int dirType = (p.length >= 5) ? parseIntSafe(p[4].trim(), 0) : 0;
                            int dirVal = (p.length >= 6 && dirType > 0) ? parseIntSafe(p[5].trim(), -1) : -1;
                            boolean bidir = (dirType == 2);

                            String tName;
                            boolean isBump = false;
                            switch (typeCode) {
                                case 2: tName = "Semáforo c/ Câmera"; break;
                                case 3: tName = "Semáforo c/ Radar"; break;
                                case 4: tName = "Polícia Rodoviária"; break;
                                case 5: tName = "Radar Móvel"; break;
                                case 6: tName = "Lombada Eletrônica"; break;
                                case 7: tName = "Lombada Física"; isBump = true; break;
                                case 8: tName = "Pedágio"; break;
                                default: tName = "Radar Fixo"; break;
                            }
                            int finalSpd = spd > 0 ? spd : (isBump ? 30 : (typeCode == 6 ? 40 : 60));
                            parsed.add(new RadarPoint("mr:" + (idx++), lat, lon, finalSpd, tName, dirVal, bidir, isBump));
                        } catch (Exception ignoredLine) {}
                    }
                }
                br.close();
            } catch (Exception ignored) {}
            int added = parsed.size() - before;
            if (added > 0) {
                if (names.length() > 0) names.append(", ");
                names.append(f.getName()).append(" (").append(added).append(")");
            }
        }
        customRadars.clear();
        customRadars.addAll(parsed);
        loadedCustomFilesSummary = names.length() > 0 ? names.toString() : "Nenhum arquivo .txt em /RegisCar ou /Download";
    }

    private void saveOsmCache(double lat, double lon, List<RadarPoint> list) {
        try {
            JSONObject root = new JSONObject();
            root.put("centerLat", lat);
            root.put("centerLon", lon);
            root.put("fetchedAt", System.currentTimeMillis());
            JSONArray arr = new JSONArray();
            for (RadarPoint rp : list) {
                JSONObject o = new JSONObject();
                o.put("id", rp.id);
                o.put("lat", rp.lat);
                o.put("lon", rp.lon);
                o.put("limit", rp.limitKmh);
                o.put("type", rp.typeLabel);
                o.put("dir", rp.directionDeg);
                o.put("bidir", rp.bidirectional);
                o.put("bump", rp.isPhysicalBump);
                arr.put(o);
            }
            root.put("radars", arr);
            writeFileStr(getRegisFile("radar_cache.json"), root.toString());
        } catch (Exception ignored) {}
    }

    private void saveUserRadarsFile() {
        try {
            JSONArray arr = new JSONArray();
            for (RadarPoint rp : userRadars) {
                JSONObject o = new JSONObject();
                o.put("id", rp.id);
                o.put("lat", rp.lat);
                o.put("lon", rp.lon);
                o.put("limit", rp.limitKmh);
                o.put("type", rp.typeLabel);
                o.put("dir", rp.directionDeg);
                arr.put(o);
            }
            writeFileStr(getRegisFile("radares_user.json"), arr.toString(2));
        } catch (Exception ignored) {}
    }

    private List<RadarPoint> getAllRadarsSnapshot() {
        List<RadarPoint> all = new ArrayList<RadarPoint>(
                userRadars.size() + communityRadars.size() + customRadars.size() + osmRadars.size());
        all.addAll(userRadars);
        all.addAll(communityRadars);
        all.addAll(customRadars);
        all.addAll(osmRadars);
        return all;
    }

    private static int parseIntSafe(String raw, int fallback) {
        if (TextUtils.isEmpty(raw)) return fallback;
        String d = raw.replaceAll("[^0-9-]", "");
        if (d.isEmpty()) return fallback;
        try { return Integer.parseInt(d); } catch (Exception e) { return fallback; }
    }

    private static int parseSpeedKmh(String raw) {
        if (TextUtils.isEmpty(raw)) return 0;
        String s = raw.trim().toLowerCase(Locale.US);
        boolean mph = s.contains("mph");
        // Extract first 2-3 digit number (handles "60 km/h", "BR:urban", "Lombada 40 km/h")
        int len = s.length();
        int val = 0;
        int i = 0;
        while (i < len) {
            if (Character.isDigit(s.charAt(i))) {
                int start = i;
                while (i < len && Character.isDigit(s.charAt(i))) i++;
                try {
                    int cand = Integer.parseInt(s.substring(start, i));
                    if (cand >= 20 && cand <= 140) {
                        val = cand;
                        break;
                    }
                } catch (Exception ignored) {}
            } else {
                i++;
            }
        }
        if (val == 0) return 0;
        if (mph) val = (int) Math.round(val * 1.60934);
        return val;
    }

    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2.0 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    }

    private static double bearingDegrees(double lat1, double lon1, double lat2, double lon2) {
        double y = Math.sin(Math.toRadians(lon2 - lon1)) * Math.cos(Math.toRadians(lat2));
        double x = Math.cos(Math.toRadians(lat1)) * Math.sin(Math.toRadians(lat2))
                - Math.sin(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.cos(Math.toRadians(lon2 - lon1));
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }

    private static double angleDiffDeg(double a, double b) {
        double d = Math.abs((a - b) % 360.0);
        return d > 180.0 ? 360.0 - d : d;
    }

    private static File getRegisFile(String name) {
        File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, name);
    }

    private static String readStream(InputStream is) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }

    private static String readFileStr(File f) throws Exception {
        FileInputStream fis = new FileInputStream(f);
        byte[] buf = new byte[(int) Math.min(f.length(), 4 * 1024 * 1024)];
        int n = fis.read(buf);
        fis.close();
        return n > 0 ? new String(buf, 0, n, StandardCharsets.UTF_8) : "";
    }

    private static void writeFileStr(File f, String content) throws Exception {
        FileOutputStream fos = new FileOutputStream(f);
        fos.write(content.getBytes(StandardCharsets.UTF_8));
        fos.flush();
        fos.close();
    }
}
