package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.ToneGenerator;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Real-time Speed Camera (Radar) & Road Speed Limit Engine for REGISCAR Launcher.
 *
 * Data sources (100% open & offline-capable):
 * 1. OpenStreetMap Overpass API (speed cameras + live road maxspeed around GPS, cached offline)
 * 2. Brazilian community radar files in /sdcard/RegisCar/radares_custom.txt (MapaRadar / iGO format)
 * 3. User-marked radars saved directly from the head unit in /sdcard/RegisCar/radares_user.json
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

    public static class RadarPoint {
        public final String id;
        public final double lat;
        public final double lon;
        public final int limitKmh;
        public final String typeLabel; // "Radar Fixo", "Lombada Eletrônica", "Semáforo", "Radar Usuário"
        public final int directionDeg; // -1 = all directions

        public RadarPoint(String id, double lat, double lon, int limitKmh, String typeLabel, int directionDeg) {
            this.id = id;
            this.lat = lat;
            this.lon = lon;
            this.limitKmh = limitKmh > 0 ? limitKmh : 60;
            this.typeLabel = TextUtils.isEmpty(typeLabel) ? "Radar Fixo" : typeLabel;
            this.directionDeg = directionDeg;
        }
    }

    public static class AlertState {
        public final int level;              // 0..3
        public final boolean isRadar;        // true = speed camera ahead, false = road speed limit alert
        public final int limitKmh;
        public final int currentSpeedKmh;
        public final int distanceMeters;     // -1 when road limit only
        public final String title;
        public final String subtitle;
        public final String roadName;
        public final int roadSpeedLimitKmh;  // always populated if known (>0)
        public final String radarId;

        public AlertState(int level, boolean isRadar, int limitKmh, int currentSpeedKmh,
                          int distanceMeters, String title, String subtitle,
                          String roadName, int roadSpeedLimitKmh, String radarId) {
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
        }

        public static AlertState none(int speedKmh, int roadLimitKmh, String roadName) {
            return new AlertState(LEVEL_NONE, false, roadLimitKmh, speedKmh, -1, "", "", roadName, roadLimitKmh, "");
        }
    }

    public interface SyncCallback {
        void onSyncFinished(boolean ok, int totalRadars, String message);
    }

    private static RadarManager instance;

    private final Context ctx;
    private final SharedPreferences prefs;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    private final List<RadarPoint> osmRadars = new CopyOnWriteArrayList<RadarPoint>();
    private final List<RadarPoint> customRadars = new CopyOnWriteArrayList<RadarPoint>();
    private final List<RadarPoint> userRadars = new CopyOnWriteArrayList<RadarPoint>();

    private volatile double lastOsmFetchLat = Double.NaN;
    private volatile double lastOsmFetchLon = Double.NaN;
    private volatile long lastOsmFetchMs = 0L;
    private volatile boolean isFetchingOsm = false;

    private volatile double lastRoadQueryLat = Double.NaN;
    private volatile double lastRoadQueryLon = Double.NaN;
    private volatile long lastRoadQueryMs = 0L;
    private volatile int currentRoadLimitKmh = 0;
    private volatile String currentRoadName = "";

    private long lastBeepMs = 0L;
    private long lastVoiceMs = 0L;
    private String lastVoicedKey = "";
    private String dismissedRadarId = "";
    private long dismissedUntilMs = 0L;

    // Demo test override (when user tests alerts from Config without driving!)
    private volatile AlertState demoOverride = null;
    private volatile long demoExpiresMs = 0L;

    private ToneGenerator toneGen;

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

    public boolean isSoundAlertsEnabled() {
        return prefs.getBoolean("sound_enabled", true);
    }

    public void setSoundAlertsEnabled(boolean enabled) {
        prefs.edit().putBoolean("sound_enabled", enabled).apply();
    }

    public boolean isVoiceAlertsEnabled() {
        return prefs.getBoolean("voice_enabled", true);
    }

    public void setVoiceAlertsEnabled(boolean enabled) {
        prefs.edit().putBoolean("voice_enabled", enabled).apply();
    }

    public int getAlertDistanceMeters() {
        return prefs.getInt("alert_dist_m", 600);
    }

    public void setAlertDistanceMeters(int meters) {
        prefs.edit().putInt("alert_dist_m", Math.max(250, Math.min(1500, meters))).apply();
    }

    public int getSpeedToleranceKmh() {
        return prefs.getInt("speed_tol_kmh", 3);
    }

    public void setSpeedToleranceKmh(int kmh) {
        prefs.edit().putInt("speed_tol_kmh", Math.max(0, Math.min(15, kmh))).apply();
    }

    public int getTotalKnownRadarsCount() {
        return osmRadars.size() + customRadars.size() + userRadars.size();
    }

    public int getOsmRadarsCount() { return osmRadars.size(); }
    public int getCustomRadarsCount() { return customRadars.size(); }
    public int getUserRadarsCount() { return userRadars.size(); }
    public int getCurrentRoadLimitKmh() { return currentRoadLimitKmh; }
    public String getCurrentRoadName() { return currentRoadName; }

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

        // Trigger background OSM radar refresh every ~6 km or 20 min
        if (Math.abs(lat) > 0.01 && Math.abs(lon) > 0.01) {
            long now = System.currentTimeMillis();
            boolean needOsm = Double.isNaN(lastOsmFetchLat)
                    || haversineMeters(lat, lon, lastOsmFetchLat, lastOsmFetchLon) > 6000.0
                    || (now - lastOsmFetchMs > 20 * 60 * 1000L && osmRadars.isEmpty());
            if (needOsm && !isFetchingOsm) {
                fetchNearbyRadarsAsync(lat, lon, false, null);
            }

            // Refresh current road maxspeed every ~120m and at most every 12s when moving
            boolean needRoad = isRoadLimitAlertsEnabled() && (Double.isNaN(lastRoadQueryLat)
                    || (haversineMeters(lat, lon, lastRoadQueryLat, lastRoadQueryLon) > 120.0
                    && now - lastRoadQueryMs > 12000L));
            if (needRoad) {
                fetchRoadSpeedLimitAsync(lat, lon);
            }
        }

        int maxDist = getAlertDistanceMeters();
        int tol = getSpeedToleranceKmh();

        // 1. Find closest speed camera ahead within alert radius
        if (isRadarAlertsEnabled()) {
            RadarPoint best = null;
            double bestDist = Double.MAX_VALUE;
            List<RadarPoint> all = getAllRadarsSnapshot();
            for (RadarPoint rp : all) {
                double dist = haversineMeters(lat, lon, rp.lat, rp.lon);
                if (dist > maxDist) continue;
                // If driving (>12 km/h) with valid GPS bearing, ignore cameras clearly behind us (>105° off heading) unless <90m
                if (speedKmh >= 12 && hasBearing && dist > 90.0) {
                    double toCam = bearingDegrees(lat, lon, rp.lat, rp.lon);
                    double diff = angleDiffDeg(bearingDeg, toCam);
                    if (diff > 105.0) continue;
                }
                // Check optional directional radar cone
                if (rp.directionDeg >= 0 && hasBearing && speedKmh >= 12) {
                    double dDiff = angleDiffDeg(bearingDeg, rp.directionDeg);
                    if (dDiff > 75.0) continue;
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

                if (speedKmh > lim + tol) {
                    level = LEVEL_CRITICAL_OVER;
                    int over = speedKmh - lim;
                    title = "ACIMA DO LIMITE (+" + over + " km/h)! REDUZA AGORA";
                    sub = best.typeLabel + " a " + distM + " m  •  GPS: " + speedKmh + " km/h";
                } else if (speedKmh >= Math.max(20, lim - 10)) {
                    level = LEVEL_WARN_NEAR;
                    title = "ATENÇÃO • PRÓXIMO DO LIMITE";
                    sub = best.typeLabel + " de " + lim + " km/h a " + distM + " m  •  GPS: " + speedKmh + " km/h";
                } else {
                    level = LEVEL_INFO;
                    title = best.typeLabel.toUpperCase(Locale.US) + " À FRENTE";
                    sub = "Limite " + lim + " km/h  •  a " + distM + " m  •  GPS: " + speedKmh + " km/h";
                }

                AlertState st = new AlertState(level, true, lim, speedKmh, distM, title, sub,
                        currentRoadName, currentRoadLimitKmh, best.id);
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
                        currentRoadName, lim, "road:" + lim);
                triggerAudioAndVoiceForState(st, false);
                return st;
            } else if (speedKmh >= lim - 5) {
                AlertState st = new AlertState(
                        LEVEL_WARN_NEAR, false, lim, speedKmh, -1,
                        "PRÓXIMO DO LIMITE DA VIA",
                        roadTag + "  •  Limite " + lim + " km/h  •  GPS: " + speedKmh + " km/h",
                        currentRoadName, lim, "road_near:" + lim);
                triggerAudioAndVoiceForState(st, false);
                return st;
            }
        }

        return AlertState.none(speedKmh, currentRoadLimitKmh, currentRoadName);
    }

    private void triggerAudioAndVoiceForState(AlertState st, boolean forceNow) {
        long now = System.currentTimeMillis();

        // 1. Progressive audible beeps (ToneGenerator)
        if (isSoundAlertsEnabled()) {
            long beepCooldown = (st.level == LEVEL_CRITICAL_OVER) ? 1800L
                    : (st.level == LEVEL_WARN_NEAR ? 4500L : 15000L);
            if (forceNow || (now - lastBeepMs >= beepCooldown)) {
                lastBeepMs = now;
                playAlertTone(st.level);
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
                String phrase;
                if (st.level == LEVEL_CRITICAL_OVER) {
                    if (st.isRadar) {
                        phrase = "Atenção! Velocidade acima do limite do radar de " + st.limitKmh + " quilômetros por hora! Reduza agora!";
                    } else {
                        phrase = "Atenção! Você está acima do limite da via de " + st.limitKmh + " quilômetros por hora!";
                    }
                } else if (st.level == LEVEL_WARN_NEAR) {
                    if (st.isRadar) {
                        phrase = "Atenção, radar de " + st.limitKmh + " à frente, próximo do limite.";
                    } else {
                        phrase = "Atenção, próximo do limite de " + st.limitKmh + " quilômetros por hora.";
                    }
                } else {
                    phrase = "Radar de " + st.limitKmh + " quilômetros por hora a " + st.distanceMeters + " metros.";
                }
                try {
                    VoiceAssistant.getInstance(ctx).speakNow(phrase, st.level == LEVEL_CRITICAL_OVER);
                } catch (Exception ignored) {}
            }
        }
    }

    private void playAlertTone(final int level) {
        bg.execute(new Runnable() {
            @Override public void run() {
                try {
                    if (toneGen == null) {
                        toneGen = new ToneGenerator(AudioManager.STREAM_MUSIC, 90);
                    }
                    if (level == LEVEL_CRITICAL_OVER) {
                        // Urgent triple high-pitched alarm!
                        toneGen.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 160);
                        Thread.sleep(210);
                        toneGen.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 160);
                        Thread.sleep(210);
                        toneGen.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 200);
                    } else if (level == LEVEL_WARN_NEAR) {
                        // Distinct double warning beep
                        toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 180);
                        Thread.sleep(230);
                        toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 180);
                    } else {
                        // Soft single informative chime
                        toneGen.startTone(ToneGenerator.TONE_PROP_ACK, 140);
                    }
                } catch (Exception ignored) {}
            }
        });
    }

    // ---- ONLINE SYNC (OPENSTREETMAP OVERPASS API) ----
    public void fetchNearbyRadarsAsync(final double lat, final double lon, final boolean force, final SyncCallback cb) {
        if (isFetchingOsm && !force) return;
        isFetchingOsm = true;
        bg.execute(new Runnable() {
            @Override public void run() {
                try {
                    // 15 km radius speed cameras & maxspeed enforcements
                    String query = "[out:json][timeout:14];("
                            + "node[\"highway\"=\"speed_camera\"](around:15000," + lat + "," + lon + ");"
                            + "node[\"enforcement\"=\"maxspeed\"](around:15000," + lat + "," + lon + ");"
                            + ");out body;";
                    String resp = postOverpass(query);
                    if (!TextUtils.isEmpty(resp)) {
                        List<RadarPoint> parsed = parseOverpassRadars(resp);
                        osmRadars.clear();
                        osmRadars.addAll(parsed);
                        lastOsmFetchLat = lat;
                        lastOsmFetchLon = lon;
                        lastOsmFetchMs = System.currentTimeMillis();
                        saveOsmCache(lat, lon, parsed);
                        if (cb != null) {
                            cb.onSyncFinished(true, getTotalKnownRadarsCount(),
                                    "Sincronizado! " + parsed.size() + " radar(es) no raio de 15 km (+ "
                                            + (customRadars.size() + userRadars.size()) + " offline).");
                        }
                    } else if (cb != null) {
                        cb.onSyncFinished(false, getTotalKnownRadarsCount(),
                                "Sem resposta do servidor de radares. Usando base offline (" + getTotalKnownRadarsCount() + ").");
                    }
                } catch (Exception e) {
                    if (cb != null) {
                        cb.onSyncFinished(false, getTotalKnownRadarsCount(), "Falha na busca online. Base offline ativa.");
                    }
                } finally {
                    isFetchingOsm = false;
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
                    String query = "[out:json][timeout:8];way[\"highway\"][\"maxspeed\"](around:50,"
                            + lat + "," + lon + ");out tags 5;";
                    String resp = postOverpass(query);
                    if (TextUtils.isEmpty(resp)) return;
                    JSONObject root = new JSONObject(resp);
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

    private String postOverpass(String ql) {
        String[] endpoints = new String[]{
                "https://overpass-api.de/api/interpreter",
                "https://overpass.kumi.systems/api/interpreter"
        };
        for (String ep : endpoints) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(ep);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(9000);
                conn.setReadTimeout(12000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                conn.setRequestProperty("User-Agent", "RegisCarLauncher/3.15 (Automotive GPS Alert)");
                byte[] body = ("data=" + URLEncoder.encode(ql, "UTF-8")).getBytes(StandardCharsets.UTF_8);
                OutputStream os = conn.getOutputStream();
                os.write(body);
                os.flush();
                os.close();
                if (conn.getResponseCode() == 200) {
                    InputStream is = conn.getInputStream();
                    BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    return sb.toString();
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
                if (Double.isNaN(lat) || Double.isNaN(lon)) continue;
                long id = el.optLong("id", i);
                JSONObject tags = el.optJSONObject("tags");
                int spd = 60;
                String type = "Radar Fixo";
                int dir = -1;
                if (tags != null) {
                    int parsedSpd = parseSpeedKmh(tags.optString("maxspeed", ""));
                    if (parsedSpd >= 20) spd = parsedSpd;
                    String enf = tags.optString("enforcement", "");
                    if ("traffic_signals".equalsIgnoreCase(enf)) type = "Semáforo c/ Radar";
                    else if (tags.has("ref")) type = "Radar " + tags.optString("ref", "");
                    String dStr = tags.optString("direction", "");
                    if (!dStr.isEmpty()) {
                        try { dir = Integer.parseInt(dStr.replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
                    }
                }
                out.add(new RadarPoint("osm:" + id, lat, lon, spd, type, dir));
            }
        } catch (Exception ignored) {}
        return out;
    }

    // ---- USER RADARS + OFFLINE MAPARADAR / IGO IMPORT ----
    public boolean addUserRadar(double lat, double lon, int limitKmh, String typeLabel) {
        if (Math.abs(lat) < 0.001 && Math.abs(lon) < 0.001) return false;
        RadarPoint rp = new RadarPoint("usr:" + System.currentTimeMillis(), lat, lon, limitKmh, typeLabel, -1);
        userRadars.add(rp);
        saveUserRadarsFile();
        return true;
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
                                o.optInt("dir", -1)));
                    }
                }
            }
        } catch (Exception ignored) {}

        // 2. User-marked radars
        try {
            File f = getRegisFile("radares_user.json");
            if (f.exists() && f.length() > 4) {
                JSONArray arr = new JSONArray(readFileStr(f));
                userRadars.clear();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    userRadars.add(new RadarPoint(
                            o.optString("id", "u:" + i),
                            o.optDouble("lat"), o.optDouble("lon"),
                            o.optInt("limit", 60),
                            o.optString("type", "Radar Cadastrado"),
                            o.optInt("dir", -1)));
                }
            }
        } catch (Exception ignored) {}

        // 3. Community MapaRadar / iGO offline file (/sdcard/RegisCar/radares_custom.txt)
        // Format: X(lon),Y(lat),TYPE,SPEED,DirType,Direction
        try {
            File f = getRegisFile("radares_custom.txt");
            if (f.exists() && f.length() > 10) {
                List<RadarPoint> parsed = new ArrayList<RadarPoint>();
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8));
                String line;
                int idx = 0;
                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#") || line.toUpperCase(Locale.US).startsWith("X,Y")) continue;
                    String[] p = line.split(",");
                    if (p.length >= 4) {
                        try {
                            double v0 = Double.parseDouble(p[0].trim());
                            double v1 = Double.parseDouble(p[1].trim());
                            // Auto-detect X=lon,Y=lat (iGO/MapaRadar Brazil: lon ~ -74..-34, lat ~ -34..+5)
                            double lon = v0;
                            double lat = v1;
                            int typeCode = Integer.parseInt(p[2].trim());
                            int spd = Integer.parseInt(p[3].trim());
                            int dir = (p.length >= 6 && !"0".equals(p[4].trim())) ? Integer.parseInt(p[5].trim()) : -1;
                            String tName = (typeCode == 2 || typeCode == 3) ? "Semáforo c/ Radar"
                                    : (typeCode == 5 ? "Radar Móvel" : "Radar Fixo");
                            parsed.add(new RadarPoint("mr:" + (idx++), lat, lon, spd > 0 ? spd : 60, tName, dir));
                        } catch (Exception ignoredLine) {}
                    }
                }
                br.close();
                customRadars.clear();
                customRadars.addAll(parsed);
            }
        } catch (Exception ignored) {}
    }

    private void saveOsmCache(double lat, double lon, List<RadarPoint> list) {
        try {
            JSONObject root = new JSONObject();
            root.put("centerLat", lat);
            root.put("centerLon", lon);
            JSONArray arr = new JSONArray();
            for (RadarPoint rp : list) {
                JSONObject o = new JSONObject();
                o.put("id", rp.id);
                o.put("lat", rp.lat);
                o.put("lon", rp.lon);
                o.put("limit", rp.limitKmh);
                o.put("type", rp.typeLabel);
                o.put("dir", rp.directionDeg);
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
        List<RadarPoint> all = new ArrayList<RadarPoint>(osmRadars.size() + customRadars.size() + userRadars.size());
        all.addAll(userRadars);
        all.addAll(customRadars);
        all.addAll(osmRadars);
        return all;
    }

    private static int parseSpeedKmh(String raw) {
        if (TextUtils.isEmpty(raw)) return 0;
        String s = raw.trim().toLowerCase(Locale.US);
        boolean mph = s.contains("mph");
        String digits = s.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return 0;
        try {
            int val = Integer.parseInt(digits);
            if (mph) val = (int) Math.round(val * 1.60934);
            return val;
        } catch (Exception e) {
            return 0;
        }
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

    private static String readFileStr(File f) throws Exception {
        FileInputStream fis = new FileInputStream(f);
        byte[] buf = new byte[(int) Math.min(f.length(), 2 * 1024 * 1024)];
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
