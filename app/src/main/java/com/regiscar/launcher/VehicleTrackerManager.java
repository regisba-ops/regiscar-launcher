package com.regiscar.launcher;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Zero-Server Vehicle Tracking, Camera Snapshot & Trip Report Manager for REGISCAR Launcher!
 *
 * Works 100% WITHOUT owning or paying for a backend server:
 * 1. Live Web Tracking from any phone browser anywhere (4G/Wi-Fi):
 *    - Head unit publishes compact JSON telemetry (+ optional camera snapshot) to a private
 *      random secret topic on public open-source relay ntfy.sh (`regiscar_trk_<secretCode>`).
 *    - Owner opens `https://regisba-ops.github.io/regiscar-launcher/rastreador.html#id=<secretCode>`
 *      on any phone browser (hosted free on GitHub Pages) to see real-time GPS map, route trail,
 *      speed, plate, odometer and camera photos!
 * 2. Direct Email & WhatsApp Sharing:
 *    - Sends live position, Google Maps link, live web tracker link and trip summaries directly
 *      to the owner's configured Email (via FormSubmit AJAX) or WhatsApp (`wa.me` link / QR Code).
 * 3. Rich HTML Trip Report with Attached Car Camera Photos:
 *    - Captures real snapshots from the head unit's connected camera (or latest DVR/Camera frame)
 *      and embeds them into `/sdcard/RegisCar/relatorio_trajetos.html`, viewable locally on phone
 *      via `/relatorio` on the Launcher's embedded Wi-Fi server!
 */
public class VehicleTrackerManager {
    public static final String WEB_TRACKER_BASE =
            "https://regisba-ops.github.io/regiscar-launcher/rastreador.html";
    private static final String NTFY_TOPIC_PREFIX = "regiscar_trk_";

    public interface ActionCallback {
        void onDone(boolean ok, String message, File extraFile);
    }

    private static VehicleTrackerManager instance;
    private final Context ctx;
    private final TripComputerStore store;
    private final SharedPreferences gpsPrefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> periodicFuture = null;
    private int runningIntervalSec = 0;

    private LocationManager bgLocManager;
    private boolean bgLocListening = false;

    private volatile long lastPublishMs = 0L;
    private volatile long lastParkedNtfyMs = 0L;
    private volatile long lastGpsFixMs = 0L;
    private volatile double lastKnownLat = 0.0;
    private volatile double lastKnownLon = 0.0;
    private volatile int lastKnownSpeedKmh = 0;
    private volatile float lastKnownBearing = 0f;
    private volatile double lastKnownTripKm = 0.0;
    private volatile long lastKnownTripSec = 0L;
    private volatile int publishedCount = 0;
    private volatile String lastStatusText = "Aguardando ativação ou sinal GPS";

    private final LocationListener bgLocationListener = new LocationListener() {
        @Override public void onLocationChanged(Location loc) {
            if (loc == null) return;
            double lat = loc.getLatitude();
            double lon = loc.getLongitude();
            if (Math.abs(lat) < 0.001 && Math.abs(lon) < 0.001) return;
            int spd = loc.hasSpeed() ? Math.max(0, Math.round(loc.getSpeed() * 3.6f)) : lastKnownSpeedKmh;
            if (spd < 2) spd = 0;
            float brg = loc.hasBearing() ? loc.getBearing() : lastKnownBearing;
            updateKnownGps(lat, lon, spd, brg, lastKnownTripKm, lastKnownTripSec);
        }
        @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
        @Override public void onProviderEnabled(String provider) {}
        @Override public void onProviderDisabled(String provider) {}
    };

    public static synchronized VehicleTrackerManager getInstance(Context ctx) {
        if (instance == null) {
            instance = new VehicleTrackerManager(ctx.getApplicationContext());
        }
        return instance;
    }

    private VehicleTrackerManager(Context ctx) {
        this.ctx = ctx;
        this.store = new TripComputerStore(ctx);
        this.gpsPrefs = ctx.getSharedPreferences("regiscar_tracker_gps", Context.MODE_PRIVATE);
        this.lastKnownLat = Double.longBitsToDouble(gpsPrefs.getLong("lat", Double.doubleToRawLongBits(0.0)));
        this.lastKnownLon = Double.longBitsToDouble(gpsPrefs.getLong("lon", Double.doubleToRawLongBits(0.0)));
        this.lastGpsFixMs = gpsPrefs.getLong("ts", 0L);
        this.bgLocManager = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
    }

    public String getWebTrackerUrl(TripComputerStore.VehicleProfile v) {
        String code = (v != null && !TextUtils.isEmpty(v.trackerCode)) ? v.trackerCode.trim() : "";
        if (code.isEmpty()) {
            TripComputerStore.VehicleProfile loaded = store.loadVehicle();
            code = loaded.trackerCode;
            if (v == null) v = loaded;
        }
        String fb = normalizeFirebaseBaseUrl(v != null ? v.trackerFirebaseUrl : "");
        if (!fb.isEmpty()) {
            try {
                return WEB_TRACKER_BASE + "#id=" + code + "&fb=" + URLEncoder.encode(fb, "UTF-8");
            } catch (Exception ignored) {}
        }
        return WEB_TRACKER_BASE + "#id=" + code;
    }

    public static String normalizeFirebaseBaseUrl(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        if (!s.startsWith("https://") && !s.startsWith("http://")) {
            s = "https://" + s;
        }
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (!s.contains("firebaseio.com") && !s.contains("firebasedatabase.app")) return "";
        return s;
    }

    public String getLastStatusText() {
        return lastStatusText;
    }

    public int getPublishedCount() {
        return publishedCount;
    }

    public boolean isPeriodicRunning() {
        return periodicFuture != null && !periodicFuture.isCancelled() && !periodicFuture.isDone();
    }

    /** Records any valid GPS fix (from MainActivity or background listener) and persists it for garage fallback. */
    public void updateKnownGps(double lat, double lon, int speedKmh, float bearing,
                               double activeTripKm, long activeTripSec) {
        if (Math.abs(lat) < 0.001 && Math.abs(lon) < 0.001) return;
        lastKnownLat = lat;
        lastKnownLon = lon;
        lastKnownSpeedKmh = Math.max(0, speedKmh);
        lastKnownBearing = bearing;
        lastKnownTripKm = activeTripKm;
        lastKnownTripSec = activeTripSec;
        lastGpsFixMs = System.currentTimeMillis();
        gpsPrefs.edit()
                .putLong("lat", Double.doubleToRawLongBits(lat))
                .putLong("lon", Double.doubleToRawLongBits(lon))
                .putLong("ts", lastGpsFixMs)
                .apply();
    }

    /** Returns {lat, lon, isCached(0 or 1)} checking live fix, all Android LocationProviders, and cached prefs. */
    public double[] resolveBestGps() {
        long now = System.currentTimeMillis();
        if ((Math.abs(lastKnownLat) > 0.001 || Math.abs(lastKnownLon) > 0.001) && (now - lastGpsFixMs) < 120000L) {
            return new double[]{lastKnownLat, lastKnownLon, 0.0};
        }
        try {
            if (bgLocManager != null && (Build.VERSION.SDK_INT < 23
                    || ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    || ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)) {
                Location best = null;
                String[] providers = new String[]{
                        LocationManager.GPS_PROVIDER,
                        LocationManager.NETWORK_PROVIDER,
                        LocationManager.PASSIVE_PROVIDER
                };
                for (String prov : providers) {
                    try {
                        Location l = bgLocManager.getLastKnownLocation(prov);
                        if (l != null && (Math.abs(l.getLatitude()) > 0.001 || Math.abs(l.getLongitude()) > 0.001)) {
                            if (best == null || l.getTime() > best.getTime()) {
                                best = l;
                            }
                        }
                    } catch (Exception ignored) {}
                }
                if (best != null) {
                    int spd = best.hasSpeed() ? Math.max(0, Math.round(best.getSpeed() * 3.6f)) : 0;
                    if (spd < 2) spd = 0;
                    updateKnownGps(best.getLatitude(), best.getLongitude(), spd, best.getBearing(), lastKnownTripKm, lastKnownTripSec);
                    return new double[]{best.getLatitude(), best.getLongitude(), 0.0};
                }
            }
        } catch (Exception ignored) {}

        if (Math.abs(lastKnownLat) > 0.001 || Math.abs(lastKnownLon) > 0.001) {
            return new double[]{lastKnownLat, lastKnownLon, 1.0};
        }
        return new double[]{0.0, 0.0, 0.0};
    }

    private void ensureBackgroundGpsListening() {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                if (bgLocListening || bgLocManager == null) return;
                try {
                    if (Build.VERSION.SDK_INT >= 23
                            && ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                            && ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                        return;
                    }
                    if (bgLocManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                        bgLocManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000L, 0f, bgLocationListener, Looper.getMainLooper());
                    }
                    if (bgLocManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                        bgLocManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 15000L, 0f, bgLocationListener, Looper.getMainLooper());
                    }
                    try {
                        bgLocManager.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 5000L, 0f, bgLocationListener, Looper.getMainLooper());
                    } catch (Exception ignored) {}
                    bgLocListening = true;
                } catch (Exception ignored) {}
            }
        });
    }

    private void stopBackgroundGpsListening() {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                if (!bgLocListening || bgLocManager == null) return;
                try { bgLocManager.removeUpdates(bgLocationListener); } catch (Exception ignored) {}
                bgLocListening = false;
            }
        });
    }

    /** Starts the continuous periodic GPS publisher (default every 30s) even while parked or using Waze/Spotify! */
    public synchronized void startPeriodicTracking() {
        TripComputerStore.VehicleProfile v = store.loadVehicle();
        int intervalSec = Math.max(15, v.trackerIntervalSec > 0 ? v.trackerIntervalSec : 30);
        if (isPeriodicRunning() && runningIntervalSec == intervalSec) {
            ensureBackgroundGpsListening();
            return;
        }
        stopPeriodicTracking();
        runningIntervalSec = intervalSec;
        ensureBackgroundGpsListening();
        periodicFuture = scheduler.scheduleAtFixedRate(new Runnable() {
            @Override public void run() {
                try {
                    TripComputerStore.VehicleProfile cur = store.loadVehicle();
                    if (!cur.trackerEnabled) {
                        stopPeriodicTracking();
                        return;
                    }
                    double[] pos = resolveBestGps();
                    boolean hasCoords = (Math.abs(pos[0]) > 0.001 || Math.abs(pos[1]) > 0.001);
                    boolean isCached = pos[2] > 0.5;
                    long now = System.currentTimeMillis();
                    int spd = (now - lastGpsFixMs < 20000L) ? lastKnownSpeedKmh : 0;
                    boolean hasFb = !normalizeFirebaseBaseUrl(cur.trackerFirebaseUrl).isEmpty();
                    // Smart parked throttle: when using free ntfy.sh (250 msg/day) and car is parked,
                    // send every 3 min instead of every 30s so free quota lasts the entire day!
                    if (!hasFb && cur.trackerSmartParkThrottle && spd < 3 && lastParkedNtfyMs > 0
                            && (now - lastParkedNtfyMs) < 180000L) {
                        return;
                    }
                    lastPublishMs = now;
                    boolean ok = publishTelemetryBlocking(cur, pos[0], pos[1], spd, lastKnownBearing,
                            lastKnownTripKm, lastKnownTripSec, null, isCached, !hasCoords);
                    if (ok && spd < 3) lastParkedNtfyMs = now;
                    else if (spd >= 3) lastParkedNtfyMs = 0L;
                } catch (Exception ignored) {}
            }
        }, intervalSec, intervalSec, TimeUnit.SECONDS);
    }

    public synchronized void stopPeriodicTracking() {
        if (periodicFuture != null) {
            periodicFuture.cancel(false);
            periodicFuture = null;
        }
        runningIntervalSec = 0;
        stopBackgroundGpsListening();
    }

    /**
     * Activates live tracking, starts the 30-second periodic background loop,
     * and IMMEDIATELY sends the current GPS coordinate (or waiting heartbeat if indoors)!
     */
    public void enableAndPublishNow(final ActionCallback cb) {
        TripComputerStore.VehicleProfile v = store.loadVehicle();
        v.trackerEnabled = true;
        if (v.trackerIntervalSec < 15) v.trackerIntervalSec = 30;
        store.saveVehicle(v);
        startPeriodicTracking();

        final TripComputerStore.VehicleProfile finalV = v;
        bg.execute(new Runnable() {
            @Override public void run() {
                double[] pos = resolveBestGps();
                boolean hasCoords = (Math.abs(pos[0]) > 0.001 || Math.abs(pos[1]) > 0.001);
                boolean isCached = pos[2] > 0.5;
                lastPublishMs = System.currentTimeMillis();
                boolean ok = publishTelemetryBlocking(finalV, pos[0], pos[1], lastKnownSpeedKmh,
                        lastKnownBearing, lastKnownTripKm, lastKnownTripSec, null, isCached, !hasCoords);
                String msg;
                if (ok && hasCoords) {
                    msg = String.format(Locale.US, "Posição enviada (%.5f, %.5f) • atualizando a cada %ds!",
                            pos[0], pos[1], finalV.trackerIntervalSec);
                } else if (ok) {
                    msg = "Rastreador ATIVO (" + finalV.trackerIntervalSec + "s) — aguardando fixação de satélites GPS no carro...";
                } else {
                    msg = lastStatusText;
                }
                if (cb != null) cb.onDone(ok, msg, null);
            }
        });
    }

    public File getPhotosDir() {
        File dir = new File(store.getStorageDir(), "tracker_photos");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public List<File> listSavedTrackerPhotos() {
        List<File> list = new ArrayList<File>();
        File[] files = getPhotosDir().listFiles();
        if (files != null) {
            Arrays.sort(files, new Comparator<File>() {
                @Override public int compare(File a, File b) {
                    return Long.compare(b.lastModified(), a.lastModified());
                }
            });
            for (File f : files) {
                if (f.isFile() && f.length() > 500) list.add(f);
            }
        }
        return list;
    }

    /** Called continuously from MainActivity GPS listener — updates live fix & publishes immediately on first fix! */
    public void onGpsUpdate(double lat, double lon, int speedKmh, float bearing,
                            double activeTripKm, long activeTripSec) {
        if (Math.abs(lat) < 0.001 && Math.abs(lon) < 0.001) return;
        updateKnownGps(lat, lon, speedKmh, bearing, activeTripKm, activeTripSec);
        TripComputerStore.VehicleProfile v = store.loadVehicle();
        if (!v.trackerEnabled) return;
        if (!isPeriodicRunning()) startPeriodicTracking();

        long now = System.currentTimeMillis();
        long intervalMs = Math.max(15, v.trackerIntervalSec) * 1000L;
        if (now - lastPublishMs < intervalMs) return;

        lastPublishMs = now;
        publishTelemetryAsync(v, lat, lon, speedKmh, bearing, activeTripKm, activeTripSec, null, null);
    }

    public void publishTelemetryAsync(final TripComputerStore.VehicleProfile v,
                                      final double lat, final double lon,
                                      final int speedKmh, final float bearing,
                                      final double tripKm, final long tripSec,
                                      final File optionalPhotoFile,
                                      final ActionCallback cb) {
        bg.execute(new Runnable() {
            @Override public void run() {
                double useLat = lat;
                double useLon = lon;
                boolean isCached = false;
                if (Math.abs(useLat) < 0.001 && Math.abs(useLon) < 0.001) {
                    double[] best = resolveBestGps();
                    useLat = best[0];
                    useLon = best[1];
                    isCached = best[2] > 0.5;
                }
                boolean hasCoords = (Math.abs(useLat) > 0.001 || Math.abs(useLon) > 0.001);
                boolean ok = publishTelemetryBlocking(v, useLat, useLon, speedKmh, bearing, tripKm, tripSec,
                        optionalPhotoFile, isCached, !hasCoords);
                String msg = ok
                        ? (hasCoords
                            ? String.format(Locale.US, "Posição publicada (%.5f, %.5f) às %s!", useLat, useLon, nowBr())
                            : "Central conectada às " + nowBr() + " — aguardando sinal GPS do carro.")
                        : lastStatusText;
                if (cb != null) cb.onDone(ok, msg, optionalPhotoFile);
            }
        });
    }

    private boolean publishTelemetryBlocking(TripComputerStore.VehicleProfile v,
                                             double lat, double lon, int speedKmh, float bearing,
                                             double tripKm, long tripSec, File photoFile) {
        boolean hasCoords = (Math.abs(lat) > 0.001 || Math.abs(lon) > 0.001);
        return publishTelemetryBlocking(v, lat, lon, speedKmh, bearing, tripKm, tripSec, photoFile, false, !hasCoords);
    }

    private boolean publishTelemetryBlocking(TripComputerStore.VehicleProfile v,
                                             double lat, double lon, int speedKmh, float bearing,
                                             double tripKm, long tripSec, File photoFile,
                                             boolean cachedGps, boolean gpsWaiting) {
        if (v == null) v = store.loadVehicle();
        if (TextUtils.isEmpty(v.trackerCode)) {
            v.trackerCode = TripComputerStore.generateRandomTrackerCode();
            store.saveVehicle(v);
        }
        HttpURLConnection conn = null;
        try {
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("time", nowBr());
            o.put("lat", Math.round(lat * 1000000.0) / 1000000.0);
            o.put("lon", Math.round(lon * 1000000.0) / 1000000.0);
            o.put("spd", speedKmh);
            o.put("brg", Math.round(bearing));
            o.put("car", (v.model + " " + v.year).trim());
            o.put("plate", v.plate == null ? "" : v.plate);
            o.put("odo", Math.round(v.currentOdometerKm * 10.0) / 10.0);
            o.put("tripKm", Math.round(tripKm * 100.0) / 100.0);
            o.put("tripSec", tripSec);
            o.put("moving", speedKmh >= 4);
            o.put("intervalSec", Math.max(15, v.trackerIntervalSec));
            if (cachedGps) o.put("cachedGps", true);
            if (gpsWaiting) o.put("gpsWaiting", true);

            if (photoFile != null && photoFile.exists()) {
                String b64 = encodeCompactJpegBase64(photoFile, 320, 58);
                if (b64 != null && b64.length() < 36000) {
                    o.put("photo", b64);
                }
            }

            // Always persist valid coordinates to local trail log (/sdcard/RegisCar/tracker_log.jsonl)
            if (!gpsWaiting) {
                appendLocalTrackerLog(o);
            }

            String payloadStr = o.toString();
            byte[] payload = payloadStr.getBytes(StandardCharsets.UTF_8);

            // 1. Optional Unlimited Free Firebase Realtime Database (Spark Plan REST API)
            String fbBase = normalizeFirebaseBaseUrl(v.trackerFirebaseUrl);
            boolean fbOk = false;
            if (!fbBase.isEmpty()) {
                fbOk = postToFirebaseRealtime(fbBase, v.trackerCode.trim(), payload);
                if (fbOk) {
                    publishedCount++;
                    lastStatusText = gpsWaiting
                            ? ("Firebase Online (" + nowBr() + ") • aguardando satélites GPS (#" + publishedCount + ")")
                            : String.format(Locale.US, "✓ Firebase enviado às %s (%.5f, %.5f) • #%d",
                                    nowBr(), lat, lon, publishedCount);
                    return true;
                }
            }

            // 2. Default zero-config free relay (ntfy.sh)
            URL url = new URL("https://ntfy.sh/" + NTFY_TOPIC_PREFIX + v.trackerCode.trim());
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "text/plain; charset=UTF-8");
            conn.setRequestProperty("Title", "REGISCAR GPS");
            conn.setRequestProperty("Priority", "2");
            conn.setRequestProperty("User-Agent", "REGISCAR-Launcher/3.27");
            OutputStream os = conn.getOutputStream();
            os.write(payload);
            os.flush();
            os.close();
            int code = conn.getResponseCode();
            if (code >= 200 && code < 300) {
                publishedCount++;
                if (gpsWaiting) {
                    lastStatusText = "Online (" + nowBr() + ") • aguardando satélites GPS (#" + publishedCount + ")";
                } else {
                    lastStatusText = String.format(Locale.US, "✓ Enviado às %s (%.5f, %.5f) • #%d",
                            nowBr(), lat, lon, publishedCount);
                }
                return true;
            } else if (code == 429) {
                lastStatusText = "Limite diário ntfy.sh (HTTP 429) — ative Modo Economia ou configure Firebase Spark Grátis!";
                return false;
            } else {
                lastStatusText = "Falha HTTP " + code + " ao enviar posição para ntfy.sh.";
                return false;
            }
        } catch (Exception e) {
            lastStatusText = "Sem internet no momento (" + (e.getClass().getSimpleName()) + ") — ponto salvo localmente.";
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private boolean postToFirebaseRealtime(String fbBase, String code, byte[] jsonBytes) {
        HttpURLConnection c1 = null;
        HttpURLConnection c2 = null;
        try {
            String safeCode = URLEncoder.encode(code, "UTF-8");
            URL postUrl = new URL(fbBase + "/regiscar/" + safeCode + "/points.json");
            c1 = (HttpURLConnection) postUrl.openConnection();
            c1.setRequestMethod("POST");
            c1.setConnectTimeout(10000);
            c1.setReadTimeout(12000);
            c1.setDoOutput(true);
            c1.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            OutputStream os1 = c1.getOutputStream();
            os1.write(jsonBytes);
            os1.flush();
            os1.close();
            int rc1 = c1.getResponseCode();

            URL putUrl = new URL(fbBase + "/regiscar/" + safeCode + "/latest.json");
            c2 = (HttpURLConnection) putUrl.openConnection();
            c2.setRequestMethod("PUT");
            c2.setConnectTimeout(8000);
            c2.setReadTimeout(10000);
            c2.setDoOutput(true);
            c2.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            OutputStream os2 = c2.getOutputStream();
            os2.write(jsonBytes);
            os2.flush();
            os2.close();
            c2.getResponseCode();
            return rc1 >= 200 && rc1 < 300;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (c1 != null) c1.disconnect();
            if (c2 != null) c2.disconnect();
        }
    }

    /** Exports all recorded GPS coordinates (/sdcard/RegisCar/tracker_log.jsonl + trips) as a standard .GPX track! */
    public File exportTrackerLogAsGpx() {
        try {
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            iso.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            File out = new File(store.getStorageDir(), "regiscar_trajeto_" + stamp + ".gpx");
            TripComputerStore.VehicleProfile v = store.loadVehicle();

            StringBuilder gpx = new StringBuilder();
            gpx.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
               .append("<gpx version=\"1.1\" creator=\"REGISCAR Launcher\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
               .append("  <metadata><name>REGISCAR — ").append(esc((v.model + " " + v.year + " " + v.plate).trim())).append("</name>")
               .append("<time>").append(iso.format(new Date())).append("</time></metadata>\n")
               .append("  <trk><name>Trajeto GPS REGISCAR</name><trkseg>\n");

            int pts = 0;
            File logFile = new File(store.getStorageDir(), "tracker_log.jsonl");
            if (logFile.exists() && logFile.length() > 10) {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(logFile), StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.trim().isEmpty()) continue;
                    try {
                        JSONObject o = new JSONObject(line);
                        double lat = o.optDouble("lat", 0.0);
                        double lon = o.optDouble("lon", 0.0);
                        if (Math.abs(lat) < 0.001 && Math.abs(lon) < 0.001) continue;
                        long t = o.optLong("t", System.currentTimeMillis());
                        int spd = o.optInt("spd", 0);
                        gpx.append(String.format(Locale.US,
                                "    <trkpt lat=\"%.6f\" lon=\"%.6f\"><time>%s</time><cmt>%d km/h</cmt></trkpt>\n",
                                lat, lon, iso.format(new Date(t)), spd));
                        pts++;
                    } catch (Exception ignored) {}
                }
                br.close();
            }

            if (pts == 0) {
                // Fallback to recorded trip start/end coordinates + last known GPS
                List<TripComputerStore.TripRecord> trips = store.loadTrips();
                for (TripComputerStore.TripRecord tr : trips) {
                    if (Math.abs(tr.startLat) > 0.001 || Math.abs(tr.startLon) > 0.001) {
                        gpx.append(String.format(Locale.US,
                                "    <trkpt lat=\"%.6f\" lon=\"%.6f\"><time>%s</time></trkpt>\n",
                                tr.startLat, tr.startLon, iso.format(new Date(tr.startTimeMs))));
                        pts++;
                    }
                    if (Math.abs(tr.endLat) > 0.001 || Math.abs(tr.endLon) > 0.001) {
                        gpx.append(String.format(Locale.US,
                                "    <trkpt lat=\"%.6f\" lon=\"%.6f\"><time>%s</time></trkpt>\n",
                                tr.endLat, tr.endLon, iso.format(new Date(tr.endTimeMs))));
                        pts++;
                    }
                }
                if (pts == 0) {
                    double[] best = resolveBestGps();
                    if (Math.abs(best[0]) > 0.001 || Math.abs(best[1]) > 0.001) {
                        gpx.append(String.format(Locale.US,
                                "    <trkpt lat=\"%.6f\" lon=\"%.6f\"><time>%s</time></trkpt>\n",
                                best[0], best[1], iso.format(new Date())));
                        pts++;
                    }
                }
            }

            gpx.append("  </trkseg></trk>\n</gpx>\n");
            if (pts == 0) return null;

            FileOutputStream fos = new FileOutputStream(out);
            fos.write(gpx.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
            fos.close();
            return out;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void appendLocalTrackerLog(JSONObject o) {
        try {
            File logFile = new File(store.getStorageDir(), "tracker_log.jsonl");
            if (logFile.exists() && logFile.length() > 512 * 1024) {
                // Keep log file compact (~512 KB max)
                logFile.delete();
            }
            JSONObject lite = new JSONObject(o.toString());
            lite.remove("photo");
            FileOutputStream fos = new FileOutputStream(logFile, true);
            fos.write((lite.toString() + "\n").getBytes(StandardCharsets.UTF_8));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {}
    }

    // ---- CAPTURE CAR CAMERA PHOTO (WITH SMART DVR FALLBACK) ----
    public void captureCarPhotoAndPublishAsync(final double lat, final double lon, final int speedKmh,
                                               final boolean alsoPublishOnline, final ActionCallback cb) {
        bg.execute(new Runnable() {
            @Override public void run() {
                TripComputerStore.VehicleProfile v = store.loadVehicle();
                File saved = captureCameraPhotoBlocking(v, lat, lon, speedKmh);
                if (saved != null) {
                    if (alsoPublishOnline) {
                        publishTelemetryBlocking(v, lat, lon, speedKmh, 0f, 0.0, 0L, saved);
                    }
                    generateTripsHtmlReportBlocking();
                    if (cb != null) {
                        cb.onDone(true, "Foto da câmera salva e anexada ao relatório: " + saved.getName(), saved);
                    }
                } else if (cb != null) {
                    cb.onDone(false, "Não foi possível capturar a foto agora.", null);
                }
            }
        });
    }

    public File captureCameraPhotoSync() {
        return captureCameraPhotoBlocking(store.loadVehicle(), 0.0, 0.0, 0);
    }

    @SuppressWarnings("deprecation")
    private File captureCameraPhotoBlocking(TripComputerStore.VehicleProfile v, double lat, double lon, int speedKmh) {
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        File outFile = new File(getPhotosDir(), "cam_" + ts + ".jpg");

        // 1. Try silent real head-unit camera capture via Camera API
        Camera cam = null;
        try {
            int count = Camera.getNumberOfCameras();
            if (count > 0) {
                cam = Camera.open(0);
                if (cam != null) {
                    SurfaceTexture dummyTex = new SurfaceTexture(11);
                    cam.setPreviewTexture(dummyTex);
                    Camera.Parameters params = cam.getParameters();
                    try { params.setJpegQuality(82); cam.setParameters(params); } catch (Exception ignored) {}
                    cam.startPreview();

                    final byte[][] jpegHolder = new byte[1][];
                    final CountDownLatch latch = new CountDownLatch(1);
                    cam.takePicture(null, null, new Camera.PictureCallback() {
                        @Override public void onPictureTaken(byte[] data, Camera camera) {
                            jpegHolder[0] = data;
                            latch.countDown();
                        }
                    });
                    latch.await(3500, TimeUnit.MILLISECONDS);
                    try { cam.stopPreview(); } catch (Exception ignored) {}
                    cam.release();
                    cam = null;

                    if (jpegHolder[0] != null && jpegHolder[0].length > 1000) {
                        Bitmap raw = BitmapFactory.decodeByteArray(jpegHolder[0], 0, jpegHolder[0].length);
                        if (raw != null) {
                            Bitmap stamped = stampTelemetryOnPhoto(raw, v, lat, lon, speedKmh);
                            raw.recycle();
                            saveBitmapJpeg(stamped, outFile, 84);
                            stamped.recycle();
                            return outFile;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            if (cam != null) {
                try { cam.release(); } catch (Exception ignored2) {}
            }
        }

        // 2. Fallback: copy & stamp latest photo from DVR / Camera folders on central!
        File latestDvr = findLatestExternalCameraPhoto();
        if (latestDvr != null) {
            try {
                Bitmap raw = BitmapFactory.decodeFile(latestDvr.getAbsolutePath());
                if (raw != null) {
                    Bitmap stamped = stampTelemetryOnPhoto(raw, v, lat, lon, speedKmh);
                    raw.recycle();
                    saveBitmapJpeg(stamped, outFile, 84);
                    stamped.recycle();
                    return outFile;
                }
            } catch (Exception ignored) {}
        }

        // 3. Final fallback (e.g. emulator/camera busy): clean telemetry snapshot card
        Bitmap card = renderTelemetrySnapshotCard(v, lat, lon, speedKmh);
        saveBitmapJpeg(card, outFile, 86);
        card.recycle();
        return outFile;
    }

    private File findLatestExternalCameraPhoto() {
        File ext = Environment.getExternalStorageDirectory();
        File[] dirs = new File[]{
                new File(ext, "RegisCar/dvr_photos"),
                new File(ext, "DCIM/Camera"),
                new File(ext, "DVR/photo")
        };
        File newest = null;
        for (File d : dirs) {
            if (!d.exists() || !d.isDirectory()) continue;
            File[] fs = d.listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                String n = f.getName().toLowerCase(Locale.US);
                if (f.isFile() && f.length() > 3000 && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png"))) {
                    if (newest == null || f.lastModified() > newest.lastModified()) newest = f;
                }
            }
        }
        return newest;
    }

    private Bitmap stampTelemetryOnPhoto(Bitmap src, TripComputerStore.VehicleProfile v, double lat, double lon, int speedKmh) {
        int maxW = 960;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w > maxW) {
            h = Math.round(h * (maxW / (float) w));
            w = maxW;
        }
        Bitmap out = Bitmap.createScaledBitmap(src, w, h, true);
        Canvas c = new Canvas(out);
        Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        bar.setColor(Color.argb(180, 7, 11, 17));
        c.drawRect(0, h - 42, w, h, bar);

        Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        txt.setColor(Color.WHITE);
        txt.setTextSize(17f);
        txt.setFakeBoldText(true);
        String label = "REGISCAR  •  " + (v != null ? (v.model + " " + v.plate).trim() : "Veículo")
                + "  •  " + nowBr()
                + "  •  " + speedKmh + " km/h"
                + (Math.abs(lat) > 0.001 ? String.format(Locale.US, "  •  %.5f, %.5f", lat, lon) : "");
        c.drawText(label, 12f, h - 14f, txt);
        return out;
    }

    private Bitmap renderTelemetrySnapshotCard(TripComputerStore.VehicleProfile v, double lat, double lon, int speedKmh) {
        int w = 640, h = 360;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.parseColor("#0B121D"));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#00D4FF"));
        p.setTextSize(26f);
        p.setFakeBoldText(true);
        c.drawText("REGISCAR • REGISTRO DE RASTREAMENTO", 28f, 56f, p);

        p.setColor(Color.WHITE);
        p.setTextSize(22f);
        String car = v != null ? (v.model + " " + v.year + "  [" + v.plate + "]") : "Veículo";
        c.drawText(car, 28f, 112f, p);

        p.setColor(Color.parseColor("#93A4BE"));
        p.setTextSize(18f);
        p.setFakeBoldText(false);
        c.drawText("Data / Hora: " + nowBr(), 28f, 160f, p);
        c.drawText("Velocidade GPS: " + speedKmh + " km/h", 28f, 196f, p);
        c.drawText(String.format(Locale.US, "Coordenadas: %.6f, %.6f", lat, lon), 28f, 232f, p);
        c.drawText("Odômetro: " + String.format(Locale.US, "%.1f km", v != null ? v.currentOdometerKm : 0.0), 28f, 268f, p);

        p.setColor(Color.parseColor("#2EE59D"));
        p.setTextSize(15f);
        c.drawText("Câmera física indisponível no momento — snapshot telemétrico salvo.", 28f, 322f, p);
        return bmp;
    }

    // ---- SEND TRACKING LINK / TRIP REPORT TO EMAIL & WHATSAPP ----
    public void sendLocationEmailAsync(final double lat, final double lon, final int speedKmh,
                                       final TripComputerStore.TripRecord tripOrNull,
                                       final ActionCallback cb) {
        bg.execute(new Runnable() {
            @Override public void run() {
                TripComputerStore.VehicleProfile v = store.loadVehicle();
                if (TextUtils.isEmpty(v.ownerEmail) || !v.ownerEmail.contains("@")) {
                    if (cb != null) cb.onDone(false, "Cadastre primeiro o seu E-mail no Cadastro do Veículo!", null);
                    return;
                }
                // Also push fresh position to live web tracker before emailing!
                if (Math.abs(lat) > 0.001 || Math.abs(lon) > 0.001) {
                    publishTelemetryBlocking(v, lat, lon, speedKmh, 0f,
                            tripOrNull != null ? tripOrNull.distanceKm : 0.0,
                            tripOrNull != null ? tripOrNull.durationSec : 0L,
                            (tripOrNull != null && !TextUtils.isEmpty(tripOrNull.photoPath)) ? new File(tripOrNull.photoPath) : null);
                }

                boolean ok = postTrackingEmail(v, lat, lon, speedKmh, tripOrNull);
                if (cb != null) {
                    cb.onDone(ok, ok
                            ? "Link do Rastreador e coordenadas enviados para " + v.ownerEmail + "!"
                            : "Falha ao enviar e-mail (verifique Wi-Fi/4G na central).", null);
                }
            }
        });
    }

    private boolean postTrackingEmail(TripComputerStore.VehicleProfile v, double lat, double lon,
                                      int speedKmh, TripComputerStore.TripRecord trip) {
        HttpURLConnection conn = null;
        try {
            String trackerUrl = getWebTrackerUrl(v);
            String mapsUrl = (Math.abs(lat) > 0.001 || Math.abs(lon) > 0.001)
                    ? String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", lat, lon)
                    : "Aguardando GPS";

            JSONObject body = new JSONObject();
            String carLbl = (v.model + " " + v.year + (TextUtils.isEmpty(v.plate) ? "" : " (" + v.plate + ")")).trim();
            body.put("_subject", trip != null
                    ? "[REGISCAR Trajeto] " + carLbl + " • " + String.format(new Locale("pt", "BR"), "%.2f km", trip.distanceKm)
                    : "[REGISCAR Rastreador] Localização de " + carLbl);
            body.put("Veiculo", carLbl);
            body.put("Data_Hora", nowBr());
            body.put("Rastreador_Ao_Vivo_Navegador", trackerUrl);
            body.put("Mapa_Google_Maps", mapsUrl);
            body.put("Velocidade_Atual", speedKmh + " km/h");
            body.put("Odometro", String.format(Locale.US, "%.1f km", v.currentOdometerKm));
            if (trip != null) {
                body.put("Trajeto_Distancia", String.format(new Locale("pt", "BR"), "%.2f km", trip.distanceKm));
                body.put("Trajeto_Tempo", TripComputerStore.formatDuration(trip.durationSec));
                body.put("Velocidade_Media_Max", String.format(Locale.US, "%.0f / %.0f km/h", trip.avgSpeedKmh, trip.maxSpeedKmh));
            }
            body.put("_captcha", "false");
            body.put("_template", "table");

            URL url = new URL("https://formsubmit.co/ajax/" + v.ownerEmail.trim());
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Origin", "https://regisba-ops.github.io");
            conn.setRequestProperty("Referer", "https://regisba-ops.github.io/regiscar-launcher/");

            OutputStream os = conn.getOutputStream();
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();
            int code = conn.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public String buildWhatsAppTrackingUrl(TripComputerStore.VehicleProfile v, double lat, double lon, int speedKmh) {
        String digits = (v != null && v.ownerWhatsApp != null) ? v.ownerWhatsApp.replaceAll("[^0-9]", "") : "";
        if (digits.length() == 10 || digits.length() == 11) digits = "55" + digits;
        String carLbl = v != null ? (v.model + " " + v.year + (TextUtils.isEmpty(v.plate) ? "" : " (" + v.plate + ")")).trim() : "Meu Carro";
        String trackerUrl = getWebTrackerUrl(v);
        StringBuilder msg = new StringBuilder();
        msg.append("REGISCAR Rastreador — ").append(carLbl).append("\n");
        msg.append("Acompanhe ao vivo no navegador:\n").append(trackerUrl).append("\n");
        if (Math.abs(lat) > 0.001 || Math.abs(lon) > 0.001) {
            msg.append(String.format(Locale.US, "Google Maps: https://maps.google.com/?q=%.6f,%.6f\n", lat, lon));
        }
        msg.append("Velocidade: ").append(speedKmh).append(" km/h • ").append(nowBr());
        try {
            String enc = URLEncoder.encode(msg.toString(), "UTF-8");
            return digits.isEmpty() ? ("https://wa.me/?text=" + enc) : ("https://wa.me/" + digits + "?text=" + enc);
        } catch (Exception e) {
            return trackerUrl;
        }
    }

    // ---- RICH HTML TRIP REPORT WITH EMBEDDED CAMERA PHOTOS ----
    public File generateTripsHtmlReportBlocking() {
        File out = new File(store.getStorageDir(), "relatorio_trajetos.html");
        try {
            TripComputerStore.VehicleProfile v = store.loadVehicle();
            TripComputerStore.ConsumptionSummary sum = store.computeSummary();
            List<TripComputerStore.TripRecord> trips = store.loadTrips();
            List<File> photos = listSavedTrackerPhotos();
            Locale br = new Locale("pt", "BR");
            SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy HH:mm", br);

            StringBuilder html = new StringBuilder();
            html.append("<!DOCTYPE html><html lang='pt-BR'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width,initial-scale=1'>")
                .append("<title>REGISCAR — Relatório de Trajetos &amp; Fotos</title>")
                .append("<style>body{font-family:sans-serif;background:#090F18;color:#F0F4FA;margin:0;padding:18px;}")
                .append(".wrap{max-width:920px;margin:0 auto;}.card{background:#121B29;border:1px solid #22324A;border-radius:14px;padding:16px;margin-bottom:16px;}")
                .append("h1{color:#00D4FF;margin:0 0 4px;}h2{color:#2EE59D;font-size:1.1rem;margin:0 0 10px;}")
                .append(".kpis{display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:10px;margin-top:12px;}")
                .append(".kpi{background:#0B121D;border:1px solid #22324A;border-radius:10px;padding:10px;}.kpi strong{display:block;font-size:1.3rem;color:#00D4FF;}")
                .append("table{width:100%;border-collapse:collapse;font-size:0.9rem;}th,td{padding:8px;border-bottom:1px solid #22324A;text-align:left;}")
                .append("th{color:#93A4BE;}a{color:#00D4FF;}.photos{display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:12px;}")
                .append(".photos img{width:100%;border-radius:10px;border:1px solid #22324A;}.btn{display:inline-block;padding:10px 16px;background:#00D4FF;color:#06101A;border-radius:10px;font-weight:700;text-decoration:none;margin-right:8px;}")
                .append("@media print{body{background:#fff;color:#111;}.card,.kpi{background:#fff;border-color:#ccc;}}</style></head><body><div class='wrap'>");

            html.append("<div class='card'><h1>REGISCAR — Relatório de Trajetos &amp; Câmeras</h1>")
                .append("<div><strong>").append(esc(v.model + " " + v.year)).append("</strong>")
                .append(TextUtils.isEmpty(v.plate) ? "" : " • Placa: <strong>" + esc(v.plate) + "</strong>")
                .append(" • Gerado em ").append(nowBr()).append("</div>")
                .append("<div style='margin-top:12px;'>")
                .append("<a class='btn' href='").append(getWebTrackerUrl(v)).append("' target='_blank'>📍 Rastreador Ao Vivo</a>")
                .append("<a class='btn' style='background:#2EE59D;' href='javascript:window.print()'>🖨 Imprimir / Salvar PDF</a></div>")
                .append("<div class='kpis'>")
                .append("<div class='kpi'><span>Odômetro</span><strong>").append(String.format(br, "%.1f km", v.currentOdometerKm)).append("</strong></div>")
                .append("<div class='kpi'><span>Trajetos</span><strong>").append(trips.size()).append("</strong></div>")
                .append("<div class='kpi'><span>Total Rodado</span><strong>").append(String.format(br, "%.1f km", sum.totalTripKm)).append("</strong></div>")
                .append("<div class='kpi'><span>Média Geral</span><strong>").append(sum.avgKmPerLAll > 0 ? String.format(br, "%.1f km/L", sum.avgKmPerLAll) : "—").append("</strong></div>")
                .append("</div></div>");

            html.append("<div class='card'><h2>Histórico de Trajetos Percorridos</h2>");
            if (trips.isEmpty()) {
                html.append("<p style='color:#93A4BE'>Nenhum trajeto finalizado ainda.</p>");
            } else {
                html.append("<table><tr><th>Início</th><th>Distância</th><th>Tempo</th><th>Vel. Méd / Máx</th><th>Mapa</th></tr>");
                for (int i = trips.size() - 1; i >= Math.max(0, trips.size() - 50); i--) {
                    TripComputerStore.TripRecord t = trips.get(i);
                    html.append("<tr><td>").append(df.format(new Date(t.startTimeMs))).append("</td>")
                        .append("<td><strong>").append(String.format(br, "%.2f km", t.distanceKm)).append("</strong></td>")
                        .append("<td>").append(TripComputerStore.formatDuration(t.durationSec)).append("</td>")
                        .append("<td>").append(String.format(Locale.US, "%.0f / %.0f km/h", t.avgSpeedKmh, t.maxSpeedKmh)).append("</td><td>");
                    if (Math.abs(t.endLat) > 0.001 || Math.abs(t.endLon) > 0.001) {
                        html.append("<a target='_blank' href='").append(String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", t.endLat, t.endLon)).append("'>Ver Destino</a>");
                    } else {
                        html.append("—");
                    }
                    html.append("</td></tr>");
                }
                html.append("</table>");
            }
            html.append("</div>");

            html.append("<div class='card'><h2>Fotos Capturadas pelas Câmeras do Carro (").append(photos.size()).append(")</h2>");
            if (photos.isEmpty()) {
                html.append("<p style='color:#93A4BE'>Nenhuma foto capturada ainda. Toque em \"Tirar Foto Câmera\" na central!</p>");
            } else {
                html.append("<div class='photos'>");
                int maxPhotos = Math.min(12, photos.size());
                for (int i = 0; i < maxPhotos; i++) {
                    File pf = photos.get(i);
                    String b64 = encodeCompactJpegBase64(pf, 540, 74);
                    if (b64 != null) {
                        html.append("<div><img src='data:image/jpeg;base64,").append(b64).append("' alt='Foto'/>")
                            .append("<div style='font-size:0.78rem;color:#93A4BE;margin-top:4px;'>")
                            .append(esc(pf.getName())).append(" • ").append(df.format(new Date(pf.lastModified()))).append("</div></div>");
                    }
                }
                html.append("</div>");
            }
            html.append("</div></div></body></html>");

            FileOutputStream fos = new FileOutputStream(out);
            fos.write(html.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
            fos.close();
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static String encodeCompactJpegBase64(File f, int maxDim, int quality) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
            int sample = 1;
            while ((opts.outWidth / sample) > maxDim * 2) sample *= 2;
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
            if (bmp == null) return null;
            int w = bmp.getWidth(), h = bmp.getHeight();
            if (w > maxDim) {
                int nh = Math.round(h * (maxDim / (float) w));
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, maxDim, nh, true);
                bmp.recycle();
                bmp = scaled;
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos);
            bmp.recycle();
            return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    private static void saveBitmapJpeg(Bitmap bmp, File out, int quality) {
        try {
            FileOutputStream fos = new FileOutputStream(out);
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, fos);
            fos.flush();
            fos.close();
        } catch (Exception ignored) {}
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String nowBr() {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", new Locale("pt", "BR")).format(new Date());
    }
}
