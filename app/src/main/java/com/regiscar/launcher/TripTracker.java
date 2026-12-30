package com.regiscar.launcher;

import android.location.Location;

import java.util.ArrayList;
import java.util.List;

public class TripTracker {
    public interface Listener {
        void onTripStarted(TripComputerStore.TripRecord previousTrip);
        void onTripUpdated(double distanceKm, long durationSec, boolean active);
        void onTripFinished(TripComputerStore.TripRecord savedTrip);
    }

    private final TripComputerStore store;
    private Listener listener;

    private boolean active = false;
    private long startTimeMs = 0L;
    private long lastMoveTimeMs = 0L;
    private double distanceMeters = 0.0;
    private double maxSpeedKmh = 0.0;
    private double startLat = 0.0;
    private double startLon = 0.0;
    private String currentTripPhotoPath = "";
    private Location lastLoc = null;
    private int moveTicks = 0;
    private final List<double[]> routeSamples = new ArrayList<double[]>();
    private double lastSampleLat = Double.NaN;
    private double lastSampleLon = Double.NaN;
    private long lastSampleMs = 0L;

    private static final long AUTO_END_IDLE_MS = 3 * 60 * 1000L; // 3 minutes stopped ends trip

    public TripTracker(TripComputerStore store) {
        this.store = store;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public boolean isActive() {
        return active;
    }

    public double getCurrentDistanceKm() {
        return distanceMeters / 1000.0;
    }

    public long getCurrentDurationSec() {
        if (!active || startTimeMs <= 0) return 0;
        return Math.max(0, (System.currentTimeMillis() - startTimeMs) / 1000L);
    }

    public void onLocation(Location loc) {
        if (loc == null) return;
        if (loc.hasAccuracy() && loc.getAccuracy() > 60f) return; // ignore wild GPS jumps

        long now = System.currentTimeMillis();
        double speedKmh = loc.hasSpeed() ? (loc.getSpeed() * 3.6) : 0.0;
        if (speedKmh < 2.0) speedKmh = 0.0;

        if (!active) {
            if (speedKmh >= 5.0) {
                moveTicks++;
                if (moveTicks >= 2) {
                    startTripInternal(loc, speedKmh);
                }
            } else {
                moveTicks = 0;
            }
            lastLoc = loc;
            return;
        }

        // Trip is active: accumulate real distance
        if (lastLoc != null) {
            float d = lastLoc.distanceTo(loc);
            // Filter GPS jitter while stopped and absurd teleports (>250m/s)
            if (d >= 5.0f && d < 250.0f && (speedKmh >= 3.0 || d >= 15.0f)) {
                distanceMeters += d;
                lastMoveTimeMs = now;
            }
        }
        if (speedKmh > maxSpeedKmh) maxSpeedKmh = speedKmh;
        if (speedKmh >= 3.0) lastMoveTimeMs = now;
        recordRouteSampleIfNeeded(loc.getLatitude(), loc.getLongitude(), now);
        lastLoc = loc;

        if (listener != null) {
            listener.onTripUpdated(getCurrentDistanceKm(), getCurrentDurationSec(), true);
        }

        // Auto-finish trip after 3 minutes stationary if meaningful distance was covered
        if (lastMoveTimeMs > 0 && (now - lastMoveTimeMs) > AUTO_END_IDLE_MS && distanceMeters >= 100.0) {
            finishCurrentTrip();
        }
    }

    public void startManualTrip() {
        if (active) return;
        startTripInternal(lastLoc, 0.0);
    }

    public void setCurrentTripPhotoPath(String path) {
        if (path != null && !path.isEmpty()) {
            this.currentTripPhotoPath = path;
        }
    }

    private void startTripInternal(Location initialLoc, double initialSpeedKmh) {
        TripComputerStore.TripRecord prev = store.getLastTrip();
        active = true;
        startTimeMs = System.currentTimeMillis();
        lastMoveTimeMs = startTimeMs;
        distanceMeters = 0.0;
        maxSpeedKmh = initialSpeedKmh;
        currentTripPhotoPath = "";
        routeSamples.clear();
        lastSampleLat = Double.NaN;
        lastSampleLon = Double.NaN;
        lastSampleMs = 0L;
        if (initialLoc != null) {
            startLat = initialLoc.getLatitude();
            startLon = initialLoc.getLongitude();
            recordRouteSampleIfNeeded(startLat, startLon, startTimeMs);
        } else {
            startLat = 0.0;
            startLon = 0.0;
        }
        lastLoc = initialLoc;
        moveTicks = 0;

        if (listener != null) {
            listener.onTripStarted(prev);
            listener.onTripUpdated(0.0, 0L, true);
        }
    }

    public void finishCurrentTrip() {
        if (!active) return;
        long endMs = System.currentTimeMillis();
        long durSec = Math.max(1L, (endMs - startTimeMs) / 1000L);
        double distKm = Math.round((distanceMeters / 1000.0) * 100.0) / 100.0;
        active = false;

        if (distKm >= 0.05 || durSec >= 10) {
            TripComputerStore.TripRecord rec = new TripComputerStore.TripRecord();
            rec.startTimeMs = startTimeMs;
            rec.endTimeMs = endMs;
            rec.distanceKm = distKm;
            rec.durationSec = durSec;
            rec.avgSpeedKmh = durSec > 0 ? (distKm / (durSec / 3600.0)) : 0.0;
            rec.maxSpeedKmh = maxSpeedKmh;
            rec.startLat = startLat;
            rec.startLon = startLon;
            if (lastLoc != null) {
                rec.endLat = lastLoc.getLatitude();
                rec.endLon = lastLoc.getLongitude();
                recordRouteSampleIfNeeded(rec.endLat, rec.endLon, endMs);
            }
            rec.routePoints = downsampleRoute(routeSamples, 120);
            rec.photoPath = currentTripPhotoPath;
            store.addTrip(rec);
            if (listener != null) {
                listener.onTripFinished(rec);
            }
        }
        distanceMeters = 0.0;
        startTimeMs = 0L;
        routeSamples.clear();
        if (listener != null) {
            listener.onTripUpdated(0.0, 0L, false);
        }
    }

    private void recordRouteSampleIfNeeded(double lat, double lon, long nowMs) {
        if (Math.abs(lat) < 0.0001 && Math.abs(lon) < 0.0001) return;
        if (routeSamples.isEmpty() || Double.isNaN(lastSampleLat)) {
            routeSamples.add(new double[]{lat, lon});
            lastSampleLat = lat;
            lastSampleLon = lon;
            lastSampleMs = nowMs;
            return;
        }
        double distM = RadarManager.haversineMeters(lastSampleLat, lastSampleLon, lat, lon);
        long dtMs = nowMs - lastSampleMs;
        if (distM >= 30.0 || (dtMs >= 8000L && distM >= 12.0)) {
            routeSamples.add(new double[]{lat, lon});
            lastSampleLat = lat;
            lastSampleLon = lon;
            lastSampleMs = nowMs;
            // Prevent unbounded RAM growth on very long highway drives
            if (routeSamples.size() > 600) {
                List<double[]> compact = downsampleRoute(routeSamples, 250);
                routeSamples.clear();
                routeSamples.addAll(compact);
            }
        }
    }

    private static List<double[]> downsampleRoute(List<double[]> pts, int maxPts) {
        List<double[]> out = new ArrayList<double[]>();
        if (pts == null || pts.isEmpty()) return out;
        if (pts.size() <= maxPts) {
            out.addAll(pts);
            return out;
        }
        double step = (pts.size() - 1) / (double) (maxPts - 1);
        for (int i = 0; i < maxPts - 1; i++) {
            int idx = (int) Math.round(i * step);
            if (idx < pts.size()) out.add(pts.get(idx));
        }
        out.add(pts.get(pts.size() - 1));
        return out;
    }
}
