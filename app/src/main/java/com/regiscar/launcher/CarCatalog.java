package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;

import java.io.File;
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

        public CarModel(String id, String name, String subtitle, int drawableResId, String customFilePath) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.drawableResId = drawableResId;
            this.customFilePath = customFilePath;
        }
    }

    private static final String PREFS = "regiscar_car_prefs";
    private static final String KEY_CAR_ID = "selected_car_id";
    public static final String DEFAULT_CAR_ID = "honda_fit_2007_prata";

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
    }

    public CarModel getSelectedCar() {
        String id = getSelectedCarId();
        List<CarModel> all = getAllCars();
        for (CarModel c : all) {
            if (c.id.equals(id)) return c;
        }
        return all.get(0);
    }

    public Bitmap loadBitmap(CarModel model, int reqSize) {
        if (model == null) return null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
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
        } catch (Exception ignored) {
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
