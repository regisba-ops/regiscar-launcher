package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import java.util.Calendar;

public class ThemeConfig {
    public static final String DAY_NIGHT_AUTO = "auto";
    public static final String DAY_NIGHT_DAY = "day";
    public static final String DAY_NIGHT_NIGHT = "night";

    public static final String LAYOUT_3_CARDS = "3_cards";
    public static final String LAYOUT_2_CARDS = "2_cards";
    public static final String DUAL_TAB_AUDIO = "audio";
    public static final String DUAL_TAB_VIDEO = "video";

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
        public final boolean isLight;

        public ThemePalette(String id, String name, String bg, String cardBg, String cardStroke,
                            String accent, String accent2, String textPrimary, String textSecondary,
                            String btnBg, boolean isLight) {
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
            this.isLight = isLight;
        }
    }

    public static final ThemePalette DAY_THEME = new ThemePalette(
            "daylight_high_contrast", "Dia (Alto Contraste)",
            "#E6ECF3", "#FFFFFF", "#B8C7D9",
            "#0066CC", "#D95F00", "#0B1220", "#475569", "#DCE5F0", true
    );

    public static final ThemePalette[] THEMES = new ThemePalette[]{
            new ThemePalette("neon_cyan", "Neon Cyan",
                    "#0A0E14", "#131A24", "#223044", "#00D4FF", "#FF9500", "#FFFFFF", "#8B9BB4", "#1B2433", false),
            new ThemePalette("sport_red", "Sport Red",
                    "#0D0A0B", "#1A1315", "#3D2024", "#FF3B30", "#FFB800", "#FFFFFF", "#B09A9D", "#291B1E", false),
            new ThemePalette("emerald_night", "Emerald Night",
                    "#08100E", "#101E1A", "#1E3A32", "#10B981", "#38BDF8", "#FFFFFF", "#8AA89E", "#172B25", false),
            new ThemePalette("gold_luxury", "Gold Luxury",
                    "#0C0B09", "#191713", "#3B3322", "#F59E0B", "#E2E8F0", "#FFFFFF", "#ACA28E", "#26221A", false)
    };

    private static final String PREFS = "regis_launcher_prefs";
    private final SharedPreferences prefs;

    public ThemeConfig(Context ctx) {
        this.prefs = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public ThemePalette getNightTheme() {
        String id = prefs.getString("theme_id", THEMES[0].id);
        for (ThemePalette t : THEMES) {
            if (t.id.equals(id)) return t;
        }
        return THEMES[0];
    }

    public ThemePalette getCurrent() {
        if (isCurrentlyDayMode()) {
            return DAY_THEME;
        }
        return getNightTheme();
    }

    public void setTheme(String id) {
        prefs.edit().putString("theme_id", id).apply();
    }

    public String getDayNightMode() {
        return prefs.getString("day_night_mode", DAY_NIGHT_NIGHT);
    }

    public void setDayNightMode(String mode) {
        prefs.edit().putString("day_night_mode", mode != null ? mode : DAY_NIGHT_AUTO).apply();
    }

    public boolean isCurrentlyDayMode() {
        String mode = getDayNightMode();
        if (DAY_NIGHT_DAY.equals(mode)) return true;
        if (DAY_NIGHT_NIGHT.equals(mode)) return false;
        // Auto mode: 06:00 to 17:59 = Day (high contrast), 18:00 to 05:59 = Night
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour >= 6 && hour < 18;
    }

    public String cycleDayNightMode() {
        String cur = getDayNightMode();
        String next;
        if (DAY_NIGHT_AUTO.equals(cur)) next = DAY_NIGHT_DAY;
        else if (DAY_NIGHT_DAY.equals(cur)) next = DAY_NIGHT_NIGHT;
        else next = DAY_NIGHT_AUTO;
        setDayNightMode(next);
        return next;
    }

    public String getDayNightPillLabel() {
        String mode = getDayNightMode();
        if (DAY_NIGHT_DAY.equals(mode)) return "☀ Dia";
        if (DAY_NIGHT_NIGHT.equals(mode)) return "☾ Noite";
        return isCurrentlyDayMode() ? "☀ Auto" : "☾ Auto";
    }

    public String getEffectiveStateKey() {
        return getCurrent().id + "|" + getDayNightMode() + "|" + (isCurrentlyDayMode() ? "D" : "N")
                + "|" + getSpeedoStyle() + "|" + getWallpaperPreset() + "|" + getHomeLayout();
    }

    public String getHomeLayout() {
        return prefs.getString("home_layout", LAYOUT_3_CARDS);
    }

    public void setHomeLayout(String layout) {
        String val = LAYOUT_2_CARDS.equals(layout) ? LAYOUT_2_CARDS : LAYOUT_3_CARDS;
        prefs.edit().putString("home_layout", val).apply();
    }

    public String getDualRightTab() {
        return prefs.getString("dual_right_tab", DUAL_TAB_AUDIO);
    }

    public void setDualRightTab(String tab) {
        String val = DUAL_TAB_VIDEO.equals(tab) ? DUAL_TAB_VIDEO : DUAL_TAB_AUDIO;
        prefs.edit().putString("dual_right_tab", val).apply();
    }

    public ThemePalette cycleNext() {
        ThemePalette cur = getNightTheme();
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
