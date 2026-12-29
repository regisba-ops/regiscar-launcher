package com.regiscar.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;
import android.text.TextUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Locale;

/**
 * Live hardware & process telemetry for Android 10 automotive head units.
 * Safely reads System RAM, Launcher real PSS RAM (% of System RAM + Java/Native heaps),
 * System CPU % (/proc/stat with SELinux-safe cpufreq fallback), Launcher live CPU %,
 * and Processor/SoC Temperature (°C via thermal_zone with battery sensor fallback).
 */
public class SystemPerformanceMonitor {

    public static final String ACTION_FORCE_MEMORY_TRIM = "com.regiscar.launcher.ACTION_FORCE_MEMORY_TRIM";

    public static class Snapshot {
        public long sysTotalMb;
        public long sysUsedMb;
        public long sysFreeMb;
        public int sysUsedPct;
        public boolean sysLowMemory;
        public long sysThresholdMb;

        public float appPssMb;
        public float appPctOfSystemRam;
        public float javaUsedMb;
        public float javaMaxMb;
        public float nativeHeapMb;
        public int carCacheKb;
        public int activeThreads;

        public int sysCpuPct;
        public boolean sysCpuEstimatedFromFreq;
        public int cpuCores;
        public int cpuCurMhz;
        public int cpuMaxMhz;

        public float appCpuPct;

        public float tempC = -1f;
        public String tempSource = "Sensor";
        public String tempStatus = "Indisponível";

        public long uptimeSec;
    }

    public static class OptimizeResult {
        public float beforePssMb;
        public float afterPssMb;
        public float freedMb;
        public int cacheFilesRemoved;
    }

    private long lastSysTotalTicks = -1;
    private long lastSysIdleTicks = -1;
    private long lastAppCpuMs = -1;
    private long lastWallMs = -1;
    private int lastValidSysCpuPct = -1;
    private float lastValidAppCpuPct = 0f;

    public void resetBaseline() {
        lastSysTotalTicks = -1;
        lastSysIdleTicks = -1;
        lastAppCpuMs = -1;
        lastWallMs = -1;
        lastValidSysCpuPct = -1;
        lastValidAppCpuPct = 0f;
    }

    public Snapshot sample(Context ctx) {
        Snapshot s = new Snapshot();
        Context appCtx = ctx.getApplicationContext();
        s.uptimeSec = SystemClock.elapsedRealtime() / 1000L;
        s.cpuCores = Math.max(1, Runtime.getRuntime().availableProcessors());

        // 1. System RAM
        try {
            ActivityManager am = (ActivityManager) appCtx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                s.sysTotalMb = mi.totalMem / (1024L * 1024L);
                s.sysFreeMb = mi.availMem / (1024L * 1024L);
                s.sysUsedMb = Math.max(0L, s.sysTotalMb - s.sysFreeMb);
                s.sysUsedPct = s.sysTotalMb > 0 ? (int) Math.round((s.sysUsedMb * 100.0) / s.sysTotalMb) : 0;
                s.sysLowMemory = mi.lowMemory;
                s.sysThresholdMb = mi.threshold / (1024L * 1024L);
            }
        } catch (Throwable ignored) {}

        // 2. Launcher real memory (PSS + Java Heap + Native Heap + Car Cache)
        try {
            Debug.MemoryInfo dmi = new Debug.MemoryInfo();
            Debug.getMemoryInfo(dmi);
            int totalPssKb = dmi.getTotalPss();
            s.appPssMb = totalPssKb / 1024f;
        } catch (Throwable ignored) {}

        try {
            Runtime rt = Runtime.getRuntime();
            long usedJava = rt.totalMemory() - rt.freeMemory();
            s.javaUsedMb = usedJava / (1024f * 1024f);
            s.javaMaxMb = rt.maxMemory() / (1024f * 1024f);
            s.nativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f);
            if (s.appPssMb <= 0.1f) {
                s.appPssMb = s.javaUsedMb + s.nativeHeapMb;
            }
        } catch (Throwable ignored) {}

        s.carCacheKb = CarCatalog.getCacheSizeKb();
        if (s.sysTotalMb > 0) {
            s.appPctOfSystemRam = Math.min(100f, (s.appPssMb * 100f) / (float) s.sysTotalMb);
        }
        try {
            s.activeThreads = Thread.activeCount();
        } catch (Throwable ignored) {}

        // 3. CPU Frequencies (for display + SELinux fallback)
        readCpuFreqMhz(s);

        // 4. System CPU % (/proc/stat delta -> cpufreq load fallback)
        int procCpu = readProcStatCpuPct();
        if (procCpu >= 0) {
            s.sysCpuPct = procCpu;
            s.sysCpuEstimatedFromFreq = false;
            lastValidSysCpuPct = procCpu;
        } else if (lastValidSysCpuPct >= 0) {
            s.sysCpuPct = lastValidSysCpuPct;
            s.sysCpuEstimatedFromFreq = false;
        } else if (s.cpuMaxMhz > 0 && s.cpuCurMhz > 0) {
            s.sysCpuPct = Math.max(2, Math.min(100, Math.round((s.cpuCurMhz * 100f) / s.cpuMaxMhz)));
            s.sysCpuEstimatedFromFreq = true;
        } else {
            s.sysCpuPct = -1;
            s.sysCpuEstimatedFromFreq = true;
        }

        // 5. Launcher live CPU % (in-process Process.getElapsedCpuTime delta)
        long nowWall = SystemClock.elapsedRealtime();
        long nowAppCpu = Process.getElapsedCpuTime();
        if (lastWallMs > 0 && lastAppCpuMs >= 0) {
            long wallDelta = nowWall - lastWallMs;
            long cpuDelta = Math.max(0L, nowAppCpu - lastAppCpuMs);
            if (wallDelta >= 150L) {
                float pct = (cpuDelta * 100f) / (float) (wallDelta * s.cpuCores);
                if (pct < 0f) pct = 0f;
                if (pct > 100f) pct = 100f;
                lastValidAppCpuPct = pct;
            }
        } else if (nowWall > 1000L && nowAppCpu > 0L) {
            // Very first sample: lightweight average since process boot capped realistically
            float avg = (nowAppCpu * 100f) / (float) (nowWall * s.cpuCores);
            lastValidAppCpuPct = Math.max(0.1f, Math.min(35f, avg));
        }
        lastWallMs = nowWall;
        lastAppCpuMs = nowAppCpu;
        s.appCpuPct = lastValidAppCpuPct;

        // If system CPU couldn't be read at all, ensure it's at least the launcher CPU %
        if (s.sysCpuPct < 0) {
            s.sysCpuPct = Math.max(1, Math.round(s.appCpuPct));
            s.sysCpuEstimatedFromFreq = true;
        }

        // 6. Processor / Board Temperature (°C)
        readTemperature(appCtx, s);

        return s;
    }

    public OptimizeResult optimizeMemoryNow(Context ctx) {
        OptimizeResult res = new OptimizeResult();
        Snapshot before = sample(ctx);
        res.beforePssMb = before.appPssMb;

        // Clear car recolor cache
        CarCatalog.clearMemoryCache();

        // Notify MainActivity to drop radioLogoCache + WebView cache
        try {
            ctx.sendBroadcast(new Intent(ACTION_FORCE_MEMORY_TRIM));
        } catch (Throwable ignored) {}

        // Clean temporary files in app cache dir
        try {
            res.cacheFilesRemoved = deleteTempCacheFiles(ctx.getCacheDir());
        } catch (Throwable ignored) {}

        // Suggest garbage collection
        try {
            System.gc();
            Runtime.getRuntime().gc();
        } catch (Throwable ignored) {}

        try { Thread.sleep(180); } catch (InterruptedException ignored) {}

        Snapshot after = sample(ctx);
        res.afterPssMb = after.appPssMb;
        res.freedMb = Math.max(0f, res.beforePssMb - res.afterPssMb);
        return res;
    }

    private int deleteTempCacheFiles(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return 0;
        int removed = 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        for (File f : files) {
            if (f.isDirectory()) {
                removed += deleteTempCacheFiles(f);
            } else {
                String n = f.getName().toLowerCase(Locale.US);
                // Keep small metadata or webview databases intact if locked; remove image/http temp caches
                if (f.length() > 0 && (n.endsWith(".jpg") || n.endsWith(".png") || n.endsWith(".webp")
                        || n.endsWith(".tmp") || n.endsWith(".cache") || f.getParentFile() != null
                        && f.getParentFile().getName().toLowerCase(Locale.US).contains("cache"))) {
                    if (f.delete()) removed++;
                }
            }
        }
        return removed;
    }

    private int readProcStatCpuPct() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/stat"));
            String line = br.readLine();
            if (line == null || !line.startsWith("cpu ")) return -1;
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 5) return -1;
            long user = Long.parseLong(parts[1]);
            long nice = Long.parseLong(parts[2]);
            long sys = Long.parseLong(parts[3]);
            long idle = Long.parseLong(parts[4]);
            long iowait = parts.length > 5 ? Long.parseLong(parts[5]) : 0;
            long irq = parts.length > 6 ? Long.parseLong(parts[6]) : 0;
            long softirq = parts.length > 7 ? Long.parseLong(parts[7]) : 0;
            long steal = parts.length > 8 ? Long.parseLong(parts[8]) : 0;

            long total = user + nice + sys + idle + iowait + irq + softirq + steal;
            long idleAll = idle + iowait;

            int pct = -1;
            if (lastSysTotalTicks >= 0) {
                long totalDelta = total - lastSysTotalTicks;
                long idleDelta = idleAll - lastSysIdleTicks;
                if (totalDelta > 0) {
                    pct = (int) Math.round(((totalDelta - idleDelta) * 100.0) / totalDelta);
                    if (pct < 0) pct = 0;
                    if (pct > 100) pct = 100;
                }
            }
            lastSysTotalTicks = total;
            lastSysIdleTicks = idleAll;
            return pct;
        } catch (Throwable ignored) {
            return -1;
        } finally {
            try { if (br != null) br.close(); } catch (Exception ignored) {}
        }
    }

    private void readCpuFreqMhz(Snapshot s) {
        long curSumKhz = 0;
        long maxSumKhz = 0;
        int curCount = 0;
        int maxCount = 0;
        int limit = Math.min(12, Math.max(1, s.cpuCores));
        for (int i = 0; i < limit; i++) {
            long cur = readLongFromFile("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            long max = readLongFromFile("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
            if (max <= 0) max = readLongFromFile("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_max_freq");
            if (cur > 0) {
                curSumKhz += cur;
                curCount++;
            }
            if (max > 0) {
                maxSumKhz += max;
                maxCount++;
            }
        }
        if (curCount > 0) s.cpuCurMhz = (int) ((curSumKhz / curCount) / 1000L);
        if (maxCount > 0) s.cpuMaxMhz = (int) ((maxSumKhz / maxCount) / 1000L);
    }

    private void readTemperature(Context ctx, Snapshot s) {
        float bestCpuTemp = -1f;
        String bestCpuLabel = null;
        float fallbackThermalTemp = -1f;
        String fallbackThermalLabel = null;

        for (int i = 0; i < 24; i++) {
            String base = "/sys/class/thermal/thermal_zone" + i;
            File tempFile = new File(base + "/temp");
            if (!tempFile.exists()) continue;
            long raw = readLongFromFile(tempFile.getAbsolutePath());
            if (raw <= 0) continue;
            float c = normalizeTempCelsius(raw);
            if (c < 10f || c > 125f) continue;

            String type = readFirstLine(base + "/type");
            String low = type != null ? type.toLowerCase(Locale.US) : "";
            if (low.contains("cpu") || low.contains("soc") || low.contains("tsens")
                    || low.contains("mtktscpu") || low.contains("core") || low.contains("cluster")
                    || low.contains("ap_therm") || low.contains("a53") || low.contains("a55") || low.contains("a73")) {
                if (c > bestCpuTemp) {
                    bestCpuTemp = c;
                    bestCpuLabel = "CPU (" + (TextUtils.isEmpty(type) ? ("zone" + i) : type) + ")";
                }
            } else if (!low.contains("batt")) {
                if (fallbackThermalTemp < 0f) {
                    fallbackThermalTemp = c;
                    fallbackThermalLabel = TextUtils.isEmpty(type) ? "SoC/Placa" : ("SoC (" + type + ")");
                }
            }
        }

        // Also check common Allwinner/Rockchip/MediaTek hwmon paths if thermal_zone failed
        if (bestCpuTemp < 0f && fallbackThermalTemp < 0f) {
            String[] extraPaths = new String[]{
                    "/sys/devices/virtual/thermal/thermal_zone0/temp",
                    "/sys/class/hwmon/hwmon0/temp1_input",
                    "/sys/class/hwmon/hwmon1/temp1_input"
            };
            for (String p : extraPaths) {
                long raw = readLongFromFile(p);
                if (raw > 0) {
                    float c = normalizeTempCelsius(raw);
                    if (c >= 10f && c <= 125f) {
                        fallbackThermalTemp = c;
                        fallbackThermalLabel = "Sensor Placa";
                        break;
                    }
                }
            }
        }

        if (bestCpuTemp > 0f) {
            s.tempC = bestCpuTemp;
            s.tempSource = bestCpuLabel;
        } else if (fallbackThermalTemp > 0f) {
            s.tempC = fallbackThermalTemp;
            s.tempSource = fallbackThermalLabel;
        } else {
            // Fallback to battery / board temperature sensor (works even on emulators and locked ROMs)
            try {
                Intent bat = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (bat != null) {
                    int tenths = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                    if (tenths > 0) {
                        s.tempC = tenths / 10f;
                        s.tempSource = "Placa/Bateria";
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (s.tempC > 0f) {
            if (s.tempC >= 75f) s.tempStatus = "Quente";
            else if (s.tempC >= 58f) s.tempStatus = "Morno";
            else s.tempStatus = "Normal";
        } else {
            s.tempStatus = "Indisponível";
        }
    }

    private static float normalizeTempCelsius(long raw) {
        if (raw > 1000L) return raw / 1000f;
        if (raw > 150L) return raw / 10f;
        return (float) raw;
    }

    private static long readLongFromFile(String path) {
        String line = readFirstLine(path);
        if (line == null) return -1L;
        try {
            return Long.parseLong(line.trim());
        } catch (Exception ignored) {
            return -1L;
        }
    }

    private static String readFirstLine(String path) {
        BufferedReader br = null;
        try {
            File f = new File(path);
            if (!f.exists() || !f.canRead()) return null;
            br = new BufferedReader(new FileReader(f));
            return br.readLine();
        } catch (Throwable ignored) {
            return null;
        } finally {
            try { if (br != null) br.close(); } catch (Exception ignored) {}
        }
    }

    public static String formatUptime(long sec) {
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        if (h > 0) return String.format(Locale.US, "%dh %02dmin", h, m);
        return String.format(Locale.US, "%dmin %02ds", m, sec % 60L);
    }
}
