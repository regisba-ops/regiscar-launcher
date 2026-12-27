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

    // --- VEHICLE PROFILE ---
    public VehicleProfile loadVehicle() {
        VehicleProfile v = new VehicleProfile();
        String raw = readText(getVehicleFile());
        if (TextUtils.isEmpty(raw)) return v;
        try {
            JSONObject o = new JSONObject(raw);
            v.model = o.optString("model", v.model);
            v.year = o.optString("year", v.year);
            v.plate = o.optString("plate", "");
            v.defaultFuel = o.optString("defaultFuel", v.defaultFuel);
            v.tankCapacityL = o.optDouble("tankCapacityL", v.tankCapacityL);
            v.lastFuelPrice = o.optDouble("lastFuelPrice", v.lastFuelPrice);
            v.currentOdometerKm = o.optDouble("currentOdometerKm", 0.0);
        } catch (Exception ignored) {
        }
        return v;
    }

    public void saveVehicle(VehicleProfile v) {
        try {
            JSONObject o = new JSONObject();
            o.put("model", v.model);
            o.put("year", v.year);
            o.put("plate", v.plate);
            o.put("defaultFuel", v.defaultFuel);
            o.put("tankCapacityL", v.tankCapacityL);
            o.put("lastFuelPrice", v.lastFuelPrice);
            o.put("currentOdometerKm", v.currentOdometerKm);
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
                arr.put(o);
            }
            writeText(getTripsFile(), arr.toString(2));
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
