package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

public class ThemeConfig {
    public static class ThemePalette {
        public final String id;
        public final String name;
        public final int bg;
        public final int cardBg;
        public final int cardStroke;
        public final int accent;
        public final int accent2;
        public final int textPrimary;
        public final int textSecondary;
        public final int btnBg;

        public ThemePalette(String id, String name, String bg, String cardBg, String cardStroke,
                            String accent, String accent2, String textPrimary, String textSecondary, String btnBg) {
            this.id = id;
            this.name = name;
            this.bg = Color.parseColor(bg);
            this.cardBg = Color.parseColor(cardBg);
            this.cardStroke = Color.parseColor(cardStroke);
            this.accent = Color.parseColor(accent);
            this.accent2 = Color.parseColor(accent2);
            this.textPrimary = Color.parseColor(textPrimary);
            this.textSecondary = Color.parseColor(textSecondary);
            this.btnBg = Color.parseColor(btnBg);
        }
    }

    public static final ThemePalette[] THEMES = new ThemePalette[]{
            new ThemePalette("neon_cyan", "Neon Cyan",
                    "#0A0E14", "#131A24", "#223044", "#00D4FF", "#FF9500", "#FFFFFF", "#8B9BB4", "#1B2433"),
            new ThemePalette("sport_red", "Sport Red",
                    "#0D0A0B", "#1A1315", "#3D2024", "#FF3B30", "#FFB800", "#FFFFFF", "#B09A9D", "#291B1E"),
            new ThemePalette("emerald_night", "Emerald Night",
                    "#08100E", "#101E1A", "#1E3A32", "#10B981", "#38BDF8", "#FFFFFF", "#8AA89E", "#172B25"),
            new ThemePalette("gold_luxury", "Gold Luxury",
                    "#0C0B09", "#191713", "#3B3322", "#F59E0B", "#E2E8F0", "#FFFFFF", "#ACA28E", "#26221A")
    };

    private static final String PREFS = "regis_launcher_prefs";
    private final SharedPreferences prefs;

    public ThemeConfig(Context ctx) {
        this.prefs = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public ThemePalette getCurrent() {
        String id = prefs.getString("theme_id", THEMES[0].id);
        for (ThemePalette t : THEMES) {
            if (t.id.equals(id)) return t;
        }
        return THEMES[0];
    }

    public void setTheme(String id) {
        prefs.edit().putString("theme_id", id).apply();
    }

    public ThemePalette cycleNext() {
        ThemePalette cur = getCurrent();
        for (int i = 0; i < THEMES.length; i++) {
            if (THEMES[i].id.equals(cur.id)) {
                ThemePalette next = THEMES[(i + 1) % THEMES.length];
                setTheme(next.id);
                return next;
            }
        }
        return THEMES[0];
    }

    public String getSpeedoStyle() {
        return prefs.getString("speedo_style", SpeedometerView.STYLE_DIGITAL);
    }

    public void setSpeedoStyle(String style) {
        prefs.edit().putString("speedo_style", style != null ? style : SpeedometerView.STYLE_DIGITAL).apply();
    }

    public String getWallpaperPreset() {
        return prefs.getString("wallpaper_preset", "theme");
    }

    public void setWallpaperPreset(String preset) {
        prefs.edit().putString("wallpaper_preset", preset != null ? preset : "theme").apply();
    }
}
