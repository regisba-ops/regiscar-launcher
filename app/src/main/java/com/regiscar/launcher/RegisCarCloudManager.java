package com.regiscar.launcher;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.graphics.YuvImage;
import android.hardware.Camera;
import android.os.Build;
import android.os.Environment;
import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * REGISCAR Cloud 4.0 Manager — 100% Free Architecture (Firebase Spark RTDB + User's Own Google Drive):
 * - Zero Google Play Services dependency (works natively on K4811 / Lelong / Android 10 head units!)
 * - TV/Car-style QR Code + 6-digit Pairing Code with Google Account on https://regisba-ops.github.io/regiscar-launcher/portal.html
 * - Syncs registered vehicle, active driver, all driver profiles, live telemetry (RAM/CPU/Temp), and GPS location
 * - Executes remote commands from the Web Portal:
 *     * SEND_FILE      -> downloads file/wallpaper/music/logo/backup/360-pack straight into /sdcard/RegisCar/...
 *     * LIST_DVR       -> indexes camera photos & DVR videos so the user can browse them inside the Portal
 *     * CAPTURE_PHOTO  -> captures camera frame and uploads preview/link back to the Portal
 *     * FETCH_DVR_FILE -> uploads requested photo/video to user's Google Drive (or inline JPG preview) and returns link
 */
public class RegisCarCloudManager {

    public static final String PORTAL_BASE_URL = "https://regisba-ops.github.io/regiscar-launcher/portal.html";
    public static final String DEFAULT_FIREBASE_DB_URL = "https://regiscar-e09c4-default-rtdb.firebaseio.com";
    private static final String DEFAULT_FIREBASE_API_KEY = "AIzaSyBm60WkrwLgSZmlC0e5JpqO9TOY2QNx6gg";

    private static final String PREFS = "regiscar_cloud_v4_prefs";
    private static final String KEY_DEVICE_ID = "device_id";
    private static final String KEY_FIREBASE_DB_URL = "firebase_db_url";
    private static final String KEY_UID = "account_uid";
    private static final String KEY_USER_NAME = "account_name";
    private static final String KEY_USER_EMAIL = "account_email";
    private static final String KEY_ID_TOKEN = "firebase_id_token";
    private static final String KEY_REFRESH_TOKEN = "firebase_refresh_token";
    private static final String KEY_TOKEN_OBTAINED_MS = "firebase_token_ms";
    private static final String KEY_DRIVE_TOKEN = "google_drive_token";
    private static final String KEY_PAIRED_AT = "paired_at_ms";
    private static final String KEY_PAIR_CODE = "active_pair_code";
    private static final String KEY_ALLOW_TRACKING = "allow_remote_tracking";
    private static final String KEY_ALLOW_FILES = "allow_remote_files";
    private static final String KEY_ALLOW_CAMERAS = "allow_remote_cameras";
    private static final String KEY_LAST_SYNC_MS = "last_sync_ms";
    private static final String KEY_LAST_SYNC_MSG = "last_sync_msg";

    public static class CloudAccount {
        public String deviceId = "";
        public String firebaseDbUrl = "";
        public String uid = "";
        public String userName = "";
        public String userEmail = "";
        public String idToken = "";
        public String refreshToken = "";
        public String driveToken = "";
        public long pairedAtMs = 0L;
        public String activePairCode = "";
        public boolean allowTracking = true;
        public boolean allowFiles = true;
        public boolean allowCameras = true;
        public long lastSyncMs = 0L;
        public String lastSyncMsg = "";

        public boolean isRegistered() {
            return !TextUtils.isEmpty(userEmail) && !TextUtils.isEmpty(uid) && !uid.startsWith("local_")
                    && (!TextUtils.isEmpty(idToken) || !TextUtils.isEmpty(refreshToken));
        }

        public boolean hasCloudBackend() {
            return !TextUtils.isEmpty(firebaseDbUrl) && firebaseDbUrl.startsWith("https://");
        }
    }

    public interface RemoteEventListener {
        void onRemoteFileReceived(String fileName, String savedPath, String targetFolder);
        void onRemoteCommandExecuted(String commandType, String summary);
    }

    private static RegisCarCloudManager instance;
    private final Context ctx;
    private final SharedPreferences prefs;
    private RemoteEventListener listener;
    private final SystemPerformanceMonitor perfMonitor = new SystemPerformanceMonitor();

    // Live camera streaming (1-by-1 channel snapshot stream)
    private volatile boolean streamRunning = false;
    private volatile String streamChannel = "all"; // front, rear, left, right, all
    private volatile long streamExpiresAtMs = 0L;
    private Thread streamWorkerThread = null;

    // Persistent background pairing watcher (keeps running even while Chrome is open in foreground!)
    private volatile boolean pairingWatchRunning = false;
    private volatile String pairingWatchCode = "";
    private Thread pairingWatchThread = null;
    private volatile int lastHttpCode = 0;

    // Geofence & Parking Guard autonomous state (synced from Portal /users/<uid>/vehicles/<devId>/geofence)
    private volatile boolean gfEnabled = false;
    private volatile String gfLabel = "Área Segura";
    private volatile double gfLat = 0.0;
    private volatile double gfLon = 0.0;
    private volatile int gfRadiusM = 150;
    private volatile int gfMaxSpeedKmh = 0;
    private volatile long lastGfExitAlertMs = 0L;
    private volatile long lastGfSpeedAlertMs = 0L;
    private volatile long lastGfConfigFetchMs = 0L;

    public static synchronized RegisCarCloudManager getInstance(Context ctx) {
        if (instance == null) {
            instance = new RegisCarCloudManager(ctx.getApplicationContext());
        }
        return instance;
    }

    private RegisCarCloudManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureDeviceId();
        loadCachedGeofence();
    }

    private void loadCachedGeofence() {
        gfEnabled = prefs.getBoolean("gf_enabled", false);
        gfLabel = prefs.getString("gf_label", "Área Segura");
        gfLat = Double.longBitsToDouble(prefs.getLong("gf_lat_bits", Double.doubleToRawLongBits(0.0)));
        gfLon = Double.longBitsToDouble(prefs.getLong("gf_lon_bits", Double.doubleToRawLongBits(0.0)));
        gfRadiusM = prefs.getInt("gf_radius_m", 150);
        gfMaxSpeedKmh = prefs.getInt("gf_max_speed_kmh", 0);
    }

    private void saveCachedGeofence() {
        prefs.edit()
                .putBoolean("gf_enabled", gfEnabled)
                .putString("gf_label", gfLabel != null ? gfLabel : "Área Segura")
                .putLong("gf_lat_bits", Double.doubleToRawLongBits(gfLat))
                .putLong("gf_lon_bits", Double.doubleToRawLongBits(gfLon))
                .putInt("gf_radius_m", gfRadiusM)
                .putInt("gf_max_speed_kmh", gfMaxSpeedKmh)
                .apply();
    }

    public boolean isGeofenceEnabled() {
        return gfEnabled;
    }

    public String getGeofenceSummary() {
        if (!gfEnabled) return "Cerca Virtual desligada";
        return gfLabel + " (" + gfRadiusM + "m" + (gfMaxSpeedKmh > 0 ? " • máx " + gfMaxSpeedKmh + " km/h" : "") + ")";
    }

    private void fetchGeofenceConfigSync(CloudAccount acc) {
        long now = System.currentTimeMillis();
        if (now - lastGfConfigFetchMs < 20000L) return;
        lastGfConfigFetchMs = now;
        try {
            String raw = httpGet(buildVehiclePath(acc, "/geofence"));
            if (TextUtils.isEmpty(raw) || "null".equals(raw.trim())) {
                if (gfEnabled) {
                    gfEnabled = false;
                    saveCachedGeofence();
                }
                return;
            }
            JSONObject o = new JSONObject(raw);
            gfEnabled = o.optBoolean("enabled", false);
            gfLabel = o.optString("label", "Área Segura");
            gfLat = o.optDouble("lat", 0.0);
            gfLon = o.optDouble("lon", 0.0);
            gfRadiusM = Math.max(30, o.optInt("radiusM", 150));
            gfMaxSpeedKmh = Math.max(0, o.optInt("maxSpeedKmh", 0));
            saveCachedGeofence();
        } catch (Throwable ignored) {}
    }

    /**
     * Evaluates live GPS against active Geofence / Parking Guard autonomously on the head unit
     * and pushes instant alerts to Firebase RTDB even when the driver's phone browser is closed!
     */
    public void checkGeofenceOnGps(final double lat, final double lon, final int speedKmh) {
        if (!gfEnabled) return;
        if (Math.abs(lat) < 0.0001 && Math.abs(lon) < 0.0001) return;
        final CloudAccount acc = getAccount();
        if (!acc.isRegistered() || !acc.hasCloudBackend() || !acc.allowTracking) return;

        final long now = System.currentTimeMillis();
        final boolean hasCenter = (Math.abs(gfLat) > 0.0001 || Math.abs(gfLon) > 0.0001);
        final int distM = hasCenter ? (int) Math.round(RadarManager.haversineMeters(lat, lon, gfLat, gfLon)) : 0;

        if (hasCenter && gfRadiusM >= 30 && distM > gfRadiusM + 10 && (now - lastGfExitAlertMs > 90000L)) {
            lastGfExitAlertMs = now;
            final String title = "🚨 Carro saiu da Cerca Virtual!";
            final String msg = "Fora de " + gfLabel + " (a " + distM + " m • limite " + gfRadiusM + " m) • " + speedKmh + " km/h";
            pushGeofenceAlertAsync("EXIT_ZONE", title, msg, lat, lon, speedKmh, distM);
        }

        if (gfMaxSpeedKmh >= 20 && speedKmh > gfMaxSpeedKmh + 2 && (now - lastGfSpeedAlertMs > 90000L)) {
            lastGfSpeedAlertMs = now;
            final String title = "⚡ Excesso de Velocidade (" + speedKmh + " km/h)!";
            final String msg = "Ultrapassou o limite definido de " + gfMaxSpeedKmh + " km/h (" + gfLabel + ")";
            pushGeofenceAlertAsync("SPEED_LIMIT", title, msg, lat, lon, speedKmh, distM);
        }
    }

    private void pushGeofenceAlertAsync(final String type, final String title, final String msg,
                                         final double lat, final double lon, final int speedKmh, final int distM) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    ensureFreshIdTokenSync();
                    CloudAccount acc = getAccount();
                    if (!acc.isRegistered() || !acc.hasCloudBackend()) return;
                    long ts = System.currentTimeMillis();
                    JSONObject alert = new JSONObject();
                    alert.put("type", type);
                    alert.put("title", title);
                    alert.put("message", msg);
                    alert.put("lat", Math.round(lat * 100000.0) / 100000.0);
                    alert.put("lon", Math.round(lon * 100000.0) / 100000.0);
                    alert.put("speedKmh", speedKmh);
                    alert.put("distanceM", distM);
                    alert.put("label", gfLabel);
                    alert.put("ts", ts);
                    alert.put("source", "headunit");
                    httpPutJson(buildVehiclePath(acc, "/geofence_alerts/alert_" + ts), alert.toString());

                    // Also immediately refresh live GPS so the Portal map moves right away!
                    JSONObject gps = new JSONObject();
                    gps.put("lat", lat);
                    gps.put("lon", lon);
                    gps.put("speedKmh", speedKmh);
                    gps.put("updatedAt", ts);
                    httpPatchJson(buildVehiclePath(acc, "/gps_live"), gps.toString());
                } catch (Throwable ignored) {}
            }
        }, "RegisCarGeofenceAlert").start();
    }

    public void setRemoteEventListener(RemoteEventListener l) {
        this.listener = l;
    }

    private String ensureDeviceId() {
        String id = prefs.getString(KEY_DEVICE_ID, "");
        if (TextUtils.isEmpty(id)) {
            String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.US);
            id = "RC-" + suffix;
            prefs.edit().putString(KEY_DEVICE_ID, id).apply();
        }
        return id;
    }

    public CloudAccount getAccount() {
        CloudAccount a = new CloudAccount();
        a.deviceId = ensureDeviceId();
        a.firebaseDbUrl = sanitizeDbUrl(prefs.getString(KEY_FIREBASE_DB_URL, ""));
        if (TextUtils.isEmpty(a.firebaseDbUrl)) {
            a.firebaseDbUrl = DEFAULT_FIREBASE_DB_URL;
        }
        a.uid = prefs.getString(KEY_UID, "");
        a.userName = prefs.getString(KEY_USER_NAME, "");
        a.userEmail = prefs.getString(KEY_USER_EMAIL, "");
        a.idToken = prefs.getString(KEY_ID_TOKEN, "");
        a.refreshToken = prefs.getString(KEY_REFRESH_TOKEN, "");
        a.driveToken = prefs.getString(KEY_DRIVE_TOKEN, "");
        a.pairedAtMs = prefs.getLong(KEY_PAIRED_AT, 0L);
        a.activePairCode = prefs.getString(KEY_PAIR_CODE, "");
        a.allowTracking = prefs.getBoolean(KEY_ALLOW_TRACKING, true);
        a.allowFiles = prefs.getBoolean(KEY_ALLOW_FILES, true);
        a.allowCameras = prefs.getBoolean(KEY_ALLOW_CAMERAS, true);
        a.lastSyncMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L);
        a.lastSyncMsg = prefs.getString(KEY_LAST_SYNC_MSG, "");
        return a;
    }

    public void setFirebaseDbUrl(String rawUrl) {
        String clean = sanitizeDbUrl(rawUrl);
        prefs.edit().putString(KEY_FIREBASE_DB_URL, clean).apply();
        // Keep VehicleTrackerManager Firebase URL synced too!
        try {
            TripComputerStore st = new TripComputerStore(ctx);
            TripComputerStore.VehicleProfile vp = st.loadVehicle();
            if (vp != null && !clean.equals(vp.trackerFirebaseUrl)) {
                vp.trackerFirebaseUrl = clean;
                st.saveVehicle(vp);
            }
        } catch (Throwable ignored) {}
    }

    public void setPermissions(boolean allowTracking, boolean allowFiles, boolean allowCameras) {
        prefs.edit()
                .putBoolean(KEY_ALLOW_TRACKING, allowTracking)
                .putBoolean(KEY_ALLOW_FILES, allowFiles)
                .putBoolean(KEY_ALLOW_CAMERAS, allowCameras)
                .apply();
    }

    public void saveLocalAccountRegistration(String name, String email, String uid, String idToken, String driveToken, String dbUrl) {
        saveLocalAccountRegistration(name, email, uid, idToken, "", driveToken, dbUrl);
    }

    public void saveLocalAccountRegistration(String name, String email, String uid, String idToken, String refreshToken, String driveToken, String dbUrl) {
        String cleanUid = !TextUtils.isEmpty(uid) ? uid.trim()
                : ("local_" + Integer.toHexString((email != null ? email.trim().toLowerCase(Locale.US) : "user").hashCode()));
        SharedPreferences.Editor ed = prefs.edit()
                .putString(KEY_UID, cleanUid)
                .putString(KEY_USER_NAME, name != null ? name.trim() : "")
                .putString(KEY_USER_EMAIL, email != null ? email.trim().toLowerCase(Locale.US) : "")
                .putLong(KEY_PAIRED_AT, System.currentTimeMillis());
        if (!TextUtils.isEmpty(idToken)) {
            ed.putString(KEY_ID_TOKEN, idToken.trim());
            ed.putLong(KEY_TOKEN_OBTAINED_MS, System.currentTimeMillis());
        }
        if (!TextUtils.isEmpty(refreshToken)) ed.putString(KEY_REFRESH_TOKEN, refreshToken.trim());
        if (!TextUtils.isEmpty(driveToken)) ed.putString(KEY_DRIVE_TOKEN, driveToken.trim());
        if (!TextUtils.isEmpty(dbUrl)) ed.putString(KEY_FIREBASE_DB_URL, sanitizeDbUrl(dbUrl));
        ed.apply();
        exportAccountSnapshotToDisk();
    }

    public void signOut() {
        prefs.edit()
                .remove(KEY_UID)
                .remove(KEY_USER_NAME)
                .remove(KEY_USER_EMAIL)
                .remove(KEY_ID_TOKEN)
                .remove(KEY_REFRESH_TOKEN)
                .remove(KEY_TOKEN_OBTAINED_MS)
                .remove(KEY_DRIVE_TOKEN)
                .remove(KEY_PAIRED_AT)
                .remove(KEY_LAST_SYNC_MS)
                .putString(KEY_LAST_SYNC_MSG, "Conta desconectada")
                .apply();
        exportAccountSnapshotToDisk();
    }

    /**
     * Automatically refreshes the Firebase ID token every 45 minutes using the saved refreshToken
     * so the car stays connected permanently without ever asking the driver to log in again!
     */
    private void ensureFreshIdTokenSync() {
        ensureFreshIdTokenSync(false);
    }

    public String getFreshIdTokenSync() {
        ensureFreshIdTokenSync(false);
        return prefs.getString(KEY_ID_TOKEN, "");
    }

    private void ensureFreshIdTokenSync(boolean force) {
        String rt = prefs.getString(KEY_REFRESH_TOKEN, "");
        if (TextUtils.isEmpty(rt)) return;
        long ageMs = System.currentTimeMillis() - prefs.getLong(KEY_TOKEN_OBTAINED_MS, 0L);
        if (!force && ageMs < 45L * 60L * 1000L && !TextUtils.isEmpty(prefs.getString(KEY_ID_TOKEN, ""))) return;
        HttpURLConnection c = null;
        try {
            URL u = new URL("https://securetoken.googleapis.com/v1/token?key=" + DEFAULT_FIREBASE_API_KEY);
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            String body = "grant_type=refresh_token&refresh_token=" + urlEnc(rt);
            OutputStream os = c.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.flush();
            os.close();
            if (c.getResponseCode() >= 200 && c.getResponseCode() < 300) {
                JSONObject o = new JSONObject(readStream(c.getInputStream()));
                String newToken = o.optString("id_token", "");
                String newRefresh = o.optString("refresh_token", "");
                if (!TextUtils.isEmpty(newToken)) {
                    SharedPreferences.Editor ed = prefs.edit()
                            .putString(KEY_ID_TOKEN, newToken)
                            .putLong(KEY_TOKEN_OBTAINED_MS, System.currentTimeMillis());
                    if (!TextUtils.isEmpty(newRefresh)) ed.putString(KEY_REFRESH_TOKEN, newRefresh);
                    ed.apply();
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public String generateNewPairingCode() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom rng = new SecureRandom();
        StringBuilder sb = new StringBuilder("RC-");
        for (int i = 0; i < 6; i++) {
            sb.append(chars.charAt(rng.nextInt(chars.length())));
        }
        String code = sb.toString();
        prefs.edit().putString(KEY_PAIR_CODE, code).apply();
        return code;
    }

    public String getOrCreatePairingCode() {
        String existing = prefs.getString(KEY_PAIR_CODE, "");
        return TextUtils.isEmpty(existing) ? generateNewPairingCode() : existing;
    }

    public String buildPortalPairingUrl(String pairCode) {
        CloudAccount acc = getAccount();
        StringBuilder url = new StringBuilder(PORTAL_BASE_URL);
        url.append("?pair=").append(urlEnc(pairCode));
        url.append("&dev=").append(urlEnc(acc.deviceId));
        try {
            TripComputerStore.VehicleProfile vp = new TripComputerStore(ctx).loadVehicle();
            if (vp != null) {
                if (!TextUtils.isEmpty(vp.model)) url.append("&car=").append(urlEnc(vp.model));
                if (!TextUtils.isEmpty(vp.plate)) url.append("&plate=").append(urlEnc(vp.plate));
            }
        } catch (Throwable ignored) {}
        if (acc.hasCloudBackend()) {
            url.append("&db=").append(urlEnc(acc.firebaseDbUrl));
        }
        return url.toString();
    }

    /**
     * Publishes waiting pairing ticket to Firebase RTDB so the phone Portal can complete Google Auth pairing.
     */
    public boolean publishPairingTicketSync(String pairCode) {
        CloudAccount acc = getAccount();
        if (!acc.hasCloudBackend() || TextUtils.isEmpty(pairCode)) return false;
        try {
            TripComputerStore.VehicleProfile vp = new TripComputerStore(ctx).loadVehicle();
            DriverProfileManager dpm = new DriverProfileManager(ctx);
            DriverProfileManager.DriverProfile dp = dpm.getActiveProfile();
            JSONObject ticket = new JSONObject();
            ticket.put("status", "waiting");
            ticket.put("pairCode", pairCode);
            ticket.put("deviceId", acc.deviceId);
            ticket.put("deviceModel", Build.MANUFACTURER + " " + Build.MODEL);
            ticket.put("carModel", vp != null ? vp.model : "");
            ticket.put("plate", vp != null ? vp.plate : "");
            ticket.put("driverName", dp != null ? dp.name : "Motorista");
            ticket.put("createdAt", System.currentTimeMillis());

            String endpoint = acc.firebaseDbUrl + "/pairing/" + urlEnc(pairCode) + ".json";
            return httpPutJson(endpoint, ticket.toString()) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Starts a persistent background pairing watcher that publishes /pairing/<code> and keeps polling
     * every 2 seconds for up to 5 minutes — EVEN while Chrome is open in the foreground on the head unit!
     */
    public synchronized void startPairingWatcher(final String pairCode, final Runnable onPairedCallback) {
        if (TextUtils.isEmpty(pairCode)) return;
        if (pairingWatchRunning && pairCode.equals(pairingWatchCode)
                && pairingWatchThread != null && pairingWatchThread.isAlive()) {
            // Re-publish ticket quickly to ensure fresh car/plate metadata
            new Thread(new Runnable() {
                @Override public void run() { publishPairingTicketSync(pairCode); }
            }).start();
            return;
        }
        stopPairingWatcher();
        pairingWatchRunning = true;
        pairingWatchCode = pairCode;
        pairingWatchThread = new Thread(new Runnable() {
            @Override
            public void run() {
                publishPairingTicketSync(pairCode);
                long deadline = System.currentTimeMillis() + (5L * 60L * 1000L);
                while (pairingWatchRunning && System.currentTimeMillis() < deadline) {
                    try {
                        if (checkPairingCompletedSync(pairCode)) {
                            pairingWatchRunning = false;
                            if (onPairedCallback != null) {
                                try { onPairedCallback.run(); } catch (Throwable ignored) {}
                            }
                            return;
                        }
                    } catch (Throwable ignored) {}
                    try { Thread.sleep(2000L); } catch (InterruptedException ie) { break; }
                }
                pairingWatchRunning = false;
            }
        }, "RegisCarPairWatcher");
        pairingWatchThread.start();
    }

    public synchronized void stopPairingWatcher() {
        pairingWatchRunning = false;
        if (pairingWatchThread != null) {
            pairingWatchThread.interrupt();
            pairingWatchThread = null;
        }
    }

    /**
     * Polls Firebase RTDB pairing ticket to detect when user authorized this head unit with Google Sign-In on the Portal!
     */
    public boolean checkPairingCompletedSync(String pairCode) {
        CloudAccount acc = getAccount();
        if (!acc.hasCloudBackend() || TextUtils.isEmpty(pairCode)) return false;
        try {
            String endpoint = acc.firebaseDbUrl + "/pairing/" + urlEnc(pairCode) + ".json";
            String raw = httpGet(endpoint);
            if (TextUtils.isEmpty(raw) || "null".equals(raw.trim())) return false;
            JSONObject o = new JSONObject(raw);
            if (!"paired".equalsIgnoreCase(o.optString("status", ""))) return false;

            String uid = o.optString("uid", "");
            String name = o.optString("name", "");
            String email = o.optString("email", "");
            String idToken = o.optString("idToken", "");
            String refreshToken = o.optString("refreshToken", "");
            String driveToken = o.optString("driveToken", "");
            String dbUrl = o.optString("firebaseDbUrl", acc.firebaseDbUrl);
            if (TextUtils.isEmpty(uid) || TextUtils.isEmpty(email)) return false;

            saveLocalAccountRegistration(name, email, uid, idToken, refreshToken, driveToken, dbUrl);
            // Delete ephemeral pairing ticket immediately after claiming!
            try { httpDelete(endpoint); } catch (Throwable ignored) {}
            // Immediately push full vehicle + driver + profiles + telemetry snapshot!
            syncFullStateSync(0.0, 0.0, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Pushes full Vehicle, Active Driver, All Driver Profiles, Live Telemetry (RAM/CPU/Temp) and optional GPS to Firebase RTDB.
     */
    public String syncFullStateSync(double lat, double lon, int speedKmh) {
        ensureFreshIdTokenSync();
        CloudAccount acc = getAccount();
        exportAccountSnapshotToDisk();
        if (!acc.isRegistered()) {
            String msg = "Toque em 'Entrar com Google' para autenticar esta central na nuvem.";
            recordSyncStatus(msg);
            return msg;
        }
        if (!acc.hasCloudBackend()) {
            String msg = "Cadastro salvo localmente (" + acc.userEmail + "). Configure a URL do Firebase Spark para sincronizar com o Portal Web.";
            recordSyncStatus(msg);
            return msg;
        }
        try {
            TripComputerStore tripStore = new TripComputerStore(ctx);
            TripComputerStore.VehicleProfile vp = tripStore.loadVehicle();
            CarCatalog carCatalog = new CarCatalog(ctx);
            CarCatalog.CarModel activeCar = carCatalog.getSelectedCar();
            DriverProfileManager dpm = new DriverProfileManager(ctx);
            DriverProfileManager.DriverProfile activeDriver = dpm.getActiveProfile();
            List<DriverProfileManager.DriverProfile> allDrivers = dpm.getAllProfiles();
            SystemPerformanceMonitor.Snapshot perf = perfMonitor.sample(ctx);
            DriveSafeConfig dsCfg = new DriveSafeConfig(ctx);

            // 1. User profile
            JSONObject profileJson = new JSONObject();
            profileJson.put("name", acc.userName);
            profileJson.put("email", acc.userEmail);
            profileJson.put("lastSeen", System.currentTimeMillis());
            httpPatchJson(buildUserPath(acc, "profile"), profileJson.toString());

            // 2. Vehicle + Driver + Profiles + Telemetry
            JSONObject dev = new JSONObject();
            dev.put("deviceId", acc.deviceId);
            dev.put("deviceModel", Build.MANUFACTURER + " " + Build.MODEL);
            String installedVer = "5.1.6";
            try {
                android.content.pm.PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
                if (pi != null && pi.versionName != null && !pi.versionName.trim().isEmpty()) {
                    installedVer = pi.versionName.trim();
                }
            } catch (Exception ignored) {}
            dev.put("appVersion", installedVer);
            dev.put("online", true);
            dev.put("lastSeen", System.currentTimeMillis());
            dev.put("lastSeenIso", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(new Date()));

            JSONObject veh = new JSONObject();
            veh.put("model", vp != null ? vp.model : "");
            veh.put("plate", vp != null ? vp.plate : "");
            veh.put("year", vp != null ? vp.year : "");
            veh.put("odometerKm", vp != null ? vp.currentOdometerKm : 0.0);
            veh.put("tankLiters", vp != null ? vp.tankCapacityL : 45.0);
            veh.put("garageCarId", activeCar != null ? activeCar.id : "");
            veh.put("garageCarName", activeCar != null ? activeCar.name : "");
            veh.put("garageCarColor", activeCar != null ? carCatalog.getCarColorId(activeCar) : "original");
            dev.put("vehicle", veh);

            JSONObject drv = new JSONObject();
            drv.put("activeId", activeDriver != null ? activeDriver.id : "");
            drv.put("activeName", activeDriver != null ? activeDriver.name : "Motorista");
            drv.put("driveSafe4", dsCfg.isEnabled());
            JSONArray profArr = new JSONArray();
            for (DriverProfileManager.DriverProfile p : allDrivers) {
                JSONObject po = new JSONObject();
                po.put("id", p.id);
                po.put("name", p.name);
                po.put("themeId", p.themeId);
                po.put("fontScalePct", p.infoScalePct);
                po.put("dockSlotCount", p.dockSlotCount);
                po.put("layoutMode", p.homeLayout);
                profArr.put(po);
            }
            drv.put("profiles", profArr);
            dev.put("driver", drv);

            JSONObject tel = new JSONObject();
            tel.put("sysRamUsedPct", perf.sysUsedPct);
            tel.put("sysRamFreeMb", perf.sysFreeMb);
            tel.put("sysRamTotalMb", perf.sysTotalMb);
            tel.put("launcherRamMb", Math.round(perf.appPssMb * 10f) / 10f);
            tel.put("launcherRamPct", Math.round(perf.appPctOfSystemRam * 10f) / 10f);
            tel.put("sysCpuPct", perf.sysCpuPct);
            tel.put("launcherCpuPct", Math.round(perf.appCpuPct * 10f) / 10f);
            tel.put("cpuTempC", Math.round(perf.tempC * 10f) / 10f);
            tel.put("tempStatus", perf.tempStatus);
            tel.put("uptimeSec", perf.uptimeSec);
            dev.put("telemetry", tel);

            JSONObject perms = new JSONObject();
            perms.put("tracking", acc.allowTracking);
            perms.put("files", acc.allowFiles);
            perms.put("cameras", acc.allowCameras);
            dev.put("permissions", perms);

            // Trip Computer: Summary, Fuel Logs, Recent Trips & Maintenance Alerts!
            try {
                TripComputerStore.ConsumptionSummary sum = tripStore.computeSummary();
                JSONObject board = new JSONObject();
                JSONObject sumObj = new JSONObject();
                sumObj.put("avgKmPerLAll", Math.round(sum.avgKmPerLAll * 100.0) / 100.0);
                sumObj.put("avgKmPerLGasolina", Math.round(sum.avgKmPerLGasolina * 100.0) / 100.0);
                sumObj.put("avgKmPerLEtanol", Math.round(sum.avgKmPerLEtanol * 100.0) / 100.0);
                sumObj.put("costPerKm", Math.round(sum.costPerKm * 100.0) / 100.0);
                sumObj.put("totalSpent", Math.round(sum.totalSpent * 100.0) / 100.0);
                sumObj.put("totalLiters", Math.round(sum.totalLiters * 10.0) / 10.0);
                sumObj.put("totalTripKm", Math.round(sum.totalTripKm * 10.0) / 10.0);
                sumObj.put("totalTripSec", sum.totalTripSec);
                sumObj.put("estimatedRangeKm", Math.round(sum.estimatedRangeKm));
                sumObj.put("fuelCount", sum.fuelCount);
                sumObj.put("tripCount", sum.tripCount);
                board.put("summary", sumObj);

                List<TripComputerStore.FuelEntry> fuels = tripStore.loadFuelEntries();
                JSONArray fArr = new JSONArray();
                for (int i = 0; i < Math.min(30, fuels.size()); i++) {
                    TripComputerStore.FuelEntry fe = fuels.get(i);
                    JSONObject fo = new JSONObject();
                    fo.put("dateStr", fe.dateStr != null ? fe.dateStr : "");
                    fo.put("fuelType", fe.fuelType != null ? fe.fuelType : "Gasolina");
                    fo.put("liters", Math.round(fe.liters * 100.0) / 100.0);
                    fo.put("pricePerLiter", Math.round(fe.pricePerLiter * 100.0) / 100.0);
                    fo.put("totalCost", Math.round(fe.totalCost * 100.0) / 100.0);
                    fo.put("odometerKm", Math.round(fe.odometerKm));
                    fo.put("kmPerL", Math.round(fe.computedKmPerL * 100.0) / 100.0);
                    fo.put("fullTank", fe.fullTank);
                    fArr.put(fo);
                }
                board.put("fuel_entries", fArr);

                List<TripComputerStore.TripRecord> trips = tripStore.loadTrips();
                JSONArray tArr = new JSONArray();
                // Export up to 20 MOST RECENT trips (newest first!) including start/end GPS & route polyline!
                int startIdx = trips.size() - 1;
                int endIdx = Math.max(0, trips.size() - 20);
                for (int i = startIdx; i >= endIdx; i--) {
                    TripComputerStore.TripRecord tr = trips.get(i);
                    JSONObject to = new JSONObject();
                    to.put("id", tr.id);
                    to.put("startTimeMs", tr.startTimeMs);
                    to.put("endTimeMs", tr.endTimeMs);
                    to.put("distanceKm", Math.round(tr.distanceKm * 100.0) / 100.0);
                    to.put("durationSec", tr.durationSec);
                    to.put("avgSpeedKmh", Math.round(tr.avgSpeedKmh * 10.0) / 10.0);
                    to.put("maxSpeedKmh", Math.round(tr.maxSpeedKmh * 10.0) / 10.0);
                    to.put("odometerEndKm", Math.round(tr.odometerEndKm));
                    to.put("startLat", Math.round(tr.startLat * 100000.0) / 100000.0);
                    to.put("startLon", Math.round(tr.startLon * 100000.0) / 100000.0);
                    to.put("endLat", Math.round(tr.endLat * 100000.0) / 100000.0);
                    to.put("endLon", Math.round(tr.endLon * 100000.0) / 100000.0);
                    if (tr.routePoints != null && !tr.routePoints.isEmpty()) {
                        JSONArray pArr = new JSONArray();
                        for (double[] pt : tr.routePoints) {
                            if (pt != null && pt.length >= 2) {
                                JSONArray pair = new JSONArray();
                                pair.put(Math.round(pt[0] * 100000.0) / 100000.0);
                                pair.put(Math.round(pt[1] * 100000.0) / 100000.0);
                                pArr.put(pair);
                            }
                        }
                        to.put("path", pArr);
                    }
                    tArr.put(to);
                }
                board.put("trips", tArr);

                TripComputerStore.MaintenanceAlertSummary ma = tripStore.computeMaintenanceAlerts();
                List<TripComputerStore.MaintenanceItem> mItems = tripStore.loadMaintenanceItems();
                double curOdo = vp != null ? vp.currentOdometerKm : 0.0;
                JSONObject mObj = new JSONObject();
                mObj.put("overdueCount", ma.overdueCount);
                mObj.put("dueSoonCount", ma.dueSoonCount);
                mObj.put("totalCount", ma.totalCount);
                mObj.put("mostUrgentTitle", ma.mostUrgentTitle != null ? ma.mostUrgentTitle : "");
                JSONArray miArr = new JSONArray();
                for (int i = 0; i < Math.min(20, mItems.size()); i++) {
                    TripComputerStore.MaintenanceItem mi = mItems.get(i);
                    JSONObject io = new JSONObject();
                    io.put("title", mi.title);
                    io.put("category", mi.category);
                    io.put("nextDueKm", Math.round(mi.nextDueKm));
                    io.put("status", TripComputerStore.computeMaintenanceStatus(mi, curOdo));
                    miArr.put(io);
                }
                mObj.put("items", miArr);
                board.put("maintenance", mObj);
                dev.put("board", board);
            } catch (Throwable ignored) {}

            if (acc.allowTracking && (Math.abs(lat) > 0.0001 || Math.abs(lon) > 0.0001)) {
                JSONObject gps = new JSONObject();
                gps.put("lat", lat);
                gps.put("lon", lon);
                gps.put("speedKmh", speedKmh);
                gps.put("updatedAt", System.currentTimeMillis());
                dev.put("gps_live", gps);
            }

            String res = httpPatchJson(buildVehiclePath(acc, ""), dev.toString());
            if (res == null && lastHttpCode == 401 && !TextUtils.isEmpty(acc.refreshToken)) {
                ensureFreshIdTokenSync(true);
                acc = getAccount();
                httpPatchJson(buildUserPath(acc, "profile"), profileJson.toString());
                res = httpPatchJson(buildVehiclePath(acc, ""), dev.toString());
            }
            if (res != null) {
                String msg = "Sincronizado com o Portal às " + new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
                recordSyncStatus(msg);
                return msg;
            }
            String err = "Falha ao sincronizar (HTTP " + lastHttpCode + "). Toque em 'Entrar com Google' para reconectar.";
            recordSyncStatus(err);
            return err;
        } catch (Throwable t) {
            String err = "Erro ao sincronizar: " + t.getMessage();
            recordSyncStatus(err);
            return err;
        }
    }

    /**
     * Checks Firebase RTDB for pending remote commands sent from the Web Portal (SEND_FILE, LIST_DVR, CAPTURE_PHOTO, FETCH_DVR_FILE, PING).
     */
    public void pollAndExecuteRemoteCommandsSync(double curLat, double curLon, int curSpeedKmh) {
        ensureFreshIdTokenSync();
        CloudAccount acc = getAccount();
        if (!acc.isRegistered() || !acc.hasCloudBackend()) return;
        fetchGeofenceConfigSync(acc);
        try {
            String raw = httpGet(buildVehiclePath(acc, "/commands"));
            if (TextUtils.isEmpty(raw) || "null".equals(raw.trim())) return;
            JSONObject all = new JSONObject(raw);
            Iterator<String> keys = all.keys();
            while (keys.hasNext()) {
                String cmdId = keys.next();
                JSONObject cmd = all.optJSONObject(cmdId);
                if (cmd == null) continue;
                String status = cmd.optString("status", "");
                if (!"pending".equalsIgnoreCase(status)) continue;

                String type = cmd.optString("type", "").toUpperCase(Locale.US);
                handleSingleRemoteCommand(acc, cmdId, type, cmd, curLat, curLon, curSpeedKmh);
            }
        } catch (Throwable ignored) {}
    }

    private void handleSingleRemoteCommand(CloudAccount acc, String cmdId, String type, JSONObject cmd,
                                           double curLat, double curLon, int curSpeedKmh) {
        JSONObject result = new JSONObject();
        try {
            result.put("executedAt", System.currentTimeMillis());
            if ("PING_TELEMETRY".equals(type)) {
                String s = syncFullStateSync(curLat, curLon, curSpeedKmh);
                result.put("status", "done");
                result.put("message", s);
            } else if ("SEND_FILE".equals(type)) {
                if (!acc.allowFiles) {
                    result.put("status", "denied");
                    result.put("message", "Recebimento remoto de arquivos desativado na central.");
                } else {
                    String fileUrl = cmd.optString("url", "");
                    String base64Data = cmd.optString("base64", "");
                    String fileName = sanitizeFileName(cmd.optString("fileName", "arquivo_portal.bin"));
                    String folder = cmd.optString("targetFolder", "downloads");
                    File saved = receiveRemoteFile(fileUrl, base64Data, fileName, folder, acc.driveToken);
                    if (saved != null && saved.exists()) {
                        result.put("status", "done");
                        result.put("savedPath", saved.getAbsolutePath());
                        result.put("sizeKb", Math.max(1, saved.length() / 1024L));
                        result.put("message", "Arquivo salvo em " + saved.getAbsolutePath());
                        if (listener != null) listener.onRemoteFileReceived(saved.getName(), saved.getAbsolutePath(), folder);
                    } else {
                        result.put("status", "error");
                        result.put("message", "Falha ao baixar/gravar arquivo na central.");
                    }
                }
            } else if ("LIST_DVR".equals(type)) {
                if (!acc.allowCameras) {
                    result.put("status", "denied");
                    result.put("message", "Acesso remoto às câmeras desativado na central.");
                } else {
                    JSONArray idx = buildDvrCatalogJson(40);
                    httpPutJson(buildVehiclePath(acc, "/dvr_index"), idx.toString());
                    result.put("status", "done");
                    result.put("count", idx.length());
                    result.put("message", idx.length() + " fotos/vídeos encontrados na central.");
                }
            } else if ("CAPTURE_PHOTO".equals(type)) {
                if (!acc.allowCameras) {
                    result.put("status", "denied");
                    result.put("message", "Acesso remoto às câmeras desativado na central.");
                } else {
                    String ch = cmd.optString("channel", "all").toLowerCase(Locale.US);
                    // Prefer fast live NV21 camera preview capture (works natively on K4811 4-cam AVM!)
                    String dataUri = captureLivePreviewDataUri(ch, 640, 74);
                    String driveUrl = "";
                    String fName = "cam_" + ch + "_" + System.currentTimeMillis() + ".jpg";
                    if (TextUtils.isEmpty(dataUri)) {
                        File photo = captureOrFindLatestCameraPhoto();
                        if (photo != null && photo.exists()) {
                            dataUri = encodeChannelJpegDataUri(photo, ch, 640, 74);
                            driveUrl = uploadFileToUserGoogleDrive(acc.driveToken, photo, "image/jpeg");
                            fName = photo.getName();
                        }
                    }
                    if (!TextUtils.isEmpty(dataUri)) {
                        result.put("status", "done");
                        result.put("channel", ch);
                        result.put("fileName", fName);
                        if (!TextUtils.isEmpty(driveUrl)) result.put("resultUrl", driveUrl);
                        result.put("previewDataUri", dataUri);
                        result.put("message", "Foto capturada (" + getChannelLabel(ch) + ")!");
                    } else {
                        result.put("status", "error");
                        result.put("message", "Câmera indisponível ou sem permissão na central.");
                    }
                }
            } else if ("STREAM_CAMERA".equals(type)) {
                if (!acc.allowCameras) {
                    result.put("status", "denied");
                    result.put("message", "Acesso remoto às câmeras desativado na central.");
                } else {
                    String ch = cmd.optString("channel", "front").toLowerCase(Locale.US);
                    int durSec = Math.max(15, Math.min(180, cmd.optInt("durationSec", 45)));
                    startLiveCameraStream(ch, durSec);
                    result.put("status", "done");
                    result.put("channel", ch);
                    result.put("message", "Streaming ao vivo iniciado: " + getChannelLabel(ch));
                }
            } else if ("STOP_STREAM".equals(type)) {
                stopLiveCameraStream();
                result.put("status", "done");
                result.put("message", "Streaming de câmera encerrado.");
            } else if ("STREAM_DVR_VIDEO".equals(type)) {
                if (!acc.allowCameras) {
                    result.put("status", "denied");
                    result.put("message", "Acesso remoto às câmeras desativado na central.");
                } else {
                    String path = cmd.optString("path", "");
                    int startSec = Math.max(0, cmd.optInt("startSec", 0));
                    File vf = new File(path);
                    if (vf.exists() && vf.isFile()) {
                        startDvrVideoStream(vf, startSec);
                        result.put("status", "done");
                        result.put("fileName", vf.getName());
                        result.put("message", "▶ Streaming do vídeo DVR iniciado: " + vf.getName());
                    } else {
                        result.put("status", "error");
                        result.put("message", "Vídeo DVR não encontrado na central: " + path);
                    }
                }
            } else if ("TOGGLE_DVR_KEEP".equals(type)) {
                if (!acc.allowCameras) {
                    result.put("status", "denied");
                    result.put("message", "Acesso remoto às câmeras desativado na central.");
                } else {
                    String path = cmd.optString("path", "");
                    File f = new File(path);
                    if (f.exists() && f.isFile()) {
                        boolean keptNow = toggleRemoteDvrKeepFile(f);
                        JSONArray idx = buildDvrCatalogJson(60);
                        httpPutJson(buildVehiclePath(acc, "/dvr_index"), idx.toString());
                        result.put("status", "done");
                        result.put("message", keptNow
                                ? ("🔒 Marcado como MANTER: " + f.getName())
                                : ("🔓 Status MANTER removido: " + f.getName()));
                    } else {
                        result.put("status", "error");
                        result.put("message", "Arquivo não encontrado: " + path);
                    }
                }
            } else if ("FETCH_DVR_FILE".equals(type)) {
                if (!acc.allowCameras) {
                    result.put("status", "denied");
                    result.put("message", "Acesso remoto às câmeras desativado na central.");
                } else {
                    String path = cmd.optString("path", "");
                    File f = new File(path);
                    if (f.exists() && f.isFile()) {
                        String low = f.getName().toLowerCase(Locale.US);
                        String mime = low.endsWith(".mp4") ? "video/mp4" : "image/jpeg";
                        String driveUrl = uploadFileToUserGoogleDrive(acc.driveToken, f, mime);
                        if (!TextUtils.isEmpty(driveUrl)) {
                            result.put("status", "done");
                            result.put("resultUrl", driveUrl);
                            result.put("fileName", f.getName());
                            result.put("message", "Link do arquivo no seu Google Drive pronto!");
                        } else if (!low.endsWith(".mp4")) {
                            String dataUri = encodeCompressedJpegDataUri(f, 800, 76);
                            result.put("status", "done");
                            result.put("previewDataUri", dataUri);
                            result.put("fileName", f.getName());
                            result.put("message", "Foto pronta para visualização no Portal!");
                        } else {
                            result.put("status", "error");
                            result.put("message", "Para enviar vídeos MP4 grandes, autorize o Google Drive ao entrar no Portal.");
                        }
                    } else {
                        result.put("status", "error");
                        result.put("message", "Arquivo não encontrado: " + path);
                    }
                }
            } else {
                result.put("status", "error");
                result.put("message", "Comando desconhecido: " + type);
            }
            httpPatchJson(buildVehiclePath(acc, "/commands/" + urlEnc(cmdId)), result.toString());
            if (listener != null) listener.onRemoteCommandExecuted(type, result.optString("message", ""));
        } catch (Throwable t) {
            try {
                result.put("status", "error");
                result.put("message", "Erro: " + t.getMessage());
                httpPatchJson(buildVehiclePath(acc, "/commands/" + urlEnc(cmdId)), result.toString());
            } catch (Throwable ignored) {}
        }
    }

    private File resolveTargetDirectory(String folder) {
        File ext = Environment.getExternalStorageDirectory();
        File dst;
        if ("wallpaper".equals(folder)) dst = new File(ext, "RegisCar");
        else if ("driver_photo".equals(folder)) dst = new File(ext, "RegisCar/drivers");
        else if ("radio_logo".equals(folder)) dst = new File(ext, "K4811/radio");
        else if ("music".equals(folder)) dst = new File(ext, "Music/RegisCar");
        else if ("backup".equals(folder)) dst = new File(ext, "RegisCar/backups");
        else if ("360_car".equals(folder)) dst = new File(ext, "RegisCar/360_cars");
        else dst = new File(ext, "RegisCar/inbox");
        if (!dst.exists()) dst.mkdirs();
        return dst;
    }

    private File receiveRemoteFile(String fileUrl, String base64Data, String fileName, String folder, String driveToken) {
        try {
            File dir = resolveTargetDirectory(folder);
            String finalName = "wallpaper".equals(folder) ? "wallpaper.jpg" : fileName;
            File out = new File(dir, finalName);

            if (!TextUtils.isEmpty(base64Data)) {
                int comma = base64Data.indexOf(',');
                String pure = comma >= 0 ? base64Data.substring(comma + 1) : base64Data;
                byte[] bytes = Base64.decode(pure, Base64.DEFAULT);
                FileOutputStream fos = new FileOutputStream(out);
                fos.write(bytes);
                fos.flush();
                fos.close();
                return out;
            }
            if (!TextUtils.isEmpty(fileUrl)) {
                HttpURLConnection conn = (HttpURLConnection) new URL(fileUrl).openConnection();
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(30000);
                if (!TextUtils.isEmpty(driveToken) && fileUrl.contains("googleapis.com")) {
                    conn.setRequestProperty("Authorization", "Bearer " + driveToken);
                }
                if (conn.getResponseCode() != 200) return null;
                InputStream is = conn.getInputStream();
                FileOutputStream fos = new FileOutputStream(out);
                byte[] buf = new byte[16384];
                int n;
                long total = 0;
                while ((n = is.read(buf)) > 0 && total < 50L * 1024L * 1024L) {
                    fos.write(buf, 0, n);
                    total += n;
                }
                fos.flush();
                fos.close();
                is.close();
                conn.disconnect();
                return out;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private JSONArray buildDvrCatalogJson(int maxItems) {
        JSONArray arr = new JSONArray();
        List<File> found = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        String[] dvrFolders = new String[]{"dvr-full", "dvr-front", "dvr-rear", "dvr-left", "dvr-right"};
        for (String df : dvrFolders) {
            collectMediaFiles(new File(ext, "RegisCar/DVR/" + df), found, 0);
        }
        File[] roots = new File[]{
                new File(ext, "RegisCar/360_evidencias"),
                new File(ext, "RegisCar/360_captures"),
                new File(ext, "RegisCar/tracker_photos"),
                new File(ext, "ivicar/video"),
                new File(ext, "DVR"),
                new File(ext, "DCIM/Camera")
        };
        for (File r : roots) collectMediaFiles(r, found, 0);

        // Also scan mounted USB pendrives (/storage/* and /mnt/media_rw/*) for RegisCar/DVR/* & ivicar/video
        String[] usbBases = new String[]{"/storage", "/mnt/media_rw", "/mnt/usb_storage"};
        for (String ub : usbBases) {
            File bd = new File(ub);
            File[] kids = bd.listFiles();
            if (kids == null) continue;
            for (File k : kids) {
                if (k == null || !k.isDirectory() || !k.canRead()) continue;
                String kn = k.getName().toLowerCase(Locale.US);
                if (kn.equals("emulated") || kn.equals("self") || kn.equals("sdcard") || kn.equals("user") || kn.equals("pass_through")) continue;
                for (String df : dvrFolders) {
                    collectMediaFiles(new File(k, "RegisCar/DVR/" + df), found, 0);
                }
                collectMediaFiles(new File(k, "ivicar/video"), found, 0);
            }
        }

        // Deduplicate & sort newest first
        java.util.LinkedHashMap<String, File> uniq = new java.util.LinkedHashMap<String, File>();
        for (File f : found) uniq.put(f.getAbsolutePath(), f);
        List<File> dedup = new ArrayList<File>(uniq.values());
        java.util.Collections.sort(dedup, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US);
        for (int i = 0; i < Math.min(maxItems, dedup.size()); i++) {
            File f = dedup.get(i);
            try {
                String abs = f.getAbsolutePath();
                String low = f.getName().toLowerCase(Locale.US);
                boolean isVid = low.endsWith(".mp4") || low.endsWith(".ts");
                String folderTag = detectDvrFolderTag(abs, isVid);
                String storageTag = (abs.contains("/storage/emulated") || abs.startsWith("/sdcard")) ? "SDCard" : "USB";
                boolean kept = abs.contains("360_evidencias") || new File(abs + ".keep").exists();

                JSONObject o = new JSONObject();
                o.put("name", f.getName());
                o.put("path", abs);
                o.put("type", isVid ? "video" : "photo");
                o.put("folder", folderTag);
                o.put("storage", storageTag);
                o.put("kept", kept);
                o.put("sizeKb", Math.max(1, f.length() / 1024L));
                o.put("date", sdf.format(new Date(f.lastModified())));
                arr.put(o);
            } catch (Throwable ignored) {}
        }
        return arr;
    }

    private static String detectDvrFolderTag(String absPath, boolean isVideo) {
        String low = absPath == null ? "" : absPath.toLowerCase(Locale.US);
        if (low.contains("dvr-full")) return "dvr-full";
        if (low.contains("dvr-front")) return "dvr-front";
        if (low.contains("dvr-rear")) return "dvr-rear";
        if (low.contains("dvr-left")) return "dvr-left";
        if (low.contains("dvr-right")) return "dvr-right";
        if (low.contains("360_evidencias")) return "evidencia";
        return isVideo ? "dvr-full" : "fotos";
    }

    private static boolean toggleRemoteDvrKeepFile(File f) {
        File marker = new File(f.getAbsolutePath() + ".keep");
        if (marker.exists()) {
            marker.delete();
            return false;
        }
        try { marker.createNewFile(); } catch (Throwable ignored) {}
        return true;
    }

    private void collectMediaFiles(File dir, List<File> out, int depth) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || depth > 3 || out.size() >= 180) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f.isDirectory()) {
                collectMediaFiles(f, out, depth + 1);
            } else if (f.isFile() && f.length() > 4096) {
                String n = f.getName().toLowerCase(Locale.US);
                if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".mp4") || n.endsWith(".ts")) {
                    out.add(f);
                }
            }
        }
    }

    private File captureOrFindLatestCameraPhoto() {
        // 1. Try fresh snapshot from VehicleTrackerManager camera helper
        try {
            File shot = VehicleTrackerManager.getInstance(ctx).captureCameraPhotoSync();
            if (shot != null && shot.exists() && shot.length() > 2048) return shot;
        } catch (Throwable ignored) {}
        // 2. Fallback to most recent captured photo on head unit
        List<File> found = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        collectMediaFiles(new File(ext, "RegisCar/360_captures"), found, 0);
        collectMediaFiles(new File(ext, "RegisCar/tracker_photos"), found, 0);
        collectMediaFiles(new File(ext, "DCIM/Camera"), found, 0);
        File latest = null;
        for (File f : found) {
            String n = f.getName().toLowerCase(Locale.US);
            if ((n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png"))
                    && (latest == null || f.lastModified() > latest.lastModified())) {
                latest = f;
            }
        }
        return latest;
    }

    private static String getChannelLabel(String ch) {
        if ("front".equals(ch)) return "Câmera Frontal";
        if ("rear".equals(ch)) return "Câmera Traseira";
        if ("left".equals(ch)) return "Câmera Esquerda";
        if ("right".equals(ch)) return "Câmera Direita";
        return "4 Câmeras (Quad / 360°)";
    }

    /**
     * Starts or switches the live snapshot-streaming loop for one specific camera channel
     * (front / rear / left / right / all) and pushes compact JPEG frames every ~1.6s to Firebase RTDB.
     */
    private synchronized void startLiveCameraStream(String channel, int durationSec) {
        streamChannel = TextUtils.isEmpty(channel) ? "front" : channel;
        streamExpiresAtMs = System.currentTimeMillis() + (durationSec * 1000L);
        if (streamRunning && streamWorkerThread != null && streamWorkerThread.isAlive()) {
            return; // Already streaming — channel & timer updated live!
        }
        streamRunning = true;
        streamWorkerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                int seq = 0;
                while (streamRunning && System.currentTimeMillis() < streamExpiresAtMs) {
                    long loopStart = System.currentTimeMillis();
                    try {
                        ensureFreshIdTokenSync();
                        CloudAccount acc = getAccount();
                        if (!acc.isRegistered() || !acc.hasCloudBackend() || !acc.allowCameras) {
                            break;
                        }
                        String ch = streamChannel;
                        // 1. Real-time NV21 camera preview capture (fast ~40ms on K4811 4-cam AVM!)
                        String uri = captureLivePreviewDataUri(ch, 480, 62);
                        String sourceNote = "Câmera Ao Vivo";
                        if (TextUtils.isEmpty(uri)) {
                            // 2. Fallback to latest DVR/tracker snapshot
                            File frame = captureOrFindLatestCameraPhoto();
                            if (frame != null && frame.exists()) {
                                uri = encodeChannelJpegDataUri(frame, ch, 480, 62);
                                sourceNote = "Última Captura";
                            }
                        }
                        if (!TextUtils.isEmpty(uri)) {
                            seq++;
                            JSONObject payload = new JSONObject();
                            payload.put("active", true);
                            payload.put("channel", ch);
                            payload.put("channelLabel", getChannelLabel(ch));
                            payload.put("statusMsg", sourceNote);
                            payload.put("frameSeq", seq);
                            payload.put("updatedAt", System.currentTimeMillis());
                            payload.put("imageDataUri", uri);
                            httpPutJson(buildVehiclePath(acc, "/live_stream"), payload.toString());
                        } else {
                            JSONObject stErr = new JSONObject();
                            stErr.put("active", false);
                            stErr.put("statusMsg", "Câmera ocupada ou sem permissão na central");
                            stErr.put("updatedAt", System.currentTimeMillis());
                            httpPatchJson(buildVehiclePath(acc, "/live_stream"), stErr.toString());
                        }
                    } catch (Throwable ignored) {}
                    long elapsed = System.currentTimeMillis() - loopStart;
                    long sleepMs = Math.max(400L, 1600L - elapsed);
                    try { Thread.sleep(sleepMs); } catch (InterruptedException ie) { break; }
                }
                streamRunning = false;
                try {
                    CloudAccount acc = getAccount();
                    if (acc.isRegistered() && acc.hasCloudBackend()) {
                        JSONObject off = new JSONObject();
                        off.put("active", false);
                        off.put("updatedAt", System.currentTimeMillis());
                        httpPatchJson(buildVehiclePath(acc, "/live_stream"), off.toString());
                    }
                } catch (Throwable ignored) {}
            }
        }, "RegisCarLiveStream");
        streamWorkerThread.start();
    }

    /**
     * Streams a recorded DVR MP4/TS video from head unit storage (SDCard or USB) to the Web Portal
     * frame-by-frame via Firebase RTDB /live_stream using Android MediaMetadataRetriever (no server needed!).
     */
    private synchronized void startDvrVideoStream(final File videoFile, final int startSec) {
        stopLiveCameraStream();
        streamRunning = true;
        streamExpiresAtMs = System.currentTimeMillis() + (180 * 1000L);
        streamWorkerThread = new Thread(new Runnable() {
            @Override public void run() {
                android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                try {
                    mmr.setDataSource(videoFile.getAbsolutePath());
                    String durStr = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
                    long durMs = 15000L;
                    try { if (!TextUtils.isEmpty(durStr)) durMs = Math.max(1000L, Long.parseLong(durStr)); } catch (Exception ignored) {}
                    int durSec = Math.max(1, (int) (durMs / 1000L));
                    int stepSec = durSec > 120 ? 3 : (durSec > 45 ? 2 : 1);
                    int seq = 0;

                    for (int posSec = startSec; posSec <= durSec && streamRunning && System.currentTimeMillis() < streamExpiresAtMs; posSec += stepSec) {
                        long t0 = System.currentTimeMillis();
                        ensureFreshIdTokenSync();
                        CloudAccount acc = getAccount();
                        if (!acc.isRegistered() || !acc.hasCloudBackend() || !acc.allowCameras) break;

                        Bitmap bmp = mmr.getFrameAtTime(posSec * 1000000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                        if (bmp != null) {
                            String uri = bitmapToCompressedDataUri(bmp, 540, 68);
                            bmp.recycle();
                            if (!TextUtils.isEmpty(uri)) {
                                seq++;
                                JSONObject payload = new JSONObject();
                                payload.put("active", true);
                                payload.put("channel", "dvr");
                                payload.put("channelLabel", "🎬 DVR: " + videoFile.getName());
                                payload.put("statusMsg", "Reproduzindo gravação • " + posSec + "s / " + durSec + "s");
                                payload.put("frameSeq", seq);
                                payload.put("updatedAt", System.currentTimeMillis());
                                payload.put("imageDataUri", uri);
                                httpPutJson(buildVehiclePath(acc, "/live_stream"), payload.toString());
                            }
                        }
                        long spent = System.currentTimeMillis() - t0;
                        long sleepMs = Math.max(350L, 1200L - spent);
                        try { Thread.sleep(sleepMs); } catch (InterruptedException ie) { break; }
                    }
                } catch (Throwable ignored) {
                } finally {
                    try { mmr.release(); } catch (Throwable ignored) {}
                    streamRunning = false;
                    try {
                        CloudAccount acc = getAccount();
                        if (acc.isRegistered() && acc.hasCloudBackend()) {
                            JSONObject off = new JSONObject();
                            off.put("active", false);
                            off.put("statusMsg", "Fim da reprodução DVR: " + videoFile.getName());
                            off.put("updatedAt", System.currentTimeMillis());
                            httpPatchJson(buildVehiclePath(acc, "/live_stream"), off.toString());
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }, "RegisCarDvrVideoStream");
        streamWorkerThread.start();
    }

    private static String bitmapToCompressedDataUri(Bitmap src, int maxDim, int quality) {
        try {
            int w = src.getWidth(), h = src.getHeight();
            Bitmap scaled = src;
            if (w > maxDim || h > maxDim) {
                float sc = Math.min((float) maxDim / w, (float) maxDim / h);
                scaled = Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)), true);
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos);
            if (scaled != src) scaled.recycle();
            return "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable e) {
            return "";
        }
    }

    public synchronized void stopLiveCameraStream() {
        streamRunning = false;
        if (streamWorkerThread != null) {
            streamWorkerThread.interrupt();
        }
    }

    /**
     * Captures a live NV21 preview frame directly from the head unit's hardware camera (Camera.open(0)),
     * which works natively on K4811/NWD 4-channel AVM 360 cameras where takePicture() hangs or fails!
     * Crops the exact requested quadrant (front / rear / left / right) or keeps full quad ("all").
     */
    @SuppressWarnings("deprecation")
    private String captureLivePreviewDataUri(String channel, int maxDim, int quality) {
        if (Build.VERSION.SDK_INT >= 23
                && ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return "";
        }
        Camera cam = null;
        SurfaceTexture tex = null;
        try {
            int num = Camera.getNumberOfCameras();
            if (num <= 0) return "";
            cam = Camera.open(0);
            if (cam == null) return "";

            tex = new SurfaceTexture(42);
            cam.setPreviewTexture(tex);
            Camera.Parameters params = cam.getParameters();
            final Camera.Size pSize = params.getPreviewSize();
            final int pFmt = params.getPreviewFormat();

            final byte[][] yuvHolder = new byte[1][];
            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            cam.setOneShotPreviewCallback(new Camera.PreviewCallback() {
                @Override
                public void onPreviewFrame(byte[] data, Camera camera) {
                    yuvHolder[0] = data;
                    latch.countDown();
                }
            });
            cam.startPreview();
            latch.await(1800L, java.util.concurrent.TimeUnit.MILLISECONDS);
            try { cam.stopPreview(); } catch (Throwable ignored) {}
            cam.release();
            cam = null;

            byte[] yuv = yuvHolder[0];
            if (yuv == null || yuv.length < 1024 || pSize == null || pSize.width <= 0 || pSize.height <= 0) {
                return "";
            }
            int fmt = (pFmt == ImageFormat.NV21 || pFmt == ImageFormat.YUY2) ? pFmt : ImageFormat.NV21;
            YuvImage yuvImg = new YuvImage(yuv, fmt, pSize.width, pSize.height, null);
            ByteArrayOutputStream jpegOut = new ByteArrayOutputStream();
            yuvImg.compressToJpeg(new Rect(0, 0, pSize.width, pSize.height), 80, jpegOut);
            byte[] jpegBytes = jpegOut.toByteArray();

            Bitmap bmp = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.length);
            if (bmp == null) return "";

            boolean cropQuadrant = ("front".equals(channel) || "rear".equals(channel)
                    || "left".equals(channel) || "right".equals(channel))
                    && bmp.getWidth() >= 640 && bmp.getHeight() >= 360;
            if (cropQuadrant) {
                int hw = bmp.getWidth() / 2;
                int hh = bmp.getHeight() / 2;
                int x = ("rear".equals(channel) || "right".equals(channel)) ? hw : 0;
                int y = ("left".equals(channel) || "right".equals(channel)) ? hh : 0;
                Bitmap cropped = Bitmap.createBitmap(bmp, x, y, hw, hh);
                if (cropped != bmp) bmp.recycle();
                bmp = cropped;
            }
            if (bmp.getWidth() > maxDim || bmp.getHeight() > maxDim) {
                float r = Math.min((float) maxDim / bmp.getWidth(), (float) maxDim / bmp.getHeight());
                Bitmap sc = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * r)),
                        Math.max(1, Math.round(bmp.getHeight() * r)), true);
                if (sc != bmp) bmp.recycle();
                bmp = sc;
            }
            ByteArrayOutputStream finalOut = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, finalOut);
            bmp.recycle();
            return "data:image/jpeg;base64," + Base64.encodeToString(finalOut.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (cam != null) {
                try { cam.stopPreview(); } catch (Throwable ignored) {}
                try { cam.release(); } catch (Throwable ignored) {}
            }
            if (tex != null) {
                try { tex.release(); } catch (Throwable ignored) {}
            }
        }
    }

    /**
     * Crops the exact 2x2 AVM camera quadrant (front / rear / left / right) or keeps full frame ("all"),
     * then scales and compresses to a crisp compact Data URI JPEG for fast streaming over 4G.
     */
    private static String encodeChannelJpegDataUri(File f, String channel, int maxDim, int quality) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            boolean cropQuadrant = ("front".equals(channel) || "rear".equals(channel)
                    || "left".equals(channel) || "right".equals(channel))
                    && o.outWidth >= 640 && o.outHeight >= 360;
            int targetDecode = cropQuadrant ? (maxDim * 2) : maxDim;
            int sample = 1;
            while (o.outWidth / sample > targetDecode * 2 || o.outHeight / sample > targetDecode * 2) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (bmp == null) return "";

            if (cropQuadrant && bmp.getWidth() >= 320 && bmp.getHeight() >= 180) {
                int hw = bmp.getWidth() / 2;
                int hh = bmp.getHeight() / 2;
                int x = ("rear".equals(channel) || "right".equals(channel)) ? hw : 0;
                int y = ("left".equals(channel) || "right".equals(channel)) ? hh : 0;
                Bitmap cropped = Bitmap.createBitmap(bmp, x, y, hw, hh);
                if (cropped != bmp) bmp.recycle();
                bmp = cropped;
            }

            if (bmp.getWidth() > maxDim || bmp.getHeight() > maxDim) {
                float r = Math.min((float) maxDim / bmp.getWidth(), (float) maxDim / bmp.getHeight());
                Bitmap sc = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * r)),
                        Math.max(1, Math.round(bmp.getHeight() * r)), true);
                if (sc != bmp) bmp.recycle();
                bmp = sc;
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos);
            bmp.recycle();
            return "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String encodeCompressedJpegDataUri(File f, int maxDim, int quality) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int sample = 1;
            while (o.outWidth / sample > maxDim * 2 || o.outHeight / sample > maxDim * 2) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (bmp == null) return "";
            if (bmp.getWidth() > maxDim || bmp.getHeight() > maxDim) {
                float r = Math.min((float) maxDim / bmp.getWidth(), (float) maxDim / bmp.getHeight());
                Bitmap sc = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * r)),
                        Math.max(1, Math.round(bmp.getHeight() * r)), true);
                if (sc != bmp) bmp.recycle();
                bmp = sc;
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos);
            bmp.recycle();
            return "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable ignored) {
            return "";
        }
    }

    /**
     * Uploads a photo/video directly to the user's OWN Google Drive (15 GB free per user!)
     * using Drive REST API v3 multipart upload and returns its viewable Drive link.
     */
    private String uploadFileToUserGoogleDrive(String driveToken, File file, String mimeType) {
        if (TextUtils.isEmpty(driveToken) || file == null || !file.exists() || file.length() > 25L * 1024L * 1024L) {
            return "";
        }
        HttpURLConnection conn = null;
        try {
            String boundary = "regiscar_" + System.currentTimeMillis();
            URL url = new URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,webViewLink,webContentLink");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(45000);
            conn.setRequestProperty("Authorization", "Bearer " + driveToken);
            conn.setRequestProperty("Content-Type", "multipart/related; boundary=" + boundary);

            JSONObject meta = new JSONObject();
            meta.put("name", "REGISCAR_" + file.getName());

            OutputStream os = conn.getOutputStream();
            os.write(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n").getBytes("UTF-8"));
            os.write(meta.toString().getBytes("UTF-8"));
            os.write(("\r\n--" + boundary + "\r\nContent-Type: " + mimeType + "\r\n\r\n").getBytes("UTF-8"));

            FileInputStream fis = new FileInputStream(file);
            byte[] buf = new byte[16384];
            int n;
            while ((n = fis.read(buf)) > 0) os.write(buf, 0, n);
            fis.close();
            os.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));
            os.flush();
            os.close();

            if (conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
                String resp = readStream(conn.getInputStream());
                JSONObject o = new JSONObject(resp);
                String link = o.optString("webViewLink", "");
                if (TextUtils.isEmpty(link)) {
                    String fid = o.optString("id", "");
                    if (!TextUtils.isEmpty(fid)) link = "https://drive.google.com/file/d/" + fid + "/view";
                }
                return link;
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return "";
    }

    private void exportAccountSnapshotToDisk() {
        try {
            CloudAccount acc = getAccount();
            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            if (!dir.exists()) dir.mkdirs();
            JSONObject o = new JSONObject();
            o.put("deviceId", acc.deviceId);
            o.put("uid", acc.uid);
            o.put("userName", acc.userName);
            o.put("userEmail", acc.userEmail);
            o.put("firebaseDbUrl", acc.firebaseDbUrl);
            o.put("registered", acc.isRegistered());
            o.put("updatedAt", System.currentTimeMillis());
            FileOutputStream fos = new FileOutputStream(new File(dir, "cloud_account.json"));
            fos.write(o.toString(2).getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Throwable ignored) {}
    }

    private void recordSyncStatus(String msg) {
        prefs.edit()
                .putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis())
                .putString(KEY_LAST_SYNC_MSG, msg)
                .apply();
    }

    private String buildUserPath(CloudAccount acc, String sub) {
        String path = acc.firebaseDbUrl + "/users/" + urlEnc(acc.uid) + "/" + sub + ".json";
        if (!TextUtils.isEmpty(acc.idToken)) path += "?auth=" + urlEnc(acc.idToken);
        return path;
    }

    private String buildVehiclePath(CloudAccount acc, String sub) {
        String path = acc.firebaseDbUrl + "/users/" + urlEnc(acc.uid) + "/vehicles/" + urlEnc(acc.deviceId) + sub + ".json";
        if (!TextUtils.isEmpty(acc.idToken)) path += "?auth=" + urlEnc(acc.idToken);
        return path;
    }

    private static String sanitizeDbUrl(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String sanitizeFileName(String name) {
        if (TextUtils.isEmpty(name)) return "arquivo.bin";
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String urlEnc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); } catch (Exception e) { return s == null ? "" : s; }
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(urlStr).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            if (c.getResponseCode() >= 200 && c.getResponseCode() < 300) {
                return readStream(c.getInputStream());
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
        return null;
    }

    private String httpPutJson(String urlStr, String json) {
        return httpWriteJson("PUT", urlStr, json);
    }

    private String httpPatchJson(String urlStr, String json) {
        return httpWriteJson("PATCH", urlStr, json);
    }

    private String httpWriteJson(String method, String urlStr, String json) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(urlStr).openConnection();
            if ("PATCH".equals(method)) {
                c.setRequestMethod("POST");
                c.setRequestProperty("X-HTTP-Method-Override", "PATCH");
            } else {
                c.setRequestMethod(method);
            }
            c.setDoOutput(true);
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            byte[] data = json.getBytes("UTF-8");
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.flush();
            os.close();
            int code = c.getResponseCode();
            lastHttpCode = code;
            if (code >= 200 && code < 300) {
                return readStream(c.getInputStream());
            }
        } catch (Throwable ignored) {
            lastHttpCode = -1;
        } finally {
            if (c != null) c.disconnect();
        }
        return null;
    }

    private static void httpDelete(String urlStr) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(urlStr).openConnection();
            c.setRequestMethod("DELETE");
            c.setConnectTimeout(6000);
            c.getResponseCode();
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readStream(InputStream is) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }
}
