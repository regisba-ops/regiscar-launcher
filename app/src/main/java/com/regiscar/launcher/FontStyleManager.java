package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Environment;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Global Typography & Style Engine for REGISCAR Launcher:
 * - Separate percentage scaling for Information text (80%..150%) and Icon labels (80%..150%)
 * - Selectable font families (Modern, Condensed, Light, Bold Sport, Digital Mono, Classic Serif)
 * - Selectable text color accents with automatic contrast protection (safe on Day/Night & colored buttons)
 * - Built-in 1-tap Style Presets + User Custom Saved Styles!
 */
public class FontStyleManager {
    private static final String PREFS = "regiscar_font_style_prefs";

    // Unique View tag keys (must use 0x7Fxxxxxx application resource ID space on Android!)
    private static final int TAG_BASE_SIZE_PX = 0x7F0A1001;
    private static final int TAG_BASE_COLOR = 0x7F0A1002;
    private static final int TAG_BASE_BOLD = 0x7F0A1003;
    private static final int TAG_ROLE = 0x7F0A1004;

    public static final String ROLE_INFO = "info";
    public static final String ROLE_ICON = "icon";
    public static final String ROLE_NO_COLOR = "no_color";
    public static final String ROLE_TOPBAR = "topbar";
    public static final String ROLE_PREVIEW_FONT = "preview_font";

    // Font family IDs
    public static final String FONT_MODERN = "modern";
    public static final String FONT_CONDENSED = "condensed";
    public static final String FONT_LIGHT = "light";
    public static final String FONT_BOLD_SPORT = "bold_sport";
    public static final String FONT_DIGITAL = "digital";
    public static final String FONT_SERIF = "serif";

    // Text color preset IDs
    public static final String COLOR_AUTO = "auto";
    public static final String COLOR_WHITE = "white";
    public static final String COLOR_CYAN = "cyan";
    public static final String COLOR_AMBER = "amber";
    public static final String COLOR_EMERALD = "emerald";
    public static final String COLOR_YELLOW = "yellow";
    public static final String COLOR_RED = "red";

    public static final int[] QUICK_SCALES = new int[]{85, 100, 115, 130, 145};

    public static class FontOption {
        public final String id;
        public final String label;
        public FontOption(String id, String label) { this.id = id; this.label = label; }
    }

    public static class ColorOption {
        public final String id;
        public final String label;
        public final int darkPrimary;
        public final int darkSecondary;
        public final int lightPrimary;
        public final int lightSecondary;

        public ColorOption(String id, String label, String dp, String ds, String lp, String ls) {
            this.id = id;
            this.label = label;
            this.darkPrimary = Color.parseColor(dp);
            this.darkSecondary = Color.parseColor(ds);
            this.lightPrimary = Color.parseColor(lp);
            this.lightSecondary = Color.parseColor(ls);
        }
    }

    public static class TypographyStyle {
        public final String id;
        public final String name;
        public final String fontFamily;
        public final String textColorId;
        public final int infoScalePct;
        public final int iconScalePct;
        public final boolean isCustom;

        public TypographyStyle(String id, String name, String fontFamily, String textColorId,
                               int infoScalePct, int iconScalePct, boolean isCustom) {
            this.id = id;
            this.name = name;
            this.fontFamily = fontFamily;
            this.textColorId = textColorId;
            this.infoScalePct = clampPct(infoScalePct);
            this.iconScalePct = clampPct(iconScalePct);
            this.isCustom = isCustom;
        }
    }

    public static final FontOption[] FONT_OPTIONS = new FontOption[]{
            new FontOption(FONT_MODERN, "Moderna"),
            new FontOption(FONT_CONDENSED, "Compacta"),
            new FontOption(FONT_LIGHT, "Fina / Leve"),
            new FontOption(FONT_BOLD_SPORT, "Esportiva Forte"),
            new FontOption(FONT_DIGITAL, "Digital Painel"),
            new FontOption(FONT_SERIF, "Clássica")
    };

    public static final ColorOption[] COLOR_OPTIONS = new ColorOption[]{
            new ColorOption(COLOR_AUTO, "Do Tema", "#FFFFFF", "#8B9BB4", "#0B1220", "#475569"),
            new ColorOption(COLOR_WHITE, "Branco Puro", "#FFFFFF", "#CBD5E1", "#0F172A", "#334155"),
            new ColorOption(COLOR_CYAN, "Azul Gelo", "#E0F7FF", "#67E8F9", "#0369A1", "#0284C7"),
            new ColorOption(COLOR_AMBER, "Âmbar", "#FFF3D6", "#FBBF24", "#B45309", "#D97706"),
            new ColorOption(COLOR_EMERALD, "Verde Neon", "#E6FFF2", "#34D399", "#047857", "#059669"),
            new ColorOption(COLOR_YELLOW, "Amarelo Sol", "#FFFDE7", "#FFD600", "#854D0E", "#A16207"),
            new ColorOption(COLOR_RED, "Vermelho GT", "#FFE8EC", "#FB7185", "#BE123C", "#E11D48")
    };

    public static final TypographyStyle[] BUILTIN_STYLES = new TypographyStyle[]{
            new TypographyStyle("padrao", "Padrão REGISCAR", FONT_MODERN, COLOR_AUTO, 100, 100, false),
            new TypographyStyle("leitura_max", "Leitura Máxima (+30%)", FONT_CONDENSED, COLOR_WHITE, 130, 130, false),
            new TypographyStyle("esportivo_gt", "Esportivo GT", FONT_BOLD_SPORT, COLOR_RED, 115, 110, false),
            new TypographyStyle("digital_painel", "Painel Digital", FONT_DIGITAL, COLOR_CYAN, 110, 105, false),
            new TypographyStyle("classico", "Clássico Executivo", FONT_SERIF, COLOR_AMBER, 110, 105, false),
            new TypographyStyle("sol_forte", "Alto Contraste Sol", FONT_CONDENSED, COLOR_YELLOW, 125, 125, false)
    };

    private final Context ctx;
    private final SharedPreferences prefs;

    public FontStyleManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int clampPct(int pct) {
        return Math.max(80, Math.min(150, pct));
    }

    public String getFontFamily() {
        return prefs.getString("font_family", FONT_MODERN);
    }

    public void setFontFamily(String family) {
        prefs.edit().putString("font_family", TextUtils.isEmpty(family) ? FONT_MODERN : family)
                .putString("active_style_name", "Personalizado").apply();
        exportSyncJson();
    }

    public String getTextColorId() {
        return prefs.getString("text_color_id", COLOR_AUTO);
    }

    public void setTextColorId(String colorId) {
        prefs.edit().putString("text_color_id", TextUtils.isEmpty(colorId) ? COLOR_AUTO : colorId)
                .putString("active_style_name", "Personalizado").apply();
        exportSyncJson();
    }

    public int getInfoScalePct() {
        return clampPct(prefs.getInt("info_scale_pct", 100));
    }

    public void setInfoScalePct(int pct) {
        prefs.edit().putInt("info_scale_pct", clampPct(pct))
                .putString("active_style_name", "Personalizado").apply();
        exportSyncJson();
    }

    public int getIconScalePct() {
        return clampPct(prefs.getInt("icon_scale_pct", 100));
    }

    public void setIconScalePct(int pct) {
        prefs.edit().putInt("icon_scale_pct", clampPct(pct))
                .putString("active_style_name", "Personalizado").apply();
        exportSyncJson();
    }

    public String getActiveStyleName() {
        return prefs.getString("active_style_name", "Padrão REGISCAR");
    }

    public String getStateSignature() {
        return getFontFamily() + "|" + getTextColorId() + "|" + getInfoScalePct() + "|" + getIconScalePct();
    }

    public void applyValues(String fontFamily, String textColorId, int infoPct, int iconPct, String styleName) {
        prefs.edit()
                .putString("font_family", TextUtils.isEmpty(fontFamily) ? FONT_MODERN : fontFamily)
                .putString("text_color_id", TextUtils.isEmpty(textColorId) ? COLOR_AUTO : textColorId)
                .putInt("info_scale_pct", clampPct(infoPct))
                .putInt("icon_scale_pct", clampPct(iconPct))
                .putString("active_style_name", TextUtils.isEmpty(styleName) ? "Personalizado" : styleName)
                .apply();
        exportSyncJson();
    }

    public void applyStyle(TypographyStyle s) {
        if (s == null) return;
        applyValues(s.fontFamily, s.textColorId, s.infoScalePct, s.iconScalePct, s.name);
    }

    public List<TypographyStyle> getCustomStyles() {
        List<TypographyStyle> list = new ArrayList<>();
        String raw = prefs.getString("custom_styles_json", "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                list.add(new TypographyStyle(
                        o.optString("id", "custom_" + i),
                        o.optString("name", "Estilo " + (i + 1)),
                        o.optString("font", FONT_MODERN),
                        o.optString("color", COLOR_AUTO),
                        o.optInt("infoPct", 100),
                        o.optInt("iconPct", 100),
                        true));
            }
        } catch (Exception ignored) {}
        return list;
    }

    public List<TypographyStyle> getAllStyles() {
        List<TypographyStyle> all = new ArrayList<>();
        for (TypographyStyle s : BUILTIN_STYLES) all.add(s);
        all.addAll(getCustomStyles());
        return all;
    }

    public TypographyStyle saveCurrentAsCustomStyle(String name) {
        String cleanName = (name == null || name.trim().isEmpty()) ? "Meu Estilo" : name.trim();
        List<TypographyStyle> customs = getCustomStyles();
        String id = "custom_" + System.currentTimeMillis();
        TypographyStyle created = new TypographyStyle(
                id, cleanName, getFontFamily(), getTextColorId(), getInfoScalePct(), getIconScalePct(), true);
        customs.add(created);
        persistCustomStyles(customs);
        prefs.edit().putString("active_style_name", cleanName).apply();
        return created;
    }

    public void deleteCustomStyle(String styleId) {
        List<TypographyStyle> customs = getCustomStyles();
        List<TypographyStyle> kept = new ArrayList<>();
        for (TypographyStyle s : customs) {
            if (!s.id.equals(styleId)) kept.add(s);
        }
        persistCustomStyles(kept);
    }

    private void persistCustomStyles(List<TypographyStyle> customs) {
        try {
            JSONArray arr = new JSONArray();
            for (TypographyStyle s : customs) {
                JSONObject o = new JSONObject();
                o.put("id", s.id);
                o.put("name", s.name);
                o.put("font", s.fontFamily);
                o.put("color", s.textColorId);
                o.put("infoPct", s.infoScalePct);
                o.put("iconPct", s.iconScalePct);
                arr.put(o);
            }
            prefs.edit().putString("custom_styles_json", arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static ColorOption findColorOption(String id) {
        for (ColorOption c : COLOR_OPTIONS) {
            if (c.id.equals(id)) return c;
        }
        return COLOR_OPTIONS[0];
    }

    public static String getFontLabel(String id) {
        for (FontOption f : FONT_OPTIONS) {
            if (f.id.equals(id)) return f.label;
        }
        return "Moderna";
    }

    public Typeface resolveTypeface(boolean originallyBold) {
        return resolveTypefaceForFamily(getFontFamily(), originallyBold);
    }

    public static Typeface resolveTypefaceForFamily(String fam, boolean originallyBold) {
        int style = (originallyBold || FONT_BOLD_SPORT.equals(fam)) ? Typeface.BOLD : Typeface.NORMAL;
        if (FONT_CONDENSED.equals(fam)) {
            return Typeface.create("sans-serif-condensed", style);
        } else if (FONT_LIGHT.equals(fam)) {
            return Typeface.create("sans-serif-light", originallyBold ? Typeface.BOLD : Typeface.NORMAL);
        } else if (FONT_BOLD_SPORT.equals(fam)) {
            return Typeface.create("sans-serif-medium", Typeface.BOLD);
        } else if (FONT_DIGITAL.equals(fam)) {
            return Typeface.create(Typeface.MONOSPACE, style);
        } else if (FONT_SERIF.equals(fam)) {
            return Typeface.create(Typeface.SERIF, style);
        }
        return Typeface.create(Typeface.SANS_SERIF, style);
    }

    /** Marks a TextView/Button so applyToTree keeps its own preview typeface untouched. */
    public static void markPreserveFont(View v) {
        if (v != null) v.setTag(TAG_ROLE, ROLE_PREVIEW_FONT);
    }

    /** Marks a TextView as an icon label (Dock, All Apps, Radio Favs) so it uses Icon % scale. */
    public static void markAsIconLabel(View v) {
        if (v != null) v.setTag(TAG_ROLE, ROLE_ICON);
    }

    /** Marks a TextView to keep its original semantic/button text color untouched. */
    public static void markPreserveColor(View v) {
        if (v != null) v.setTag(TAG_ROLE, ROLE_NO_COLOR);
    }

    /** Marks a top-bar pill/label so its scale is responsively capped (max 118%) and never clips Config/Clock. */
    public static void markAsTopBarItem(View v) {
        if (v != null) v.setTag(TAG_ROLE, ROLE_TOPBAR);
    }

    /**
     * Recursively applies font family, separate Information/Icon percentage scales, and safe text color
     * to every TextView / Button inside the given view hierarchy without ever compounding scale!
     */
    public void applyToTree(View root, boolean isLightTheme) {
        if (root == null) return;
        float infoFactor = getInfoScalePct() / 100f;
        float iconFactor = getIconScalePct() / 100f;
        String colorId = getTextColorId();
        ColorOption colOpt = findColorOption(colorId);
        boolean customColor = !COLOR_AUTO.equals(colorId);
        applyRecursive(root, infoFactor, iconFactor, customColor, colOpt, isLightTheme);
    }

    private void applyRecursive(View v, float infoFactor, float iconFactor,
                                boolean customColor, ColorOption colOpt, boolean isLightTheme) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            // Capture original base metrics only once
            Object baseSzObj = tv.getTag(TAG_BASE_SIZE_PX);
            float basePx;
            if (baseSzObj instanceof Float) {
                basePx = (Float) baseSzObj;
            } else {
                basePx = tv.getTextSize();
                tv.setTag(TAG_BASE_SIZE_PX, basePx);
            }

            Object baseColObj = tv.getTag(TAG_BASE_COLOR);
            int baseColor;
            if (baseColObj instanceof Integer) {
                baseColor = (Integer) baseColObj;
            } else {
                baseColor = tv.getCurrentTextColor();
                tv.setTag(TAG_BASE_COLOR, baseColor);
            }

            Object baseBoldObj = tv.getTag(TAG_BASE_BOLD);
            boolean baseBold;
            if (baseBoldObj instanceof Boolean) {
                baseBold = (Boolean) baseBoldObj;
            } else {
                Typeface curTf = tv.getTypeface();
                baseBold = curTf != null && curTf.isBold();
                tv.setTag(TAG_BASE_BOLD, baseBold);
            }

            Object roleObj = tv.getTag(TAG_ROLE);
            String role = roleObj instanceof String ? (String) roleObj : ROLE_INFO;

            float factor;
            if (ROLE_ICON.equals(role)) {
                factor = iconFactor;
            } else if (ROLE_TOPBAR.equals(role)) {
                factor = Math.max(0.85f, Math.min(1.18f, infoFactor));
            } else {
                factor = infoFactor;
            }
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, basePx * factor);
            if (!ROLE_PREVIEW_FONT.equals(role)) {
                tv.setTypeface(resolveTypeface(baseBold));
            }

            // Smart contrast-safe text coloring
            if (!ROLE_NO_COLOR.equals(role)) {
                if (customColor) {
                    double lum = relativeLuminance(baseColor);
                    if (isLightTheme) {
                        // In Day mode, only recolor dark texts (never white text on colored accent buttons!)
                        if (lum < 0.45) {
                            tv.setTextColor(lum < 0.12 ? colOpt.lightPrimary : colOpt.lightSecondary);
                        }
                    } else {
                        // In Night mode, skip dark texts rendered on bright accent buttons (cyan/green/orange)
                        if (lum >= 0.25) {
                            tv.setTextColor(lum >= 0.72 ? colOpt.darkPrimary : colOpt.darkSecondary);
                        }
                    }
                } else {
                    tv.setTextColor(baseColor);
                }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                applyRecursive(vg.getChildAt(i), infoFactor, iconFactor, customColor, colOpt, isLightTheme);
            }
        }
    }

    private static double relativeLuminance(int color) {
        double r = Color.red(color) / 255.0;
        double g = Color.green(color) / 255.0;
        double b = Color.blue(color) / 255.0;
        return 0.299 * r + 0.587 * g + 0.114 * b;
    }

    private void exportSyncJson() {
        try {
            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            if (!dir.exists()) dir.mkdirs();
            JSONObject o = new JSONObject();
            o.put("fontFamily", getFontFamily());
            o.put("textColorId", getTextColorId());
            o.put("infoScalePct", getInfoScalePct());
            o.put("iconScalePct", getIconScalePct());
            o.put("activeStyleName", getActiveStyleName());
            FileOutputStream fos = new FileOutputStream(new File(dir, "font_style.json"));
            fos.write(o.toString(2).getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {}
    }
}
