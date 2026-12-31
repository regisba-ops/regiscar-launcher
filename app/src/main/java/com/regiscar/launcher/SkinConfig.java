package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Manages the active REGISCAR 5.0 Home Screen Skin.
 * - SKIN_CLASSIC: Classic REGISCAR 4.x Drive-Safe dashboard (default)
 * - SKIN_PIONEER_DOLPHIN: Retro-futuristic 1999 Pioneer Carrozzeria Dolphin OEL skin
 */
public class SkinConfig {
    private static final String PREFS = "regiscar_skin_prefs";
    private static final String KEY_SKIN = "active_skin_id";

    public static final String SKIN_CLASSIC = "classic";
    public static final String SKIN_PIONEER_DOLPHIN = "pioneer_dolphin";

    public static String getActiveSkin(Context ctx) {
        if (ctx == null) return SKIN_CLASSIC;
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String s = sp.getString(KEY_SKIN, SKIN_CLASSIC);
            if (SKIN_PIONEER_DOLPHIN.equals(s)) return SKIN_PIONEER_DOLPHIN;
        } catch (Exception ignored) {}
        return SKIN_CLASSIC;
    }

    public static void setActiveSkin(Context ctx, String skinId) {
        if (ctx == null) return;
        String v = SKIN_PIONEER_DOLPHIN.equals(skinId) ? SKIN_PIONEER_DOLPHIN : SKIN_CLASSIC;
        try {
            ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_SKIN, v).apply();
        } catch (Exception ignored) {}
    }

    public static boolean isPioneerDolphin(Context ctx) {
        return SKIN_PIONEER_DOLPHIN.equals(getActiveSkin(ctx));
    }

    public static String toggleSkin(Context ctx) {
        String next = isPioneerDolphin(ctx) ? SKIN_CLASSIC : SKIN_PIONEER_DOLPHIN;
        setActiveSkin(ctx, next);
        return next;
    }

    public static String getSkinDisplayName(String skinId) {
        if (SKIN_PIONEER_DOLPHIN.equals(skinId)) return "Pioneer Golfinho (OEL 1999)";
        return "Clássica (REGISCAR 4.x)";
    }
}
