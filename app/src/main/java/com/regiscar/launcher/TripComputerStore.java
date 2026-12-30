package com.regiscar.launcher;

import android.content.Context;
import android.os.Environment;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class TripComputerStore {

    public static class VehicleProfile {
        public String model = "Honda Fit";
        public String year = "2007";
        public String plate = "";
        public String defaultFuel = "Gasolina"; // Gasolina, Etanol, Diesel, Flex
        public double tankCapacityL = 42.0;
        public double lastFuelPrice = 5.99;
        public double currentOdometerKm = 0.0;

        // Zero-server Vehicle Tracking & Reports fields
        public String ownerEmail = "";
        public String ownerWhatsApp = "";
        public String trackerCode = "";
        public boolean trackerEnabled = false;
        public boolean trackerAutoEmailTrip = false;
        public boolean trackerAutoPhoto = false;
        public int trackerIntervalSec = 30;
        public String trackerFirebaseUrl = "";
        public boolean trackerSmartParkThrottle = true;
    }

    public static String generateRandomTrackerCode() {
        String chars = "abcdefghjkmnpqrstuvwxyz23456789";
        java.security.SecureRandom sr = new java.security.SecureRandom();
        StringBuilder sb = new StringBuilder("rc");
        for (int i = 0; i < 12; i++) {
            sb.append(chars.charAt(sr.nextInt(chars.length())));
        }
        return sb.toString();
    }

    public static class FuelEntry {
        public long id;
        public long timestampMs;
        public String dateStr;
        public String fuelType; // Gasolina, Etanol, Diesel
        public double pricePerLiter;
        public double liters;
        public double totalCost;
        public double odometerKm;
        public boolean fullTank;
        public double computedKmPerL; // >0 if computed from previous odometer
    }

    public static class TripRecord {
        public long id;
        public long startTimeMs;
        public long endTimeMs;
        public double distanceKm;
        public long durationSec;
        public double avgSpeedKmh;
        public double maxSpeedKmh;
        public double odometerEndKm;
        public double startLat;
        public double startLon;
        public double endLat;
        public double endLon;
        public String photoPath = "";
        public List<double[]> routePoints = new ArrayList<double[]>();
    }

    public static class ConsumptionSummary {
        public double avgKmPerLAll = 0;
        public double avgKmPerLGasolina = 0;
        public double avgKmPerLEtanol = 0;
        public double avgKmPerLDiesel = 0;
        public double costPerKm = 0;
        public double totalSpent = 0;
        public double totalLiters = 0;
        public double totalTripKm = 0;
        public long totalTripSec = 0;
        public double estimatedRangeKm = 0;
        public int fuelCount = 0;
        public int tripCount = 0;
    }

    public static class MaintenanceItem {
        public static final int STATUS_OK = 0;
        public static final int STATUS_DUE_SOON = 1;
        public static final int STATUS_OVERDUE = 2;

        public long id;
        public String title = "";
        public String category = "Motor"; // Motor, Freios, Pneus, Documentos, Geral
        public double lastKm = 0;
        public double intervalKm = 0;
        public double nextDueKm = 0;
        public long lastDateMs = 0;
        public int intervalMonths = 0;
        public long nextDueDateMs = 0;
        public double lastCost = 0;
        public String notes = "";
    }

    public static class MaintenanceAlertSummary {
        public int overdueCount = 0;
        public int dueSoonCount = 0;
        public int totalCount = 0;
        public double totalSpent = 0;
        public String mostUrgentTitle = "";
    }

    private final Context ctx;

    public TripComputerStore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public File getStorageDir() {
        try {
            File ext = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            if (ext.exists() || ext.mkdirs()) {
                if (ext.canWrite()) return ext;
            }
        } catch (Exception ignored) {
        }
        File internal = new File(ctx.getFilesDir(), "RegisCar");
        if (!internal.exists()) internal.mkdirs();
        return internal;
    }

    private File getVehicleFile() { return new File(getStorageDir(), "veiculo.json"); }
    private File getFuelFile() { return new File(getStorageDir(), "abastecimentos.json"); }
    private File getTripsFile() { return new File(getStorageDir(), "trajetos.json"); }
    private File getMaintenanceFile() { return new File(getStorageDir(), "manutencoes.json"); }

    // --- VEHICLE PROFILE ---
    public VehicleProfile loadVehicle() {
        VehicleProfile v = new VehicleProfile();
        String raw = readText(getVehicleFile());
        if (TextUtils.isEmpty(raw)) {
            v.trackerCode = generateRandomTrackerCode();
            saveVehicle(v);
            return v;
        }
        try {
            JSONObject o = new JSONObject(raw);
            v.model = o.optString("model", v.model);
            v.year = o.optString("year", v.year);
            v.plate = o.optString("plate", "");
            v.defaultFuel = o.optString("defaultFuel", v.defaultFuel);
            v.tankCapacityL = o.optDouble("tankCapacityL", v.tankCapacityL);
            v.lastFuelPrice = o.optDouble("lastFuelPrice", v.lastFuelPrice);
            v.currentOdometerKm = o.optDouble("currentOdometerKm", 0.0);
            v.ownerEmail = o.optString("ownerEmail", "");
            v.ownerWhatsApp = o.optString("ownerWhatsApp", "");
            v.trackerCode = o.optString("trackerCode", "");
            v.trackerEnabled = o.optBoolean("trackerEnabled", false);
            v.trackerAutoEmailTrip = o.optBoolean("trackerAutoEmailTrip", false);
            v.trackerAutoPhoto = o.optBoolean("trackerAutoPhoto", false);
            v.trackerIntervalSec = o.optInt("trackerIntervalSec", 30);
            v.trackerFirebaseUrl = o.optString("trackerFirebaseUrl", "");
            v.trackerSmartParkThrottle = o.optBoolean("trackerSmartParkThrottle", true);
        } catch (Exception ignored) {
        }
        if (TextUtils.isEmpty(v.trackerCode)) {
            v.trackerCode = generateRandomTrackerCode();
            saveVehicle(v);
        }
        return v;
    }

    public void saveVehicle(VehicleProfile v) {
        try {
            if (TextUtils.isEmpty(v.trackerCode)) {
                v.trackerCode = generateRandomTrackerCode();
            }
            JSONObject o = new JSONObject();
            o.put("model", v.model);
            o.put("year", v.year);
            o.put("plate", v.plate);
            o.put("defaultFuel", v.defaultFuel);
            o.put("tankCapacityL", v.tankCapacityL);
            o.put("lastFuelPrice", v.lastFuelPrice);
            o.put("currentOdometerKm", v.currentOdometerKm);
            o.put("ownerEmail", v.ownerEmail == null ? "" : v.ownerEmail);
            o.put("ownerWhatsApp", v.ownerWhatsApp == null ? "" : v.ownerWhatsApp);
            o.put("trackerCode", v.trackerCode);
            o.put("trackerEnabled", v.trackerEnabled);
            o.put("trackerAutoEmailTrip", v.trackerAutoEmailTrip);
            o.put("trackerAutoPhoto", v.trackerAutoPhoto);
            o.put("trackerIntervalSec", v.trackerIntervalSec);
            o.put("trackerFirebaseUrl", v.trackerFirebaseUrl == null ? "" : v.trackerFirebaseUrl.trim());
            o.put("trackerSmartParkThrottle", v.trackerSmartParkThrottle);
            writeText(getVehicleFile(), o.toString(2));
        } catch (Exception ignored) {
        }
    }

    public void addDistanceToOdometer(double deltaKm) {
        if (deltaKm <= 0) return;
        VehicleProfile v = loadVehicle();
        v.currentOdometerKm = Math.round((v.currentOdometerKm + deltaKm) * 10.0) / 10.0;
        saveVehicle(v);
    }

    // --- FUEL ENTRIES ---
    public List<FuelEntry> loadFuelEntries() {
        List<FuelEntry> list = new ArrayList<>();
        String raw = readText(getFuelFile());
        if (TextUtils.isEmpty(raw)) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                FuelEntry e = new FuelEntry();
                e.id = o.optLong("id", i + 1);
                e.timestampMs = o.optLong("timestampMs", 0);
                e.dateStr = o.optString("dateStr", "");
                e.fuelType = o.optString("fuelType", "Gasolina");
                e.pricePerLiter = o.optDouble("pricePerLiter", 0);
                e.liters = o.optDouble("liters", 0);
                e.totalCost = o.optDouble("totalCost", 0);
                e.odometerKm = o.optDouble("odometerKm", 0);
                e.fullTank = o.optBoolean("fullTank", true);
                e.computedKmPerL = o.optDouble("computedKmPerL", 0);
                list.add(e);
            }
        } catch (Exception ignored) {
        }
        recomputeFuelAverages(list);
        return list;
    }

    public void addFuelEntry(FuelEntry entry) {
        List<FuelEntry> list = loadFuelEntries();
        if (entry.id <= 0) entry.id = System.currentTimeMillis();
        if (entry.timestampMs <= 0) entry.timestampMs = System.currentTimeMillis();
        if (TextUtils.isEmpty(entry.dateStr)) {
            entry.dateStr = new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("pt", "BR")).format(new Date(entry.timestampMs));
        }
        list.add(entry);
        recomputeFuelAverages(list);
        saveFuelEntries(list);

        // Update vehicle odometer & latest fuel price automatically
        VehicleProfile v = loadVehicle();
        if (entry.odometerKm > v.currentOdometerKm) {
            v.currentOdometerKm = entry.odometerKm;
        }
        if (entry.pricePerLiter > 0) {
            v.lastFuelPrice = entry.pricePerLiter;
        }
        saveVehicle(v);
    }

    public void deleteFuelEntry(long id) {
        List<FuelEntry> list = loadFuelEntries();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id == id) list.remove(i);
        }
        recomputeFuelAverages(list);
        saveFuelEntries(list);
    }

    private void recomputeFuelAverages(List<FuelEntry> list) {
        for (int i = 0; i < list.size(); i++) {
            FuelEntry cur = list.get(i);
            cur.computedKmPerL = 0;
            if (i > 0 && cur.liters > 0.1 && cur.odometerKm > 0) {
                FuelEntry prev = list.get(i - 1);
                if (prev.odometerKm > 0 && cur.odometerKm > prev.odometerKm) {
                    double delta = cur.odometerKm - prev.odometerKm;
                    double kml = delta / cur.liters;
                    if (kml > 1.0 && kml < 45.0) {
                        cur.computedKmPerL = kml;
                    }
                }
            }
        }
    }

    private void saveFuelEntries(List<FuelEntry> list) {
        try {
            JSONArray arr = new JSONArray();
            for (FuelEntry e : list) {
                JSONObject o = new JSONObject();
                o.put("id", e.id);
                o.put("timestampMs", e.timestampMs);
                o.put("dateStr", e.dateStr);
                o.put("fuelType", e.fuelType);
                o.put("pricePerLiter", e.pricePerLiter);
                o.put("liters", e.liters);
                o.put("totalCost", e.totalCost);
                o.put("odometerKm", e.odometerKm);
                o.put("fullTank", e.fullTank);
                o.put("computedKmPerL", e.computedKmPerL);
                arr.put(o);
            }
            writeText(getFuelFile(), arr.toString(2));
        } catch (Exception ignored) {
        }
    }

    // --- TRIPS ---
    public List<TripRecord> loadTrips() {
        List<TripRecord> list = new ArrayList<>();
        String raw = readText(getTripsFile());
        if (TextUtils.isEmpty(raw)) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                TripRecord t = new TripRecord();
                t.id = o.optLong("id", i + 1);
                t.startTimeMs = o.optLong("startTimeMs", 0);
                t.endTimeMs = o.optLong("endTimeMs", 0);
                t.distanceKm = o.optDouble("distanceKm", 0);
                t.durationSec = o.optLong("durationSec", 0);
                t.avgSpeedKmh = o.optDouble("avgSpeedKmh", 0);
                t.maxSpeedKmh = o.optDouble("maxSpeedKmh", 0);
                t.odometerEndKm = o.optDouble("odometerEndKm", 0);
                t.startLat = o.optDouble("startLat", 0);
                t.startLon = o.optDouble("startLon", 0);
                t.endLat = o.optDouble("endLat", 0);
                t.endLon = o.optDouble("endLon", 0);
                t.photoPath = o.optString("photoPath", "");
                JSONArray pArr = o.optJSONArray("path");
                if (pArr != null) {
                    for (int j = 0; j < pArr.length(); j++) {
                        JSONArray pt = pArr.optJSONArray(j);
                        if (pt != null && pt.length() >= 2) {
                            double plat = pt.optDouble(0, Double.NaN);
                            double plon = pt.optDouble(1, Double.NaN);
                            if (!Double.isNaN(plat) && !Double.isNaN(plon)) {
                                t.routePoints.add(new double[]{plat, plon});
                            }
                        }
                    }
                }
                list.add(t);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public void addTrip(TripRecord trip) {
        List<TripRecord> list = loadTrips();
        if (trip.id <= 0) trip.id = System.currentTimeMillis();
        VehicleProfile v = loadVehicle();
        if (trip.distanceKm > 0) {
            v.currentOdometerKm = Math.round((v.currentOdometerKm + trip.distanceKm) * 10.0) / 10.0;
            saveVehicle(v);
        }
        trip.odometerEndKm = v.currentOdometerKm;
        list.add(trip);
        // Keep last 500 trips
        while (list.size() > 500) list.remove(0);
        saveTrips(list);
    }

    public TripRecord getLastTrip() {
        List<TripRecord> list = loadTrips();
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    private void saveTrips(List<TripRecord> list) {
        try {
            JSONArray arr = new JSONArray();
            for (TripRecord t : list) {
                JSONObject o = new JSONObject();
                o.put("id", t.id);
                o.put("startTimeMs", t.startTimeMs);
                o.put("endTimeMs", t.endTimeMs);
                o.put("distanceKm", t.distanceKm);
                o.put("durationSec", t.durationSec);
                o.put("avgSpeedKmh", t.avgSpeedKmh);
                o.put("maxSpeedKmh", t.maxSpeedKmh);
                o.put("odometerEndKm", t.odometerEndKm);
                o.put("startLat", t.startLat);
                o.put("startLon", t.startLon);
                o.put("endLat", t.endLat);
                o.put("endLon", t.endLon);
                o.put("photoPath", t.photoPath == null ? "" : t.photoPath);
                if (t.routePoints != null && !t.routePoints.isEmpty()) {
                    JSONArray pArr = new JSONArray();
                    for (double[] pt : t.routePoints) {
                        if (pt != null && pt.length >= 2) {
                            JSONArray pair = new JSONArray();
                            pair.put(Math.round(pt[0] * 100000.0) / 100000.0);
                            pair.put(Math.round(pt[1] * 100000.0) / 100000.0);
                            pArr.put(pair);
                        }
                    }
                    o.put("path", pArr);
                }
                arr.put(o);
            }
            writeText(getTripsFile(), arr.toString(2));
        } catch (Exception ignored) {
        }
    }

    // --- PREVENTIVE MAINTENANCE ---
    public List<MaintenanceItem> loadMaintenanceItems() {
        List<MaintenanceItem> list = new ArrayList<MaintenanceItem>();
        String raw = readText(getMaintenanceFile());
        if (TextUtils.isEmpty(raw)) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                MaintenanceItem m = new MaintenanceItem();
                m.id = o.optLong("id", i + 1);
                m.title = o.optString("title", "");
                m.category = o.optString("category", "Geral");
                m.lastKm = o.optDouble("lastKm", 0);
                m.intervalKm = o.optDouble("intervalKm", 0);
                m.nextDueKm = o.optDouble("nextDueKm", 0);
                m.lastDateMs = o.optLong("lastDateMs", 0);
                m.intervalMonths = o.optInt("intervalMonths", 0);
                m.nextDueDateMs = o.optLong("nextDueDateMs", 0);
                m.lastCost = o.optDouble("lastCost", 0);
                m.notes = o.optString("notes", "");
                list.add(m);
            }
        } catch (Exception ignored) {
        }
        final double odo = loadVehicle().currentOdometerKm;
        Collections.sort(list, new Comparator<MaintenanceItem>() {
            @Override
            public int compare(MaintenanceItem a, MaintenanceItem b) {
                int sa = computeMaintenanceStatus(a, odo);
                int sb = computeMaintenanceStatus(b, odo);
                if (sa != sb) return sb - sa; // OVERDUE (2) -> DUE_SOON (1) -> OK (0)
                return a.title.compareToIgnoreCase(b.title);
            }
        });
        return list;
    }

    public void saveMaintenanceItem(MaintenanceItem item) {
        List<MaintenanceItem> list = loadMaintenanceItems();
        if (item.id <= 0) item.id = System.currentTimeMillis();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == item.id) {
                list.set(i, item);
                replaced = true;
                break;
            }
        }
        if (!replaced) list.add(item);
        writeMaintenanceItems(list);
    }

    public void deleteMaintenanceItem(long id) {
        List<MaintenanceItem> list = loadMaintenanceItems();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id == id) list.remove(i);
        }
        writeMaintenanceItems(list);
    }

    public void markMaintenanceDoneToday(long id, double costPaid) {
        List<MaintenanceItem> list = loadMaintenanceItems();
        double odo = loadVehicle().currentOdometerKm;
        long now = System.currentTimeMillis();
        for (MaintenanceItem m : list) {
            if (m.id == id) {
                m.lastKm = odo;
                m.lastDateMs = now;
                if (m.intervalKm > 0) m.nextDueKm = odo + m.intervalKm;
                if (m.intervalMonths > 0) m.nextDueDateMs = addMonths(now, m.intervalMonths);
                if (costPaid > 0) m.lastCost = costPaid;
                break;
            }
        }
        writeMaintenanceItems(list);
    }

    public void seedDefaultMaintenanceChecklist() {
        double odo = loadVehicle().currentOdometerKm;
        long now = System.currentTimeMillis();
        long baseId = System.currentTimeMillis();
        Object[][] defs = new Object[][]{
                {"Troca de Óleo do Motor + Filtro", "Motor", 10000.0, 6, "Óleo sintético recomendado pelo fabricante"},
                {"Filtro de Ar & Filtro de Cabine", "Motor", 10000.0, 12, "Melhora consumo e ar-condicionado"},
                {"Rodízio, Alinhamento & Balanceamento", "Pneus", 10000.0, 6, "Prolonga vida útil dos pneus"},
                {"Revisão de Pastilhas e Fluido de Freio", "Freios", 25000.0, 12, "Verificação de segurança"},
                {"IPVA / Licenciamento Anual", "Documentos", 0.0, 12, "Documentação obrigatória anual"}
        };
        List<MaintenanceItem> list = loadMaintenanceItems();
        for (int i = 0; i < defs.length; i++) {
            MaintenanceItem m = new MaintenanceItem();
            m.id = baseId + i;
            m.title = (String) defs[i][0];
            m.category = (String) defs[i][1];
            m.intervalKm = (Double) defs[i][2];
            m.intervalMonths = (Integer) defs[i][3];
            m.notes = (String) defs[i][4];
            m.lastKm = odo;
            m.lastDateMs = now;
            m.nextDueKm = m.intervalKm > 0 ? (odo + m.intervalKm) : 0;
            m.nextDueDateMs = m.intervalMonths > 0 ? addMonths(now, m.intervalMonths) : 0;
            list.add(m);
        }
        writeMaintenanceItems(list);
    }

    public static long addMonths(long fromMs, int months) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(fromMs);
        cal.add(Calendar.MONTH, months);
        return cal.getTimeInMillis();
    }

    public static int computeMaintenanceStatus(MaintenanceItem m, double currentOdoKm) {
        if (m == null) return MaintenanceItem.STATUS_OK;
        int status = MaintenanceItem.STATUS_OK;
        if (m.nextDueKm > 0) {
            double remKm = m.nextDueKm - currentOdoKm;
            if (remKm <= 0) status = Math.max(status, MaintenanceItem.STATUS_OVERDUE);
            else if (remKm <= 1000.0) status = Math.max(status, MaintenanceItem.STATUS_DUE_SOON);
        }
        if (m.nextDueDateMs > 0) {
            long remDays = (m.nextDueDateMs - System.currentTimeMillis()) / 86400000L;
            if (remDays <= 0) status = Math.max(status, MaintenanceItem.STATUS_OVERDUE);
            else if (remDays <= 30) status = Math.max(status, MaintenanceItem.STATUS_DUE_SOON);
        }
        return status;
    }

    public MaintenanceAlertSummary computeMaintenanceAlerts() {
        MaintenanceAlertSummary sum = new MaintenanceAlertSummary();
        double odo = loadVehicle().currentOdometerKm;
        List<MaintenanceItem> items = loadMaintenanceItems();
        sum.totalCount = items.size();
        for (MaintenanceItem m : items) {
            sum.totalSpent += m.lastCost;
            int st = computeMaintenanceStatus(m, odo);
            if (st == MaintenanceItem.STATUS_OVERDUE) {
                sum.overdueCount++;
                if (sum.mostUrgentTitle.isEmpty()) sum.mostUrgentTitle = m.title;
            } else if (st == MaintenanceItem.STATUS_DUE_SOON) {
                sum.dueSoonCount++;
                if (sum.mostUrgentTitle.isEmpty()) sum.mostUrgentTitle = m.title;
            }
        }
        return sum;
    }

    private void writeMaintenanceItems(List<MaintenanceItem> list) {
        try {
            JSONArray arr = new JSONArray();
            for (MaintenanceItem m : list) {
                JSONObject o = new JSONObject();
                o.put("id", m.id);
                o.put("title", m.title);
                o.put("category", m.category);
                o.put("lastKm", m.lastKm);
                o.put("intervalKm", m.intervalKm);
                o.put("nextDueKm", m.nextDueKm);
                o.put("lastDateMs", m.lastDateMs);
                o.put("intervalMonths", m.intervalMonths);
                o.put("nextDueDateMs", m.nextDueDateMs);
                o.put("lastCost", m.lastCost);
                o.put("notes", m.notes);
                arr.put(o);
            }
            writeText(getMaintenanceFile(), arr.toString(2));
        } catch (Exception ignored) {
        }
    }

    // --- SUMMARY & REPORTS ---
    public ConsumptionSummary computeSummary() {
        ConsumptionSummary s = new ConsumptionSummary();
        VehicleProfile v = loadVehicle();
        List<FuelEntry> fuels = loadFuelEntries();
        List<TripRecord> trips = loadTrips();

        s.fuelCount = fuels.size();
        s.tripCount = trips.size();

        double sumKmAll = 0, sumLAll = 0;
        double sumKmGas = 0, sumLGas = 0;
        double sumKmEta = 0, sumLEta = 0;
        double sumKmDie = 0, sumLDie = 0;

        for (int i = 0; i < fuels.size(); i++) {
            FuelEntry e = fuels.get(i);
            s.totalSpent += e.totalCost;
            s.totalLiters += e.liters;
            if (e.computedKmPerL > 0 && i > 0) {
                double delta = e.odometerKm - fuels.get(i - 1).odometerKm;
                sumKmAll += delta;
                sumLAll += e.liters;
                String ft = e.fuelType == null ? "" : e.fuelType.toLowerCase(Locale.US);
                if (ft.contains("etanol")) { sumKmEta += delta; sumLEta += e.liters; }
                else if (ft.contains("diesel")) { sumKmDie += delta; sumLDie += e.liters; }
                else { sumKmGas += delta; sumLGas += e.liters; }
            }
        }

        if (sumLAll > 0) s.avgKmPerLAll = sumKmAll / sumLAll;
        if (sumLGas > 0) s.avgKmPerLGasolina = sumKmGas / sumLGas;
        if (sumLEta > 0) s.avgKmPerLEtanol = sumKmEta / sumLEta;
        if (sumLDie > 0) s.avgKmPerLDiesel = sumKmDie / sumLDie;

        for (TripRecord t : trips) {
            s.totalTripKm += t.distanceKm;
            s.totalTripSec += t.durationSec;
        }

        if (s.avgKmPerLAll > 0 && v.lastFuelPrice > 0) {
            s.costPerKm = v.lastFuelPrice / s.avgKmPerLAll;
            s.estimatedRangeKm = v.tankCapacityL * s.avgKmPerLAll;
        } else if (sumKmAll > 0 && s.totalSpent > 0) {
            s.costPerKm = s.totalSpent / sumKmAll;
        }
        return s;
    }

    public File exportReportFiles() {
        try {
            VehicleProfile v = loadVehicle();
            List<FuelEntry> fuels = loadFuelEntries();
            List<TripRecord> trips = loadTrips();
            ConsumptionSummary sum = computeSummary();
            Locale br = new Locale("pt", "BR");
            SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy HH:mm", br);

            // 1. Export CSV of fuel entries
            StringBuilder csv = new StringBuilder();
            csv.append("Data;Combustivel;Preco_Litro;Litros;Valor_Total;Odometro_km;Consumo_kmL\n");
            for (FuelEntry e : fuels) {
                csv.append(String.format(Locale.US, "%s;%s;%.2f;%.2f;%.2f;%.1f;%.2f\n",
                        e.dateStr, e.fuelType, e.pricePerLiter, e.liters, e.totalCost, e.odometerKm, e.computedKmPerL));
            }
            writeText(new File(getStorageDir(), "abastecimentos.csv"), csv.toString());

            // 2. Export human-readable full report TXT
            StringBuilder txt = new StringBuilder();
            txt.append("=== RELATORIO REGISCAR COMPUTADOR DE BORDO ===\n");
            txt.append("Gerado em: ").append(df.format(new Date())).append("\n");
            txt.append("Veiculo: ").append(v.model).append(" ").append(v.year)
                    .append(TextUtils.isEmpty(v.plate) ? "" : (" | Placa: " + v.plate)).append("\n");
            txt.append(String.format(br, "Tanque: %.0f L | Odometro Atual: %.1f km | Combustivel Padrao: %s\n\n",
                    v.tankCapacityL, v.currentOdometerKm, v.defaultFuel));

            txt.append("--- RESUMO DE CONSUMO ---\n");
            txt.append(String.format(br, "Media Geral: %.2f km/L\n", sum.avgKmPerLAll));
            if (sum.avgKmPerLGasolina > 0) txt.append(String.format(br, "Media Gasolina: %.2f km/L\n", sum.avgKmPerLGasolina));
            if (sum.avgKmPerLEtanol > 0) txt.append(String.format(br, "Media Etanol: %.2f km/L\n", sum.avgKmPerLEtanol));
            if (sum.avgKmPerLDiesel > 0) txt.append(String.format(br, "Media Diesel: %.2f km/L\n", sum.avgKmPerLDiesel));
            txt.append(String.format(br, "Custo medio por km: R$ %.2f/km\n", sum.costPerKm));
            txt.append(String.format(br, "Total gasto (%d abastecimentos): R$ %.2f (%.1f L)\n", sum.fuelCount, sum.totalSpent, sum.totalLiters));
            txt.append(String.format(br, "Total percursos registrados (%d): %.1f km (%s)\n\n", sum.tripCount, sum.totalTripKm, formatDuration(sum.totalTripSec)));

            txt.append("--- TRAJETOS RECENTES ---\n");
            int start = Math.max(0, trips.size() - 30);
            for (int i = trips.size() - 1; i >= start; i--) {
                TripRecord t = trips.get(i);
                txt.append(String.format(br, "%s -> %s | %.2f km | %s | Vel.Med %.0f km/h\n",
                        df.format(new Date(t.startTimeMs)), df.format(new Date(t.endTimeMs)),
                        t.distanceKm, formatDuration(t.durationSec), t.avgSpeedKmh));
            }

            List<MaintenanceItem> maints = loadMaintenanceItems();
            if (!maints.isEmpty()) {
                SimpleDateFormat dOnly = new SimpleDateFormat("dd/MM/yyyy", br);
                txt.append("\n--- MANUTENCOES PREVENTIVAS ---\n");
                for (MaintenanceItem m : maints) {
                    int st = computeMaintenanceStatus(m, v.currentOdometerKm);
                    String stTxt = st == MaintenanceItem.STATUS_OVERDUE ? "VENCIDA"
                            : (st == MaintenanceItem.STATUS_DUE_SOON ? "PROXIMA" : "EM DIA");
                    String dueKm = m.nextDueKm > 0 ? String.format(br, "%.0f km", m.nextDueKm) : "-";
                    String dueDt = m.nextDueDateMs > 0 ? dOnly.format(new Date(m.nextDueDateMs)) : "-";
                    txt.append(String.format(br, "[%s] %s | Prox. km: %s | Prox. data: %s | Ult. valor: R$ %.2f\n",
                            stTxt, m.title, dueKm, dueDt, m.lastCost));
                }
            }
            File reportFile = new File(getStorageDir(), "relatorio_regiscar.txt");
            writeText(reportFile, txt.toString());
            return reportFile;
        } catch (Exception e) {
            return null;
        }
    }

    public static String formatDuration(long totalSec) {
        if (totalSec < 60) return totalSec + "s";
        long hrs = totalSec / 3600;
        long mins = (totalSec % 3600) / 60;
        if (hrs > 0) return hrs + "h " + mins + "min";
        return mins + " min";
    }

    private String readText(File f) {
        if (!f.exists()) return "";
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            br.close();
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private void writeText(File f, String content) {
        try {
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(content.getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {
        }
    }
}
