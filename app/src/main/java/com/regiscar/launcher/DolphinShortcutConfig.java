package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Stores user-customizable shortcuts for the Pioneer Golfinho 1999 Skin:
 * - 7 Left Vertical Dock slots (default: MÚSICA, RÁDIO, 360°, FONE, EQ, APPS, AJUSTES)
 * - 5 Bottom Footer slots (default: FM, SPOTIFY, YT MUSIC, MP3, COCKPIT — without APPS!)
 * Every built-in preset AND every installed third-party app receives a matching metallic-blue
 * Pioneer OEL transparent vector icon so the skin stays 100% visually consistent.
 */
public class DolphinShortcutConfig {
    private static final String PREFS = "regiscar_dolphin_shortcuts";
    public static final int LEFT_COUNT = 7;
    public static final int BOTTOM_COUNT = 5;

    public static final String[] DEFAULT_LEFT = new String[]{
            "music", "radio", "cam360", "fone", "eq", "apps", "settings"
    };
    public static final String[] DEFAULT_BOTTOM = new String[]{
            "radio", "spotify", "ytmusic", "music", "cockpit"
    };

    public static class ShortcutDef {
        public final String id;
        public final String label;
        public final String footerLabel;
        public final int iconRes;
        public final String customPkg;
        public final String customActivity;

        public ShortcutDef(String id, String label, String footerLabel, int iconRes,
                           String customPkg, String customActivity) {
            this.id = id;
            this.label = label;
            this.footerLabel = footerLabel;
            this.iconRes = iconRes;
            this.customPkg = customPkg;
            this.customActivity = customActivity;
        }
    }

    public static final ShortcutDef[] PRESETS = new ShortcutDef[]{
            new ShortcutDef("music",    "MÚSICA",   "MP3",      R.drawable.ic_pioneer_music,    "", ""),
            new ShortcutDef("radio",    "RÁDIO",    "FM",       R.drawable.ic_pioneer_radio,    "", ""),
            new ShortcutDef("cam360",   "360°",     "360°",     R.drawable.ic_pioneer_cam360,   "", ""),
            new ShortcutDef("fone",     "FONE",     "FONE",     R.drawable.ic_pioneer_bt,       "", ""),
            new ShortcutDef("eq",       "EQ",       "EQ DSP",   R.drawable.ic_pioneer_eq,       "", ""),
            new ShortcutDef("apps",     "APPS",     "APPS",     R.drawable.ic_pioneer_apps,     "", ""),
            new ShortcutDef("settings", "AJUSTES",  "AJUSTES",  R.drawable.ic_pioneer_settings, "", ""),
            new ShortcutDef("waze",     "WAZE",     "WAZE",     R.drawable.ic_pioneer_waze,     "", ""),
            new ShortcutDef("maps",     "MAPS",     "MAPS",     R.drawable.ic_pioneer_maps,     "", ""),
            new ShortcutDef("spotify",  "SPOTIFY",  "SPOTIFY",  R.drawable.ic_pioneer_spotify,  "", ""),
            new ShortcutDef("ytmusic",  "YT MUSIC", "YT MUSIC", R.drawable.ic_pioneer_ytmusic,  "", ""),
            new ShortcutDef("youtube",  "YOUTUBE",  "YOUTUBE",  R.drawable.ic_pioneer_youtube,  "", ""),
            new ShortcutDef("netflix",  "NETFLIX",  "NETFLIX",  R.drawable.ic_pioneer_netflix,  "", ""),
            new ShortcutDef("cockpit",  "COCKPIT",  "COCKPIT",  R.drawable.ic_pioneer_cockpit,  "", ""),
            new ShortcutDef("obd",      "OBD2",     "OBD2",     R.drawable.ic_pioneer_obd,      "", ""),
            new ShortcutDef("carplay",  "CARPLAY",  "CARPLAY",  R.drawable.ic_pioneer_carplay,  "", ""),
            new ShortcutDef("boot",     "BOOT",     "BOOT",     R.drawable.ic_pioneer_boot,     "", ""),
            new ShortcutDef("swc",      "VOLANTE",  "VOLANTE",  R.drawable.ic_pioneer_swc,      "", "")
    };

    private final SharedPreferences prefs;

    public DolphinShortcutConfig(Context ctx) {
        this.prefs = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getLeftSlotRaw(int index) {
        String def = (index >= 0 && index < DEFAULT_LEFT.length) ? DEFAULT_LEFT[index] : "apps";
        return prefs.getString("left_" + index, def);
    }

    public void setLeftSlotRaw(int index, String raw) {
        prefs.edit().putString("left_" + index, raw).apply();
    }

    public String getBottomSlotRaw(int index) {
        String def = (index >= 0 && index < DEFAULT_BOTTOM.length) ? DEFAULT_BOTTOM[index] : "cockpit";
        return prefs.getString("bottom_" + index, def);
    }

    public void setBottomSlotRaw(int index, String raw) {
        prefs.edit().putString("bottom_" + index, raw).apply();
    }

    public void resetDefaults() {
        prefs.edit().clear().apply();
    }

    public static String encodeCustomApp(String pkg, String activity, String label) {
        String p = pkg == null ? "" : pkg.trim();
        String a = activity == null ? "" : activity.trim();
        String l = shortenLabel(label);
        return "pkg:" + p + "|" + a + "|" + l;
    }

    public ShortcutDef resolve(String raw) {
        if (raw == null || raw.trim().isEmpty()) return PRESETS[0];
        if (raw.startsWith("pkg:")) {
            String rest = raw.substring(4);
            String[] parts = rest.split("\\|", -1);
            String pkg = parts.length > 0 ? parts[0] : "";
            String act = parts.length > 1 ? parts[1] : "";
            String lbl = parts.length > 2 && !parts[2].isEmpty() ? parts[2] : shortenLabel(pkg);
            int iconRes = pickPioneerIconForPackage(pkg, lbl);
            return new ShortcutDef(raw, lbl, lbl, iconRes, pkg, act);
        }
        for (ShortcutDef d : PRESETS) {
            if (d.id.equals(raw)) return d;
        }
        return PRESETS[0];
    }

    public static int pickPioneerIconForPackage(String pkg, String label) {
        String s = ((pkg == null ? "" : pkg) + " " + (label == null ? "" : label)).toLowerCase(Locale.US);
        if (s.contains("waze")) return R.drawable.ic_pioneer_waze;
        if (s.contains("maps") || s.contains("igo") || s.contains("nav")) return R.drawable.ic_pioneer_maps;
        if (s.contains("spotify")) return R.drawable.ic_pioneer_spotify;
        if (s.contains("youtube.music") || s.contains("yt music")) return R.drawable.ic_pioneer_ytmusic;
        if (s.contains("youtube")) return R.drawable.ic_pioneer_youtube;
        if (s.contains("netflix") || s.contains("primevideo") || s.contains("disney") || s.contains("video")) return R.drawable.ic_pioneer_netflix;
        if (s.contains("radio") || s.contains("fm")) return R.drawable.ic_pioneer_radio;
        if (s.contains("cam360") || s.contains("avm") || s.contains("360") || s.contains("camera")) return R.drawable.ic_pioneer_cam360;
        if (s.contains("fone") || s.contains("phone") || s.contains("bluetooth") || s.contains("bt")) return R.drawable.ic_pioneer_bt;
        if (s.contains("player") || s.contains("music") || s.contains("audio") || s.contains("mp3")) return R.drawable.ic_pioneer_music;
        if (s.contains("eq") || s.contains("dsp") || s.contains("sound")) return R.drawable.ic_pioneer_eq;
        if (s.contains("zlink") || s.contains("carplay") || s.contains("tlink") || s.contains("carlink")) return R.drawable.ic_pioneer_carplay;
        if (s.contains("volante") || s.contains("swc") || s.contains("study") || s.contains("ctrl")) return R.drawable.ic_pioneer_swc;
        if (s.contains("obd") || s.contains("torque") || s.contains("carscanner")) return R.drawable.ic_pioneer_obd;
        if (s.contains("boot")) return R.drawable.ic_pioneer_boot;
        if (s.contains("setting") || s.contains("config") || s.contains("ajust")) return R.drawable.ic_pioneer_settings;
        return R.drawable.ic_pioneer_app_generic;
    }

    public static String shortenLabel(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "APP";
        String s = raw.trim().toUpperCase(Locale.ROOT);
        if (s.length() > 9) {
            int sp = s.indexOf(' ');
            if (sp >= 3 && sp <= 9) return s.substring(0, sp);
            return s.substring(0, 8) + ".";
        }
        return s;
    }
}
