package com.regiscar.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class AppRegistry {
    public static class AppItem {
        public String label;
        public String packageName;
        public String activityName;
        public Drawable icon;
    }

    private static final String PREFS = "regiscar_dock_prefs";
    public static final int DOCK_SLOTS = 12;
    public static final int[] DOCK_COUNT_OPTIONS = new int[]{3, 6, 9, 12};
    private static final String KEY_DOCK_COUNT = "dock_slot_count";
    private static volatile long lastUserLaunchElapsedMs = 0L;

    public static void markUserLaunch() {
        lastUserLaunchElapsedMs = SystemClock.elapsedRealtime();
    }

    public static boolean isRecentUserLaunch(long windowMs) {
        long t = lastUserLaunchElapsedMs;
        return t > 0L && (SystemClock.elapsedRealtime() - t) < windowMs;
    }

    private static final String[] DEFAULT_DOCK_PACKAGES = new String[]{
            "com.lelong.k4811.radio",
            "com.waze",
            "com.spotify.music",
            "com.nwd.android.phone",
            "com.zjinnova.zlink",
            "com.android.car.setting"
    };

    public interface OnAppLaunchListener {
        void onBeforeLaunch(String packageName);
    }

    private final Context ctx;
    private final PackageManager pm;
    private final SharedPreferences prefs;
    private OnAppLaunchListener launchListener;

    public void setOnAppLaunchListener(OnAppLaunchListener listener) {
        this.launchListener = listener;
    }

    public AppRegistry(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.pm = this.ctx.getPackageManager();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public List<AppItem> loadAllLaunchableApps() {
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(mainIntent, 0);
        List<AppItem> result = new ArrayList<>();
        String myPkg = ctx.getPackageName();

        for (ResolveInfo ri : infos) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (myPkg.equals(pkg)) continue;
            AppItem item = new AppItem();
            item.packageName = pkg;
            item.activityName = ri.activityInfo.name;
            CharSequence l = ri.loadLabel(pm);
            item.label = l != null ? l.toString() : pkg;
            try {
                item.icon = ri.loadIcon(pm);
            } catch (Exception ignored) {
            }
            result.add(item);
        }

        Collections.sort(result, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return result;
    }

    public String getDockPackage(int slot) {
        if (prefs.contains("dock_" + slot)) {
            return prefs.getString("dock_" + slot, "");
        }
        String def = (slot >= 0 && slot < DEFAULT_DOCK_PACKAGES.length) ? DEFAULT_DOCK_PACKAGES[slot] : "";
        if (def.isEmpty()) return "";
        if (slot == 3) {
            if (FytHardwareBridge.isFytPlatform(ctx) && isInstalled("com.syu.bt")) return "com.syu.bt";
            if (isInstalled("com.regiscar.fone")) return "com.regiscar.fone";
        }
        if (!isInstalled(def)) {
            // Smart fallbacks across NWD/K4811, FYT/SYU, Topway, XYAuto & MTC head units
            if (slot == 0) {
                if (isInstalled("com.syu.radio")) return "com.syu.radio";
                if (isInstalled("com.syu.carradio")) return "com.syu.carradio";
                if (isInstalled("com.nwd.radio")) return "com.nwd.radio";
                if (isInstalled("com.xyauto.radio")) return "com.xyauto.radio";
                if (isInstalled("com.microntek.radio")) return "com.microntek.radio";
            }
            if (slot == 1 && isInstalled("com.google.android.apps.maps")) return "com.google.android.apps.maps";
            if (slot == 2 && isInstalled("com.google.android.apps.youtube.music")) return "com.google.android.apps.youtube.music";
            if (slot == 2 && isInstalled("com.google.android.youtube")) return "com.google.android.youtube";
            if (slot == 3) {
                if (isInstalled("com.syu.bt")) return "com.syu.bt";
                if (isInstalled("com.ts.bt")) return "com.ts.bt";
                if (isInstalled("com.xyauto.bt")) return "com.xyauto.bt";
                if (isInstalled("com.microntek.bluetooth")) return "com.microntek.bluetooth";
            }
            if (slot == 4 && isInstalled("com.syu.carlink")) return "com.syu.carlink";
            if (slot == 5 && isInstalled("com.android.settings")) return "com.android.settings";
        }
        return def;
    }

    public void setDockPackage(int slot, String pkg) {
        prefs.edit().putString("dock_" + slot, pkg != null ? pkg : "").apply();
    }

    public int getDockSlotCount() {
        int v = prefs.getInt(KEY_DOCK_COUNT, DOCK_SLOTS);
        if (v == 3 || v == 6 || v == 9 || v == 12) return v;
        return DOCK_SLOTS;
    }

    public void setDockSlotCount(int count) {
        int valid = (count == 3 || count == 6 || count == 9 || count == 12) ? count : DOCK_SLOTS;
        prefs.edit().putInt(KEY_DOCK_COUNT, valid).apply();
    }

    public boolean isInstalled(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public String getAppLabel(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "Atalho";
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            if ("com.lelong.k4811.radio".equals(pkg) || "com.nwd.radio".equals(pkg)) return "Rádio";
            if ("com.waze".equals(pkg)) return "Waze";
            if ("com.google.android.apps.maps".equals(pkg)) return "Google Maps";
            if ("com.google.android.youtube".equals(pkg) || "app.revanced.android.youtube".equals(pkg)) return "YouTube";
            if ("com.google.android.apps.youtube.music".equals(pkg)) return "YouTube Music";
            if ("com.spotify.music".equals(pkg)) return "Spotify";
            if ("com.regiscar.fone".equals(pkg)) return "RegisCar Fone";
            if ("com.nwd.android.phone".equals(pkg)) return "Bluetooth";
            if ("com.zjinnova.zlink".equals(pkg)) return "CarPlay";
            if ("com.android.car.setting".equals(pkg) || "com.android.settings".equals(pkg)) return "Ajustes";
            int dot = pkg.lastIndexOf('.');
            String tail = (dot >= 0 && dot + 1 < pkg.length()) ? pkg.substring(dot + 1) : pkg;
            return tail.length() > 0 ? tail.substring(0, 1).toUpperCase() + tail.substring(1) : tail;
        }
    }

    public Drawable getAppIcon(String pkg) {
        if (pkg == null || pkg.isEmpty()) return null;
        try {
            return pm.getApplicationIcon(pkg);
        } catch (Exception e) {
            return null;
        }
    }

    public boolean launchAppItem(AppItem item) {
        if (item == null) return false;
        return launchComponent(item.packageName, item.activityName);
    }

    public boolean launchComponent(String pkg, String activityName) {
        if (pkg == null || pkg.isEmpty()) return false;
        markUserLaunch();
        if (launchListener != null) {
            try { launchListener.onBeforeLaunch(pkg); } catch (Exception ignored) {}
        }
        if (activityName != null && !activityName.isEmpty()) {
            try {
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.addCategory(Intent.CATEGORY_LAUNCHER);
                i.setComponent(new android.content.ComponentName(pkg, activityName));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                ctx.startActivity(i);
                return true;
            } catch (Exception ignored) {
            }
        }
        return launchPackage(pkg);
    }

    public boolean launchPackage(String... preferredPackages) {
        markUserLaunch();
        for (String pkg : preferredPackages) {
            if (pkg == null || pkg.isEmpty()) continue;
            try {
                Intent i = pm.getLaunchIntentForPackage(pkg);
                if (i != null) {
                    if (launchListener != null) {
                        try { launchListener.onBeforeLaunch(pkg); } catch (Exception ignored) {}
                    }
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }
}
