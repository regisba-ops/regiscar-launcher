package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public class CarCatalog {
    public static class CarModel {
        public final String id;
        public final String name;
        public final String subtitle;
        public final int drawableResId; // 0 if custom file
        public final String customFilePath; // null if built-in
        public final String defaultColorId; // default paint recolor id ("original", "grafite", etc.)

        public CarModel(String id, String name, String subtitle, int drawableResId, String customFilePath) {
            this(id, name, subtitle, drawableResId, customFilePath, CarPaintRecolorer.COLOR_ORIGINAL);
        }

        public CarModel(String id, String name, String subtitle, int drawableResId, String customFilePath, String defaultColorId) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.drawableResId = drawableResId;
            this.customFilePath = customFilePath;
            this.defaultColorId = (defaultColorId == null || defaultColorId.isEmpty())
                    ? CarPaintRecolorer.COLOR_ORIGINAL : defaultColorId;
        }
    }

    private static final String PREFS = "regiscar_car_prefs";
    private static final String KEY_CAR_ID = "selected_car_id";
    private static final String KEY_CAR_COLOR_PREFIX = "paint_color_";
    public static final String DEFAULT_CAR_ID = "honda_fit_2007_prata";

    private static final LruCache<String, Bitmap> RECOLOR_CACHE = new LruCache<String, Bitmap>(6);

    public static void clearMemoryCache() {
        synchronized (RECOLOR_CACHE) {
            try {
                RECOLOR_CACHE.evictAll();
            } catch (Throwable ignored) {}
        }
    }

    public static boolean isCachedBitmap(Bitmap bmp) {
        if (bmp == null) return false;
        synchronized (RECOLOR_CACHE) {
            for (Bitmap v : RECOLOR_CACHE.snapshot().values()) {
                if (v == bmp) return true;
            }
        }
        return false;
    }

    public static int getCacheSizeKb() {
        long bytes = 0;
        synchronized (RECOLOR_CACHE) {
            for (Bitmap v : RECOLOR_CACHE.snapshot().values()) {
                if (v != null && !v.isRecycled()) {
                    bytes += v.getByteCount();
                }
            }
        }
        return (int) (bytes / 1024L);
    }

    private final Context ctx;
    private final SharedPreferences prefs;

    public CarCatalog(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public List<CarModel> getAllCars() {
        List<CarModel> list = new ArrayList<>();
        list.add(new CarModel(
                "honda_fit_2007_prata",
                "Honda Fit 2007 Prata",
                "Hatchback • 1ª Geração (GD) • Prata Metálico",
                R.drawable.car_honda_fit_2007_prata,
                null
        ));
        list.add(new CarModel(
                "honda_fit_2007_grafite",
                "Honda Fit 2007 Grafite",
                "Hatchback • 1ª Geração (GD) • Cinza Grafite Metálico",
                R.drawable.car_honda_fit_2007_prata,
                null,
                "grafite"
        ));
        list.add(new CarModel(
                "honda_hrv_2021_prata",
                "Honda HR-V 2021 Prata",
                "SUV Compacto • Geração RU • Prata Metálico",
                R.drawable.car_honda_hrv_2021_prata,
                null
        ));
        list.add(new CarModel(
                "honda_hrv_2027_prata",
                "Honda HR-V 2027 Prata",
                "SUV Coupé • Nova Geração • Prata Metálico",
                R.drawable.car_honda_hrv_2027_prata,
                null
        ));
        list.add(new CarModel(
                "honda_crv_2015_prata",
                "Honda CR-V 2015 Prata",
                "SUV Médio • 4ª Geração (RM) • Prata Metálico",
                R.drawable.car_honda_crv_2015_prata,
                null
        ));
        list.add(new CarModel(
                "honda_civic_prata",
                "Honda Civic G10 Prata",
                "Sedan Esportivo • Prata Metálico",
                R.drawable.car_honda_civic_prata,
                null
        ));
        list.add(new CarModel(
                "hyundai_new_tucson_2018_prata",
                "Hyundai New Tucson 2018 Prata",
                "SUV Médio • Geração TL • Prata Metálico",
                R.drawable.car_hyundai_new_tucson_2018_prata,
                null
        ));
        list.add(new CarModel(
                "top01_fiat_strada",
                "#1 Fiat Strada — Vermelho",
                "Top 2026 Brasil • Picape • Vermelho Montecarlo",
                R.drawable.car_top01_fiat_strada,
                null
        ));
        list.add(new CarModel(
                "top02_vw_polo",
                "#2 VW Polo — Azul",
                "Top 2026 Brasil • Hatch • Azul Biscay",
                R.drawable.car_top02_vw_polo,
                null
        ));
        list.add(new CarModel(
                "top03_vw_tera",
                "#3 VW Tera — Branco",
                "Top 2026 Brasil • SUV Compacto • Branco Cristal",
                R.drawable.car_top03_vw_tera,
                null
        ));
        list.add(new CarModel(
                "top04_fiat_argo",
                "#4 Fiat Argo — Cinza",
                "Top 2026 Brasil • Hatch • Cinza Silverstone",
                R.drawable.car_top04_fiat_argo,
                null
        ));
        list.add(new CarModel(
                "top05_vw_tcross",
                "#5 VW T-Cross — Prata",
                "Top 2026 Brasil • SUV • Prata Pyrit",
                R.drawable.car_top05_vw_tcross,
                null
        ));
        list.add(new CarModel(
                "top06_chevrolet_onix",
                "#6 Chevrolet Onix — Preto",
                "Top 2026 Brasil • Hatch • Preto Ouro Negro",
                R.drawable.car_top06_chevrolet_onix,
                null
        ));
        list.add(new CarModel(
                "top07_byd_dolphin_mini",
                "#7 BYD Dolphin Mini — Verde",
                "Top 2026 Brasil • Elétrico • Verde Sprout",
                R.drawable.car_top07_byd_dolphin_mini,
                null
        ));
        list.add(new CarModel(
                "top08_hyundai_hb20",
                "#8 Hyundai HB20 — Azul",
                "Top 2026 Brasil • Hatch • Azul Sapphire",
                R.drawable.car_top08_hyundai_hb20,
                null
        ));
        list.add(new CarModel(
                "top09_hyundai_creta",
                "#9 Hyundai Creta — Branco",
                "Top 2026 Brasil • SUV • Branco Atlas",
                R.drawable.car_top09_hyundai_creta,
                null
        ));
        list.add(new CarModel(
                "top10_vw_saveiro",
                "#10 VW Saveiro — Prata",
                "Top 2026 Brasil • Picape • Prata Sirius",
                R.drawable.car_top10_vw_saveiro,
                null
        ));
        list.add(new CarModel(
                "top11_fiat_mobi",
                "#11 Fiat Mobi — Vermelho",
                "Top 2026 Brasil • Compacto • Vermelho Montecarlo",
                R.drawable.car_top11_fiat_mobi,
                null
        ));
        list.add(new CarModel(
                "top12_renault_kwid",
                "#12 Renault Kwid — Laranja",
                "Top 2026 Brasil • Compacto • Laranja Ocre",
                R.drawable.car_top12_renault_kwid,
                null
        ));
        list.add(new CarModel(
                "top13_chevrolet_tracker",
                "#13 Chevrolet Tracker — Azul",
                "Top 2026 Brasil • SUV • Azul Eclipse",
                R.drawable.car_top13_chevrolet_tracker,
                null
        ));
        list.add(new CarModel(
                "top14_toyota_yaris_cross",
                "#14 Toyota Yaris Cross — Dourado",
                "Top 2026 Brasil • SUV Compacto • Champagne Metálico",
                R.drawable.car_top14_toyota_yaris_cross,
                null
        ));
        list.add(new CarModel(
                "top15_jeep_compass",
                "#15 Jeep Compass — Verde",
                "Top 2026 Brasil • SUV Médio • Verde Recon",
                R.drawable.car_top15_jeep_compass,
                null
        ));
        list.add(new CarModel(
                "top16_vw_nivus",
                "#16 VW Nivus — Cinza",
                "Top 2026 Brasil • SUV Coupé • Cinza Moonstone",
                R.drawable.car_top16_vw_nivus,
                null
        ));
        list.add(new CarModel(
                "top17_fiat_fastback",
                "#17 Fiat Fastback — Vermelho",
                "Top 2026 Brasil • SUV Coupé • Vermelho Montecarlo",
                R.drawable.car_top17_fiat_fastback,
                null
        ));
        list.add(new CarModel(
                "top18_toyota_hilux",
                "#18 Toyota Hilux — Branco",
                "Top 2026 Brasil • Picape Média • Branco Pérola",
                R.drawable.car_top18_toyota_hilux,
                null
        ));
        list.add(new CarModel(
                "top19_fiat_toro",
                "#19 Fiat Toro — Azul",
                "Top 2026 Brasil • Picape • Azul Jazz",
                R.drawable.car_top19_fiat_toro,
                null
        ));
        list.add(new CarModel(
                "top20_toyota_corolla_cross",
                "#20 Toyota Corolla Cross — Azul",
                "Top 2026 Brasil • SUV Médio • Azul Metálico",
                R.drawable.car_top20_toyota_corolla_cross,
                null
        ));
        list.add(new CarModel(
                "top21_jeep_renegade",
                "#21 Jeep Renegade — Laranja",
                "Top 2026 Brasil • SUV Compacto • Laranja Metálico",
                R.drawable.car_top21_jeep_renegade,
                null
        ));
        list.add(new CarModel(
                "top22_nissan_kicks",
                "#22 Nissan Kicks — Cinza",
                "Top 2026 Brasil • SUV Compacto • Cinza Grafite",
                R.drawable.car_top22_nissan_kicks,
                null
        ));
        list.add(new CarModel(
                "top23_fiat_pulse",
                "#23 Fiat Pulse — Azul",
                "Top 2026 Brasil • SUV Compacto • Azul Amalfi",
                R.drawable.car_top23_fiat_pulse,
                null
        ));
        list.add(new CarModel(
                "top24_chevrolet_onix_plus",
                "#24 Chevrolet Onix Plus — Branco",
                "Top 2026 Brasil • Sedan Compacto • Branco Summit",
                R.drawable.car_top24_chevrolet_onix_plus,
                null
        ));
        list.add(new CarModel(
                "top25_fiat_cronos",
                "#25 Fiat Cronos — Branco",
                "Top 2026 Brasil • Sedan • Branco Banchisa",
                R.drawable.car_top25_fiat_cronos,
                null
        ));
        list.add(new CarModel(
                "top25_chevrolet_s10",
                "#34 Chevrolet S10 — Preto",
                "Top 2026 Brasil • Picape Média • Preto Ouro Negro",
                R.drawable.car_top25_chevrolet_s10,
                null
        ));
        list.add(new CarModel(
                "top27_toyota_corolla",
                "#27 Toyota Corolla — Preto",
                "Top 2026 Brasil • Sedan Médio • Preto Eclipse",
                R.drawable.car_top27_toyota_corolla,
                null
        ));
        list.add(new CarModel(
                "top28_vw_virtus",
                "#28 VW Virtus — Prata",
                "Top 2026 Brasil • Sedan • Prata Sirius",
                R.drawable.car_top28_vw_virtus,
                null
        ));
        list.add(new CarModel(
                "top29_byd_song_plus",
                "#29 BYD Song Plus — Cinza",
                "Top 2026 Brasil • SUV Híbrido • Time Grey",
                R.drawable.car_top29_byd_song_plus,
                null
        ));
        list.add(new CarModel(
                "top30_gwm_haval_h6",
                "#30 GWM Haval H6 — Cinza",
                "Top 2026 Brasil • SUV Híbrido • Cinza Steel",
                R.drawable.car_top30_gwm_haval_h6,
                null
        ));
        list.add(new CarModel(
                "top31_chery_tiggo7",
                "#31 Caoa Chery Tiggo 7 — Vermelho",
                "Top 2026 Brasil • SUV Médio • Vermelho Metálico",
                R.drawable.car_top31_chery_tiggo7,
                null
        ));
        list.add(new CarModel(
                "top41_honda_city",
                "#41 Honda City — Prata",
                "Top 2026 Brasil • Sedan Touring • Prata Lunar",
                R.drawable.car_top41_honda_city,
                null
        ));
        list.add(new CarModel(
                "top46_citroen_c3",
                "#46 Citroën C3 — Azul",
                "Top 2026 Brasil • Hatch • Azul Spring / Teto Branco",
                R.drawable.car_top46_citroen_c3,
                null
        ));
        list.add(new CarModel(
                "suv_preto",
                "SUV Esportivo Preto",
                "SUV Moderno • Preto Metálico",
                R.drawable.car_suv_preto,
                null
        ));
        list.add(new CarModel(
                "gt_vermelho",
                "Esportivo GT Vermelho",
                "Coupé Esportivo • Vermelho Metálico",
                R.drawable.car_gt_vermelho,
                null
        ));

        // Also scan /sdcard/RegisCar/cars/ for custom user car images
        try {
            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar/cars");
            if (dir.exists() && dir.isDirectory()) {
                File[] files = dir.listFiles();
                if (files != null) {
                    Arrays.sort(files, new Comparator<File>() {
                        @Override
                        public int compare(File a, File b) {
                            return a.getName().compareToIgnoreCase(b.getName());
                        }
                    });
                    for (File f : files) {
                        if (!f.isFile() || f.length() < 1024) continue;
                        String n = f.getName().toLowerCase();
                        if (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp")) {
                            String base = f.getName().replaceAll("\\.[^.]+$", "").replace('_', ' ');
                            list.add(new CarModel(
                                    "custom:" + f.getAbsolutePath(),
                                    base,
                                    "Foto personalizada (/RegisCar/cars)",
                                    0,
                                    f.getAbsolutePath()
                            ));
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public String getSelectedCarId() {
        return prefs.getString(KEY_CAR_ID, DEFAULT_CAR_ID);
    }

    public void setSelectedCarId(String carId) {
        prefs.edit().putString(KEY_CAR_ID, carId).apply();
        exportSelectedCarSync();
    }

    public String getCarColorId(CarModel model) {
        if (model == null) return CarPaintRecolorer.COLOR_ORIGINAL;
        return prefs.getString(KEY_CAR_COLOR_PREFIX + model.id, model.defaultColorId);
    }

    public void setCarColorId(String carId, String colorId) {
        if (carId == null) return;
        String c = (colorId == null || colorId.isEmpty()) ? CarPaintRecolorer.COLOR_ORIGINAL : colorId;
        prefs.edit().putString(KEY_CAR_COLOR_PREFIX + carId, c).apply();
        RECOLOR_CACHE.evictAll();
        if (carId.equals(getSelectedCarId())) {
            exportSelectedCarSync();
        }
    }

    public String getCarColorDisplayName(CarModel model) {
        String cid = getCarColorId(model);
        return CarPaintRecolorer.getColorById(cid).name;
    }

    public CarModel getSelectedCar() {
        String id = getSelectedCarId();
        List<CarModel> all = getAllCars();
        CarModel found = all.get(0);
        for (CarModel c : all) {
            if (c.id.equals(id)) { found = c; break; }
        }
        ensureSelectedCarSyncFile(found);
        return found;
    }

    private void ensureSelectedCarSyncFile(CarModel m) {
        try {
            File f = new File(Environment.getExternalStorageDirectory(), "RegisCar/selected_car.json");
            if (!f.exists()) writeSelectedCarSync(m);
        } catch (Exception ignored) {}
    }

    private void exportSelectedCarSync() {
        try {
            String id = getSelectedCarId();
            List<CarModel> all = getAllCars();
            exportFullCatalogSync(all);
            for (CarModel c : all) {
                if (c.id.equals(id)) {
                    writeSelectedCarSync(c);
                    return;
                }
            }
        } catch (Exception ignored) {}
    }

    public void exportFullCatalogSync(List<CarModel> all) {
        if (all == null || all.isEmpty()) return;
        try {
            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            if (!dir.exists()) dir.mkdirs();
            JSONArray arr = new JSONArray();
            for (CarModel c : all) {
                JSONObject o = new JSONObject();
                o.put("id", c.id);
                o.put("name", c.name);
                o.put("subtitle", c.subtitle);
                o.put("paintColor", getCarColorId(c));
                arr.put(o);
            }
            FileOutputStream fos = new FileOutputStream(new File(dir, "garage_catalog.json"));
            fos.write(arr.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {}
    }

    private void writeSelectedCarSync(CarModel m) {
        if (m == null) return;
        try {
            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            if (!dir.exists()) dir.mkdirs();
            JSONObject o = new JSONObject();
            o.put("id", m.id);
            o.put("name", m.name);
            o.put("subtitle", m.subtitle);
            o.put("paintColor", getCarColorId(m));
            FileOutputStream fos = new FileOutputStream(new File(dir, "selected_car.json"));
            fos.write(o.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
        } catch (Exception ignored) {}
    }

    public Bitmap loadBitmap(CarModel model, int reqSize) {
        if (model == null) return null;
        return loadBitmapWithColor(model, reqSize, getCarColorId(model));
    }

    public Bitmap loadBitmapWithColor(CarModel model, int reqSize, String colorId) {
        if (model == null) return null;
        String effectiveColor = (colorId == null || colorId.isEmpty())
                ? CarPaintRecolorer.COLOR_ORIGINAL : colorId;
        boolean isOriginal = CarPaintRecolorer.COLOR_ORIGINAL.equalsIgnoreCase(effectiveColor);
        String cacheKey = model.id + "|" + effectiveColor + "|" + reqSize;
        if (!isOriginal) {
            synchronized (RECOLOR_CACHE) {
                Bitmap cached = RECOLOR_CACHE.get(cacheKey);
                if (cached != null && !cached.isRecycled()) {
                    return cached;
                }
            }
        }
        Bitmap raw = loadRawBitmap(model, reqSize, isOriginal);
        if (raw == null) return null;
        if (isOriginal) {
            return raw;
        }
        Bitmap recolored = CarPaintRecolorer.recolorCarBitmap(raw, effectiveColor);
        if (recolored != null && recolored != raw) {
            if (!raw.isRecycled()) raw.recycle();
            synchronized (RECOLOR_CACHE) {
                RECOLOR_CACHE.put(cacheKey, recolored);
            }
            return recolored;
        }
        return raw;
    }

    private Bitmap loadRawBitmap(CarModel model, int reqSize, boolean preferRgb565) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = preferRgb565 ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888;
            if (model.drawableResId != 0) {
                if (reqSize > 0) {
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeResource(ctx.getResources(), model.drawableResId, opts);
                    opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, reqSize);
                    opts.inJustDecodeBounds = false;
                }
                return BitmapFactory.decodeResource(ctx.getResources(), model.drawableResId, opts);
            } else if (model.customFilePath != null) {
                if (reqSize > 0) {
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(model.customFilePath, opts);
                    opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, reqSize);
                    opts.inJustDecodeBounds = false;
                }
                return BitmapFactory.decodeFile(model.customFilePath, opts);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private int calcSampleSize(int w, int h, int req) {
        int sample = 1;
        while ((w / sample) > req * 2 && (h / sample) > req * 2) {
            sample *= 2;
        }
        return sample;
    }
}
