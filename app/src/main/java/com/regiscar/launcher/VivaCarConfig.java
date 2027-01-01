package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/**
 * Stores the "Monte o Seu Carro" configuration for Skin 3 (Garagem Viva):
 * - Style: ORIGINAL vs REBAIXADO
 * - Paint Color: Original + 13 glossy automotive paint presets + custom RGB
 * - Headlights & Fog Lights: 0 = Off, 1 = Farol Baixo, 2 = Farol Alto + Milha
 */
public class VivaCarConfig {
    private static final String PREFS = "regiscar_viva_car_prefs";
    private static final String KEY_STYLE = "viva_style";
    private static final String KEY_COLOR_ID = "viva_color_id";
    private static final String KEY_CUSTOM_COLOR = "viva_custom_color";
    private static final String KEY_LIGHT_MODE = "viva_light_mode";

    public static final String STYLE_ORIGINAL = "original";
    public static final String STYLE_REBAIXADO = "rebaixado";

    public static final int LIGHT_OFF = 0;
    public static final int LIGHT_LOW = 1;
    public static final int LIGHT_FULL_FOG = 2;

    public static class PaintOption {
        public final String id;
        public final String label;
        public final int swatchColor;
        public final boolean isRainbow;

        public PaintOption(String id, String label, int swatchColor, boolean isRainbow) {
            this.id = id;
            this.label = label;
            this.swatchColor = swatchColor;
            this.isRainbow = isRainbow;
        }
    }

    public static final PaintOption[] SWATCHES = new PaintOption[]{
            new PaintOption("original",     "Original",          Color.parseColor("#22C55E"), false),
            new PaintOption("branco",       "Branco Pérola",     Color.parseColor("#F1F5F9"), false),
            new PaintOption("prata",        "Prata Metálico",    Color.parseColor("#CBD5E1"), false),
            new PaintOption("grafite",      "Cinza Grafite",     Color.parseColor("#64748B"), false),
            new PaintOption("preto",        "Preto Ônix",        Color.parseColor("#181C24"), false),
            new PaintOption("vermelho",     "Vermelho Sport",    Color.parseColor("#DC2626"), false),
            new PaintOption("azul_royal",   "Azul Royal",        Color.parseColor("#2563EB"), false),
            new PaintOption("azul_celeste", "Azul Celeste",      Color.parseColor("#38BDF8"), false),
            new PaintOption("verde",        "Verde Esmeralda",   Color.parseColor("#16A34A"), false),
            new PaintOption("amarelo",      "Amarelo Racing",    Color.parseColor("#EAB308"), false),
            new PaintOption("laranja",      "Laranja Sport",     Color.parseColor("#F97316"), false),
            new PaintOption("roxo",         "Roxo Metálico",     Color.parseColor("#8B5CF6"), false),
            new PaintOption("rosa",         "Rosa Pink",         Color.parseColor("#EC4899"), false),
            new PaintOption("custom",       "Personalizada",     Color.parseColor("#00D4FF"), true)
    };

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getStyle(Context ctx) {
        return prefs(ctx).getString(KEY_STYLE, STYLE_ORIGINAL);
    }

    public static boolean isRebaixado(Context ctx) {
        return STYLE_REBAIXADO.equals(getStyle(ctx));
    }

    public static void setStyle(Context ctx, String style) {
        prefs(ctx).edit().putString(KEY_STYLE, STYLE_REBAIXADO.equals(style) ? STYLE_REBAIXADO : STYLE_ORIGINAL).apply();
    }

    public static String getColorId(Context ctx) {
        return prefs(ctx).getString(KEY_COLOR_ID, "original");
    }

    public static void setColorId(Context ctx, String colorId) {
        prefs(ctx).edit().putString(KEY_COLOR_ID, colorId != null ? colorId : "original").apply();
    }

    public static int getCustomColor(Context ctx) {
        return prefs(ctx).getInt(KEY_CUSTOM_COLOR, Color.parseColor("#00D4FF"));
    }

    public static void setCustomColor(Context ctx, int color) {
        prefs(ctx).edit().putInt(KEY_CUSTOM_COLOR, color).putString(KEY_COLOR_ID, "custom").apply();
    }

    public static int getActivePaintColor(Context ctx) {
        String id = getColorId(ctx);
        if ("original".equals(id)) return 0; // 0 = use car's original paint
        if ("custom".equals(id)) return getCustomColor(ctx);
        for (PaintOption o : SWATCHES) {
            if (o.id.equals(id)) return o.swatchColor;
        }
        return 0;
    }

    public static String getActiveColorLabel(Context ctx) {
        String id = getColorId(ctx);
        for (PaintOption o : SWATCHES) {
            if (o.id.equals(id)) return o.label;
        }
        return "Original";
    }

    public static int getLightMode(Context ctx) {
        return prefs(ctx).getInt(KEY_LIGHT_MODE, LIGHT_LOW);
    }

    public static void setLightMode(Context ctx, int mode) {
        int m = Math.max(LIGHT_OFF, Math.min(LIGHT_FULL_FOG, mode));
        prefs(ctx).edit().putInt(KEY_LIGHT_MODE, m).apply();
    }

    public static int cycleLightMode(Context ctx) {
        int next = (getLightMode(ctx) + 1) % 3;
        setLightMode(ctx, next);
        return next;
    }

    public static String getLightModeLabel(int mode) {
        if (mode == LIGHT_LOW) return "Farol Baixo";
        if (mode == LIGHT_FULL_FOG) return "Farol + Milha";
        return "Desligado";
    }
}
