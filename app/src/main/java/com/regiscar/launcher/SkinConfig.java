package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Manages active Launcher Skin across REGISCAR 5.x and publishes the chosen skin
 * to /sdcard/RegisCar/ecosystem_skin.json so RegisCar Player, Rádio, Fone & 360°
 * automatically match the active theme!
 */
public class SkinConfig {
    private static final String PREFS = "regiscar_skin_prefs";
    private static final String KEY_SKIN = "active_skin_id";
    private static final String KEY_VIVA_SCENE = "viva_scene_id";
    private static final String KEY_VIVA_SHOW_TELEMETRY = "viva_show_telemetry";

    public static final String SKIN_CLASSIC = "classic";
    public static final String SKIN_PIONEER_DOLPHIN = "pioneer_dolphin";
    public static final String SKIN_GARAGEM_VIVA = "garagem_viva";

    public static final String SCENE_HIGHWAY = "highway";
    public static final String SCENE_NEON = "neon";
    public static final String SCENE_AURORA = "aurora";
    public static final String SCENE_SUNSET = "sunset";

    public static boolean canUseSkin3(Context ctx) {
        try {
            return new UpdateManager(ctx).isTestAccount();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String getActiveSkin(Context ctx) {
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String s = sp.getString(KEY_SKIN, SKIN_CLASSIC);
            if (SKIN_PIONEER_DOLPHIN.equals(s)) return SKIN_PIONEER_DOLPHIN;
            if (SKIN_GARAGEM_VIVA.equals(s)) {
                return canUseSkin3(ctx) ? SKIN_GARAGEM_VIVA : SKIN_CLASSIC;
            }
            return SKIN_CLASSIC;
        } catch (Throwable ignored) {
            return SKIN_CLASSIC;
        }
    }

    public static boolean isPioneerDolphin(Context ctx) {
        return SKIN_PIONEER_DOLPHIN.equals(getActiveSkin(ctx));
    }

    public static boolean isGaragemViva(Context ctx) {
        return SKIN_GARAGEM_VIVA.equals(getActiveSkin(ctx));
    }

    public static void setActiveSkin(Context ctx, String skinId) {
        String safe = SKIN_CLASSIC;
        if (SKIN_PIONEER_DOLPHIN.equals(skinId)) safe = SKIN_PIONEER_DOLPHIN;
        else if (SKIN_GARAGEM_VIVA.equals(skinId) && canUseSkin3(ctx)) safe = SKIN_GARAGEM_VIVA;
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_SKIN, safe).apply();
        publishEcosystemSkin(ctx, safe);
    }

    public static String toggleSkin(Context ctx) {
        String cur = getActiveSkin(ctx);
        boolean allow3 = canUseSkin3(ctx);
        String next;
        if (SKIN_CLASSIC.equals(cur)) {
            next = SKIN_PIONEER_DOLPHIN;
        } else if (SKIN_PIONEER_DOLPHIN.equals(cur)) {
            next = allow3 ? SKIN_GARAGEM_VIVA : SKIN_CLASSIC;
        } else {
            next = SKIN_CLASSIC;
        }
        setActiveSkin(ctx, next);
        return next;
    }

    public static String getVivaScene(Context ctx) {
        try {
            return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_VIVA_SCENE, SCENE_HIGHWAY);
        } catch (Throwable ignored) {
            return SCENE_HIGHWAY;
        }
    }

    public static String cycleVivaScene(Context ctx) {
        String cur = getVivaScene(ctx);
        String next = SCENE_HIGHWAY.equals(cur) ? SCENE_NEON
                : (SCENE_NEON.equals(cur) ? SCENE_AURORA
                : (SCENE_AURORA.equals(cur) ? SCENE_SUNSET : SCENE_HIGHWAY));
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_VIVA_SCENE, next).apply();
        publishEcosystemSkin(ctx, getActiveSkin(ctx));
        return next;
    }

    public static boolean isVivaShowTelemetry(Context ctx) {
        try {
            return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getBoolean(KEY_VIVA_SHOW_TELEMETRY, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static void setVivaShowTelemetry(Context ctx, boolean show) {
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_VIVA_SHOW_TELEMETRY, show).apply();
    }

    public static String getSkinDisplayName(String skinId) {
        if (SKIN_PIONEER_DOLPHIN.equals(skinId)) return "Pioneer Golfinho 1999";
        if (SKIN_GARAGEM_VIVA.equals(skinId)) return "Garagem Viva (Skin 3)";
        return "Clássica REGISCAR";
    }

    /**
     * Writes shared ecosystem skin file so RegisCar Player, Rádio, Fone & 360° adapt their backgrounds and colors!
     */
    public static void publishEcosystemSkin(Context ctx, String skinId) {
        try {
            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "ecosystem_skin.json");
            JSONObject obj = new JSONObject();
            obj.put("skin", skinId);
            obj.put("vivaScene", getVivaScene(ctx));
            if (SKIN_PIONEER_DOLPHIN.equals(skinId)) {
                obj.put("bgHex", "#041226");
                obj.put("cardHex", "#0A2342");
                obj.put("accentHex", "#00E5FF");
                obj.put("secondaryHex", "#2EE59D");
            } else if (SKIN_GARAGEM_VIVA.equals(skinId)) {
                String sc = getVivaScene(ctx);
                if (SCENE_NEON.equals(sc)) {
                    obj.put("bgHex", "#120724");
                    obj.put("cardHex", "#1E0F3A");
                    obj.put("accentHex", "#FF2E93");
                    obj.put("secondaryHex", "#00E5FF");
                } else if (SCENE_SUNSET.equals(sc)) {
                    obj.put("bgHex", "#1D0E0A");
                    obj.put("cardHex", "#2B1610");
                    obj.put("accentHex", "#FF8A3D");
                    obj.put("secondaryHex", "#FFD166");
                } else if (SCENE_AURORA.equals(sc)) {
                    obj.put("bgHex", "#061A1A");
                    obj.put("cardHex", "#0C2B2B");
                    obj.put("accentHex", "#2EE59D");
                    obj.put("secondaryHex", "#00D2FF");
                } else {
                    obj.put("bgHex", "#08101E");
                    obj.put("cardHex", "#111E33");
                    obj.put("accentHex", "#38BDF8");
                    obj.put("secondaryHex", "#2EE59D");
                }
            } else {
                obj.put("bgHex", "#0A0E14");
                obj.put("cardHex", "#121926");
                obj.put("accentHex", "#00D2FF");
                obj.put("secondaryHex", "#2EE59D");
            }
            obj.put("updatedAt", System.currentTimeMillis());
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(obj.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Throwable ignored) {}
    }
}
