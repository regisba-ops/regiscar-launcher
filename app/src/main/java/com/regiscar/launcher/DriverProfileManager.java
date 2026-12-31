package com.regiscar.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Environment;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * 1-Tap Driver Profiles Manager for REGISCAR Launcher:
 * Saves and restores per-driver personalization automatically when switching:
 * - Garage Car model & custom paint color
 * - Theme, Day/Night mode, Speedometer style, Wallpaper & Home Layout (2 vs 3 cards)
 * - Font Family, Text Color, Information % scale & Icon % scale (FontStyleManager)
 * - Dock shortcut count (3/6/9/12) + all 12 dock apps
 * - Preferred Audio & Left Card tab + Dual Right tab
 * - Speed limit / Voice Assistant & Radar Alert preferences
 * - Home Radio Favorites (6 slots in /sdcard/K4811/radio/home_favorites.json)
 */
public class DriverProfileManager {
    private static final String PREFS = "regiscar_driver_profiles_prefs";
    private static final String KEY_PROFILES_JSON = "profiles_json_v1";
    private static final String KEY_ACTIVE_ID = "active_profile_id";

    public static class DriverProfile {
        public String id;
        public String name;
        public String photoPath = "";
        public String carId;
        public String carColorId;
        public String themeId;
        public String dayNightMode;
        public String speedoStyle;
        public String wallpaperPreset;
        public String homeLayout;
        public String dualRightTab;
        public String fontFamily;
        public String textColorId;
        public int infoScalePct = 100;
        public int iconScalePct = 100;
        public String fontStyleName;
        public int dockSlotCount = 12;
        public List<String> dockPackages = new ArrayList<>();
        public String leftMode;
        public String audioMode;
        public boolean voiceEnabled = true;
        public int speedLimitKmh = 110;
        public boolean radarAlertsEnabled = true;
        public String homeRadioFavsJson = "";
        public String topBarHiddenCsv = "";
        public String skinId = SkinConfig.SKIN_CLASSIC;
        public boolean floatingBarEnabled = false;
        public boolean floatingBarOnLeft = false;

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("name", name);
                o.put("photoPath", photoPath == null ? "" : photoPath);
                o.put("carId", carId);
                o.put("carColorId", carColorId);
                o.put("themeId", themeId);
                o.put("dayNightMode", dayNightMode);
                o.put("speedoStyle", speedoStyle);
                o.put("wallpaperPreset", wallpaperPreset);
                o.put("homeLayout", homeLayout);
                o.put("dualRightTab", dualRightTab);
                o.put("fontFamily", fontFamily);
                o.put("textColorId", textColorId);
                o.put("infoScalePct", infoScalePct);
                o.put("iconScalePct", iconScalePct);
                o.put("fontStyleName", fontStyleName);
                o.put("dockSlotCount", dockSlotCount);
                JSONArray da = new JSONArray();
                for (String p : dockPackages) da.put(p == null ? "" : p);
                o.put("dockPackages", da);
                o.put("leftMode", leftMode);
                o.put("audioMode", audioMode);
                o.put("voiceEnabled", voiceEnabled);
                o.put("speedLimitKmh", speedLimitKmh);
                o.put("radarAlertsEnabled", radarAlertsEnabled);
                o.put("homeRadioFavsJson", homeRadioFavsJson == null ? "" : homeRadioFavsJson);
                o.put("topBarHiddenCsv", topBarHiddenCsv == null ? "" : topBarHiddenCsv);
                o.put("skinId", skinId == null ? SkinConfig.SKIN_CLASSIC : skinId);
                o.put("floatingBarEnabled", floatingBarEnabled);
                o.put("floatingBarOnLeft", floatingBarOnLeft);
            } catch (Exception ignored) {}
            return o;
        }

        public static DriverProfile fromJson(JSONObject o) {
            DriverProfile p = new DriverProfile();
            p.id = o.optString("id", "motorista_1");
            p.name = o.optString("name", "Motorista 1");
            p.photoPath = o.optString("photoPath", "");
            p.carId = o.optString("carId", CarCatalog.DEFAULT_CAR_ID);
            p.carColorId = o.optString("carColorId", CarPaintRecolorer.COLOR_ORIGINAL);
            p.themeId = o.optString("themeId", ThemeConfig.THEMES[0].id);
            p.dayNightMode = o.optString("dayNightMode", ThemeConfig.DAY_NIGHT_NIGHT);
            p.speedoStyle = o.optString("speedoStyle", SpeedometerView.STYLE_DIGITAL);
            p.wallpaperPreset = o.optString("wallpaperPreset", "theme");
            p.homeLayout = o.optString("homeLayout", ThemeConfig.LAYOUT_3_CARDS);
            p.dualRightTab = o.optString("dualRightTab", ThemeConfig.DUAL_TAB_AUDIO);
            p.fontFamily = o.optString("fontFamily", FontStyleManager.FONT_MODERN);
            p.textColorId = o.optString("textColorId", FontStyleManager.COLOR_AUTO);
            p.infoScalePct = FontStyleManager.clampPct(o.optInt("infoScalePct", 100));
            p.iconScalePct = FontStyleManager.clampPct(o.optInt("iconScalePct", 100));
            p.fontStyleName = o.optString("fontStyleName", "Padrão REGISCAR");
            p.dockSlotCount = o.optInt("dockSlotCount", AppRegistry.DOCK_SLOTS);
            JSONArray da = o.optJSONArray("dockPackages");
            if (da != null) {
                for (int i = 0; i < da.length(); i++) p.dockPackages.add(da.optString(i, ""));
            }
            p.leftMode = o.optString("leftMode", MediaSlotConfig.LEFT_CAR);
            p.audioMode = o.optString("audioMode", MediaSlotConfig.AUDIO_RADIO);
            p.skinId = o.optString("skinId", SkinConfig.SKIN_CLASSIC);
            p.floatingBarEnabled = o.optBoolean("floatingBarEnabled", false);
            p.floatingBarOnLeft = o.optBoolean("floatingBarOnLeft", false);
            p.voiceEnabled = o.optBoolean("voiceEnabled", true);
            p.speedLimitKmh = o.optInt("speedLimitKmh", 110);
            p.radarAlertsEnabled = o.optBoolean("radarAlertsEnabled", true);
            p.homeRadioFavsJson = o.optString("homeRadioFavsJson", "");
            p.topBarHiddenCsv = o.optString("topBarHiddenCsv", "");
            return p;
        }
    }

    private final Context ctx;
    private final SharedPreferences prefs;

    public DriverProfileManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureDefaultProfiles();
    }

    private void ensureDefaultProfiles() {
        if (prefs.contains(KEY_PROFILES_JSON)) return;

        // Profile 1: exact snapshot of current user setup so nothing changes unexpectedly!
        DriverProfile p1 = captureCurrentAsProfile("motorista_1", "Motorista 1");

        // Profile 2: Comfortable readable Emerald theme + 6 shortcuts
        DriverProfile p2 = captureCurrentAsProfile("motorista_2", "Motorista 2");
        p2.themeId = "emerald_night";
        p2.fontFamily = FontStyleManager.FONT_CONDENSED;
        p2.textColorId = FontStyleManager.COLOR_WHITE;
        p2.infoScalePct = 115;
        p2.iconScalePct = 115;
        p2.fontStyleName = "Leitura Confortável";
        p2.dockSlotCount = 6;
        p2.speedLimitKmh = 100;

        // Profile 3: Highway / Road Trip Sport Red + Digital Panel + Radar Alerts ON
        DriverProfile p3 = captureCurrentAsProfile("estrada", "Estrada");
        p3.themeId = "sport_red";
        p3.fontFamily = FontStyleManager.FONT_DIGITAL;
        p3.textColorId = FontStyleManager.COLOR_AUTO;
        p3.infoScalePct = 115;
        p3.iconScalePct = 105;
        p3.fontStyleName = "Painel Digital";
        p3.homeLayout = ThemeConfig.LAYOUT_2_CARDS;
        p3.dockSlotCount = 6;
        p3.speedLimitKmh = 110;
        p3.radarAlertsEnabled = true;

        List<DriverProfile> defaults = new ArrayList<>();
        defaults.add(p1);
        defaults.add(p2);
        defaults.add(p3);
        saveProfilesList(defaults);
        prefs.edit().putString(KEY_ACTIVE_ID, p1.id).apply();
    }

    public List<DriverProfile> getAllProfiles() {
        List<DriverProfile> out = new ArrayList<>();
        String raw = prefs.getString(KEY_PROFILES_JSON, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(DriverProfile.fromJson(o));
            }
        } catch (Exception ignored) {}
        if (out.isEmpty()) {
            DriverProfile p1 = captureCurrentAsProfile("motorista_1", "Motorista 1");
            out.add(p1);
            saveProfilesList(out);
            prefs.edit().putString(KEY_ACTIVE_ID, p1.id).apply();
        }
        return out;
    }

    public String getActiveProfileId() {
        return prefs.getString(KEY_ACTIVE_ID, "motorista_1");
    }

    public DriverProfile getActiveProfile() {
        String id = getActiveProfileId();
        List<DriverProfile> all = getAllProfiles();
        for (DriverProfile p : all) {
            if (p.id.equals(id)) return p;
        }
        return all.get(0);
    }

    /** Captures all current launcher settings into a DriverProfile snapshot. */
    public DriverProfile captureCurrentAsProfile(String id, String name) {
        ThemeConfig tc = new ThemeConfig(ctx);
        CarCatalog cc = new CarCatalog(ctx);
        AppRegistry ar = new AppRegistry(ctx);
        MediaSlotConfig ms = new MediaSlotConfig(ctx);
        FontStyleManager fm = new FontStyleManager(ctx);
        VoiceAssistant va = VoiceAssistant.getInstance(ctx);
        RadarManager rm = RadarManager.getInstance(ctx);

        DriverProfile p = new DriverProfile();
        p.id = id;
        p.name = name;
        CarCatalog.CarModel selCar = cc.getSelectedCar();
        p.carId = cc.getSelectedCarId();
        p.carColorId = selCar != null ? cc.getCarColorId(selCar) : CarPaintRecolorer.COLOR_ORIGINAL;
        p.themeId = tc.getNightTheme().id;
        p.dayNightMode = tc.getDayNightMode();
        p.speedoStyle = tc.getSpeedoStyle();
        p.wallpaperPreset = tc.getWallpaperPreset();
        p.homeLayout = tc.getHomeLayout();
        p.dualRightTab = tc.getDualRightTab();
        p.fontFamily = fm.getFontFamily();
        p.textColorId = fm.getTextColorId();
        p.infoScalePct = fm.getInfoScalePct();
        p.iconScalePct = fm.getIconScalePct();
        p.fontStyleName = fm.getActiveStyleName();
        p.dockSlotCount = ar.getDockSlotCount();
        p.dockPackages = new ArrayList<>();
        for (int i = 0; i < AppRegistry.DOCK_SLOTS; i++) {
            p.dockPackages.add(ar.getDockPackage(i));
        }
        p.leftMode = ms.getLeftMode();
        p.audioMode = ms.getAudioMode();
        p.voiceEnabled = va.isEnabled();
        p.speedLimitKmh = va.getSpeedLimitKmh();
        p.radarAlertsEnabled = rm.isRadarAlertsEnabled();
        p.homeRadioFavsJson = readRadioHomeFavsFile();
        p.topBarHiddenCsv = new TopBarConfig(ctx).exportHiddenCsv();
        p.skinId = SkinConfig.getActiveSkin(ctx);
        p.floatingBarEnabled = FloatingNavBarService.isEnabled(ctx);
        p.floatingBarOnLeft = FloatingNavBarService.isOnLeftSide(ctx);
        return p;
    }

    /** Saves current live launcher preferences back into the currently active profile. */
    public void saveCurrentStateToActiveProfile() {
        String activeId = getActiveProfileId();
        List<DriverProfile> all = getAllProfiles();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(activeId)) {
                DriverProfile snap = captureCurrentAsProfile(activeId, all.get(i).name);
                snap.photoPath = all.get(i).photoPath;
                all.set(i, snap);
                saveProfilesList(all);
                return;
            }
        }
    }

    /** Saves the outgoing profile, then activates & restores all settings of the target profile! */
    public DriverProfile switchToProfile(String targetId) {
        if (TextUtils.isEmpty(targetId)) return getActiveProfile();
        String currentId = getActiveProfileId();
        if (!targetId.equals(currentId)) {
            saveCurrentStateToActiveProfile();
        }
        List<DriverProfile> all = getAllProfiles();
        DriverProfile target = null;
        for (DriverProfile p : all) {
            if (p.id.equals(targetId)) { target = p; break; }
        }
        if (target == null) return getActiveProfile();

        applyProfileToSystem(target);
        prefs.edit().putString(KEY_ACTIVE_ID, target.id).apply();
        return target;
    }

    private void applyProfileToSystem(DriverProfile p) {
        ThemeConfig tc = new ThemeConfig(ctx);
        CarCatalog cc = new CarCatalog(ctx);
        AppRegistry ar = new AppRegistry(ctx);
        MediaSlotConfig ms = new MediaSlotConfig(ctx);
        FontStyleManager fm = new FontStyleManager(ctx);
        VoiceAssistant va = VoiceAssistant.getInstance(ctx);
        RadarManager rm = RadarManager.getInstance(ctx);

        if (!TextUtils.isEmpty(p.carId)) {
            cc.setSelectedCarId(p.carId);
            if (!TextUtils.isEmpty(p.carColorId)) {
                cc.setCarColorId(p.carId, p.carColorId);
            }
        }
        tc.setTheme(p.themeId);
        tc.setDayNightMode(p.dayNightMode);
        tc.setSpeedoStyle(p.speedoStyle);
        tc.setWallpaperPreset(p.wallpaperPreset);
        tc.setHomeLayout(p.homeLayout);
        tc.setDualRightTab(p.dualRightTab);

        fm.applyValues(p.fontFamily, p.textColorId, p.infoScalePct, p.iconScalePct, p.fontStyleName);

        ar.setDockSlotCount(p.dockSlotCount);
        if (p.dockPackages != null && !p.dockPackages.isEmpty()) {
            for (int i = 0; i < Math.min(AppRegistry.DOCK_SLOTS, p.dockPackages.size()); i++) {
                ar.setDockPackage(i, p.dockPackages.get(i));
            }
        }
        ms.setLeftMode(p.leftMode);
        ms.setAudioMode(p.audioMode);
        va.setEnabled(p.voiceEnabled);
        va.setSpeedLimitKmh(p.speedLimitKmh);
        rm.setRadarAlertsEnabled(p.radarAlertsEnabled);
        SkinConfig.setActiveSkin(ctx, p.skinId);
        if (FloatingNavBarService.isOnLeftSide(ctx) != p.floatingBarOnLeft) {
            FloatingNavBarService.toggleSide(ctx);
        }
        FloatingNavBarService.setEnabled(ctx, p.floatingBarEnabled);

        if (!TextUtils.isEmpty(p.homeRadioFavsJson)) {
            writeRadioHomeFavsFile(p.homeRadioFavsJson);
            try { ctx.sendBroadcast(new Intent("com.regiscar.radio.HOME_FAVS_CHANGED")); } catch (Exception ignored) {}
        }
        new TopBarConfig(ctx).importHiddenCsv(p.topBarHiddenCsv);
    }

    public DriverProfile createProfileFromCurrent(String name) {
        saveCurrentStateToActiveProfile();
        String cleanName = (name == null || name.trim().isEmpty()) ? "Novo Motorista" : name.trim();
        String id = "profile_" + System.currentTimeMillis();
        DriverProfile created = captureCurrentAsProfile(id, cleanName);
        List<DriverProfile> all = getAllProfiles();
        all.add(created);
        saveProfilesList(all);
        prefs.edit().putString(KEY_ACTIVE_ID, created.id).apply();
        return created;
    }

    public void renameProfile(String id, String newName) {
        if (TextUtils.isEmpty(id) || TextUtils.isEmpty(newName)) return;
        List<DriverProfile> all = getAllProfiles();
        for (DriverProfile p : all) {
            if (p.id.equals(id)) {
                p.name = newName.trim();
                break;
            }
        }
        saveProfilesList(all);
    }

    public boolean saveDriverPhotoFromUri(String profileId, Uri uri) {
        if (TextUtils.isEmpty(profileId) || uri == null) return false;
        InputStream is = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            is = ctx.getContentResolver().openInputStream(uri);
            if (is == null) return false;
            BitmapFactory.decodeStream(is, null, bounds);
            try { is.close(); } catch (Exception ignored) {}
            is = null;

            int sample = 1;
            while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) sample *= 2;
            BitmapFactory.Options dec = new BitmapFactory.Options();
            dec.inSampleSize = sample;
            is = ctx.getContentResolver().openInputStream(uri);
            if (is == null) return false;
            Bitmap raw = BitmapFactory.decodeStream(is, null, dec);
            if (raw == null) return false;
            try {
                return saveDriverPhotoBitmap(profileId, raw);
            } finally {
                if (!raw.isRecycled()) raw.recycle();
            }
        } catch (Throwable ignored) {
            return false;
        } finally {
            try { if (is != null) is.close(); } catch (Exception ignored) {}
        }
    }

    public boolean saveDriverPhotoBitmap(String profileId, Bitmap raw) {
        if (TextUtils.isEmpty(profileId) || raw == null) return false;
        Bitmap sq = null;
        Bitmap scaled = null;
        try {
            // Center-crop square 256x256 avatar
            int minSide = Math.min(raw.getWidth(), raw.getHeight());
            int x = Math.max(0, (raw.getWidth() - minSide) / 2);
            int y = Math.max(0, (raw.getHeight() - minSide) / 2);
            sq = Bitmap.createBitmap(raw, x, y, minSide, minSide);
            scaled = Bitmap.createScaledBitmap(sq, 256, 256, true);

            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar/drivers");
            if (!dir.exists()) dir.mkdirs();
            File extFile = new File(dir, "driver_" + profileId + ".png");
            File intDir = new File(ctx.getFilesDir(), "drivers");
            if (!intDir.exists()) intDir.mkdirs();
            File intFile = new File(intDir, "driver_" + profileId + ".png");

            writeBitmapPng(intFile, scaled);
            writeBitmapPng(extFile, scaled);

            String savedPath = extFile.exists() ? extFile.getAbsolutePath() : intFile.getAbsolutePath();
            List<DriverProfile> all = getAllProfiles();
            for (DriverProfile p : all) {
                if (p.id.equals(profileId)) {
                    p.photoPath = savedPath;
                    break;
                }
            }
            saveProfilesList(all);
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (scaled != null && scaled != sq && scaled != raw && !scaled.isRecycled()) scaled.recycle();
            if (sq != null && sq != raw && !sq.isRecycled()) sq.recycle();
        }
    }

    public void clearDriverPhoto(String profileId) {
        if (TextUtils.isEmpty(profileId)) return;
        List<DriverProfile> all = getAllProfiles();
        for (DriverProfile p : all) {
            if (p.id.equals(profileId)) {
                p.photoPath = "";
                break;
            }
        }
        saveProfilesList(all);
        try { new File(Environment.getExternalStorageDirectory(), "RegisCar/drivers/driver_" + profileId + ".png").delete(); } catch (Exception ignored) {}
        try { new File(ctx.getFilesDir(), "drivers/driver_" + profileId + ".png").delete(); } catch (Exception ignored) {}
    }

    public Bitmap loadDriverPhotoCircular(DriverProfile p, int sizePx) {
        if (p == null) return null;
        File[] candidates = new File[]{
                !TextUtils.isEmpty(p.photoPath) ? new File(p.photoPath) : null,
                new File(Environment.getExternalStorageDirectory(), "RegisCar/drivers/driver_" + p.id + ".png"),
                new File(ctx.getFilesDir(), "drivers/driver_" + p.id + ".png")
        };
        Bitmap src = null;
        for (File f : candidates) {
            if (f != null && f.exists() && f.length() > 100) {
                src = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (src != null) break;
            }
        }
        if (src == null) return null;
        int sz = Math.max(32, sizePx);
        Bitmap scaled = Bitmap.createScaledBitmap(src, sz, sz, true);
        if (scaled != src && !src.isRecycled()) src.recycle();
        Bitmap out = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawCircle(sz / 2f, sz / 2f, sz / 2f, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        c.drawBitmap(scaled, new Rect(0, 0, sz, sz), new Rect(0, 0, sz, sz), paint);
        if (!scaled.isRecycled()) scaled.recycle();
        return out;
    }

    private static void writeBitmapPng(File f, Bitmap b) {
        try {
            FileOutputStream fos = new FileOutputStream(f);
            b.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.flush();
            fos.close();
        } catch (Exception ignored) {}
    }

    public boolean deleteProfile(String id) {
        List<DriverProfile> all = getAllProfiles();
        if (all.size() <= 1) return false;
        List<DriverProfile> kept = new ArrayList<>();
        for (DriverProfile p : all) {
            if (!p.id.equals(id)) kept.add(p);
        }
        if (kept.size() == all.size()) return false;
        saveProfilesList(kept);
        if (id.equals(getActiveProfileId())) {
            DriverProfile fallback = kept.get(0);
            applyProfileToSystem(fallback);
            prefs.edit().putString(KEY_ACTIVE_ID, fallback.id).apply();
        }
        return true;
    }

    public String describeProfile(DriverProfile p) {
        if (p == null) return "";
        String themeName = p.themeId;
        for (ThemeConfig.ThemePalette tp : ThemeConfig.THEMES) {
            if (tp.id.equals(p.themeId)) { themeName = tp.name; break; }
        }
        String fontLbl = FontStyleManager.getFontLabel(p.fontFamily);
        return themeName + " • Fonte " + fontLbl + " (" + p.infoScalePct + "%/" + p.iconScalePct + "%) • "
                + p.dockSlotCount + " Atalhos • Limite " + p.speedLimitKmh + " km/h";
    }

    private void saveProfilesList(List<DriverProfile> list) {
        try {
            JSONArray arr = new JSONArray();
            for (DriverProfile p : list) arr.put(p.toJson());
            prefs.edit().putString(KEY_PROFILES_JSON, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private static File getRadioHomeFavsFile() {
        return new File(Environment.getExternalStorageDirectory(), "K4811/radio/home_favorites.json");
    }

    private static String readRadioHomeFavsFile() {
        try {
            File f = getRadioHomeFavsFile();
            if (!f.exists() || f.length() < 5) return "";
            BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static void writeRadioHomeFavsFile(String json) {
        try {
            File f = getRadioHomeFavsFile();
            File p = f.getParentFile();
            if (p != null && !p.exists()) p.mkdirs();
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(json.getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {}
    }
}
