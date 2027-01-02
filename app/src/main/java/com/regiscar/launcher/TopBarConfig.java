package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.HashSet;
import java.util.Set;

/**
 * Controls which optional system shortcut pills are displayed in the Home Screen top bar.
 * Note: "Config." and the Clock are always pinned visible so the user can never lose access to settings.
 * Synchronized per Driver Profile via exportHiddenCsv() / importHiddenCsv().
 */
public class TopBarConfig {
    public static final String KEY_CLOUD = "cloud_account";
    public static final String KEY_VOICE = "voice_cmd";
    public static final String KEY_QUICK_ACTIONS = "quick_actions";
    public static final String KEY_HUD_NIGHT = "hud_night";
    public static final String KEY_SCREEN_OFF = "screen_off";
    public static final String KEY_BRIGHTNESS = "brightness";
    public static final String KEY_CLEAR_RAM = "clear_ram";
    public static final String KEY_POWER_OFF = "power_off";
    public static final String KEY_QR = "qr";
    public static final String KEY_VALET = "valet";
    public static final String KEY_DRIVER = "driver";
    public static final String KEY_WEATHER = "weather";
    public static final String KEY_DAY_NIGHT = "day_night";
    public static final String KEY_BORDO = "bordo";
    public static final String KEY_UPDATES = "updates";
    public static final String KEY_DATE = "date";

    public static class ShortcutItem {
        public final String key;
        public final String label;
        public final boolean defaultVisible;

        public ShortcutItem(String key, String label, boolean defaultVisible) {
            this.key = key;
            this.label = label;
            this.defaultVisible = defaultVisible;
        }
    }

    public static final ShortcutItem[] ALL_ITEMS = new ShortcutItem[]{
            new ShortcutItem(KEY_CLOUD, "☁ Conta Google", true),
            new ShortcutItem(KEY_VOICE, "🎤 Comando de Voz", true),
            new ShortcutItem(KEY_CLEAR_RAM, "🧹 Limpar RAM", true),
            new ShortcutItem(KEY_SCREEN_OFF, "🌙 Tela Off", true),
            new ShortcutItem(KEY_BRIGHTNESS, "☀ Brilho", true),
            new ShortcutItem(KEY_QUICK_ACTIONS, "☰ Ações Rápidas", true),
            new ShortcutItem(KEY_HUD_NIGHT, "🌙 HUD Noturno", true),
            new ShortcutItem(KEY_POWER_OFF, "Desligar", true),
            new ShortcutItem(KEY_QR, "QR Celular", true),
            new ShortcutItem(KEY_VALET, "Manobrista (Manob.)", true),
            new ShortcutItem(KEY_DRIVER, "Perfil Motorista", true),
            new ShortcutItem(KEY_WEATHER, "Clima", true),
            new ShortcutItem(KEY_DAY_NIGHT, "Dia / Noite", true),
            new ShortcutItem(KEY_BORDO, "Bordo / Trajeto", true),
            new ShortcutItem(KEY_UPDATES, "Atualizar (GitHub)", true),
            new ShortcutItem(KEY_DATE, "Data", true)
    };

    private static final String PREFS = "regiscar_topbar_prefs";
    private static final String KEY_HIDDEN_CSV = "hidden_shortcuts_csv";

    private final SharedPreferences prefs;

    public TopBarConfig(Context ctx) {
        this.prefs = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean isVisible(String key) {
        if (TextUtils.isEmpty(key)) return true;
        Set<String> hidden = getHiddenSet();
        return !hidden.contains(key);
    }

    public void setVisible(String key, boolean visible) {
        if (TextUtils.isEmpty(key)) return;
        Set<String> hidden = getHiddenSet();
        if (visible) hidden.remove(key);
        else hidden.add(key);
        saveHiddenSet(hidden);
    }

    public void applyPresetAll() {
        prefs.edit().putString(KEY_HIDDEN_CSV, "").apply();
    }

    public void applyPresetEssentials() {
        // Keeps: HUD Noturno, Brilho, Motorista, Dia/Noite, Bordo, Atualizar, Data (hides ScreenOff, RAM, Power, QR, Valet, Weather)
        Set<String> hidden = new HashSet<>();
        hidden.add(KEY_SCREEN_OFF);
        hidden.add(KEY_CLEAR_RAM);
        hidden.add(KEY_POWER_OFF);
        hidden.add(KEY_QR);
        hidden.add(KEY_VALET);
        hidden.add(KEY_WEATHER);
        saveHiddenSet(hidden);
    }

    public void applyPresetMinimal() {
        // Keeps only: Motorista, Dia/Noite, Data (+ pinned Config. & Clock)
        Set<String> hidden = new HashSet<>();
        for (ShortcutItem it : ALL_ITEMS) {
            if (!KEY_DRIVER.equals(it.key) && !KEY_DAY_NIGHT.equals(it.key) && !KEY_DATE.equals(it.key)) {
                hidden.add(it.key);
            }
        }
        saveHiddenSet(hidden);
    }

    public String exportHiddenCsv() {
        return prefs.getString(KEY_HIDDEN_CSV, "");
    }

    public void importHiddenCsv(String csv) {
        prefs.edit().putString(KEY_HIDDEN_CSV, csv == null ? "" : csv.trim()).apply();
    }

    public String getStateSignature() {
        return exportHiddenCsv();
    }

    public int countVisible() {
        int c = 0;
        for (ShortcutItem it : ALL_ITEMS) {
            if (isVisible(it.key)) c++;
        }
        return c;
    }

    private Set<String> getHiddenSet() {
        Set<String> set = new HashSet<>();
        String csv = prefs.getString(KEY_HIDDEN_CSV, "");
        if (!TextUtils.isEmpty(csv)) {
            for (String part : csv.split(",")) {
                String k = part.trim();
                if (!k.isEmpty()) set.add(k);
            }
        }
        return set;
    }

    private void saveHiddenSet(Set<String> set) {
        StringBuilder sb = new StringBuilder();
        for (String k : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(k);
        }
        prefs.edit().putString(KEY_HIDDEN_CSV, sb.toString()).apply();
    }
}
