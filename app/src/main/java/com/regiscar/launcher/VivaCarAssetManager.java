package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Manages the Skin 3 (Garagem Viva) 3/4 Studio Car Acervo:
 * - Built-in instant offline models: Honda Fit 2007 & Chevrolet Onix Premier 2020
 * - Cloud-cached on-demand 3/4 Acervo (30+ Brazilian models) hosted on GitHub Release `viva-cars-v1`,
 *   cached permanently in /sdcard/RegisCar/viva_cars/ so they work 100% offline after first load!
 */
public class VivaCarAssetManager {
    private static final String BASE_URL =
            "https://github.com/regisba-ops/regiscar-garagem/releases/download/v1.0.0/";
    private static final String FALLBACK_URL =
            "https://github.com/regisba-ops/regiscar-launcher/releases/download/viva-cars-v1/";

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<String> IN_FLIGHT = Collections.synchronizedSet(new HashSet<String>());

    public interface OnAssetsReadyListener {
        void onReady(String slug);
    }

    public static class LoadedPack {
        public Bitmap photo;
        public Bitmap wheels;
        public Bitmap mask;
        public boolean isStudioLayered;
    }

    public static String resolveSlug(CarCatalog.CarModel car) {
        if (car == null) return null;
        String key = ((car.id != null ? car.id : "") + " " + (car.name != null ? car.name : "")).toLowerCase(Locale.ROOT);
        if (key.contains("honda_fit") || key.contains("honda fit")) return "fit_2007";
        if (key.contains("onix")) return "onix_2020";
        if (key.contains("corolla_xei_2013") || key.contains("corolla 2013") || key.contains("xei 2013")) return "corolla_2013";
        if (key.contains("corolla")) return "corolla_2013";
        if (key.contains("civic_g9") || key.contains("civic g9")) return "civic_g9";
        if (key.contains("civic")) return "civic_g10";
        if (key.contains("tr4") || key.contains("pajero")) return "pajero_tr4";
        if (key.contains("fiesta")) return "new_fiesta";
        if (key.contains("duster")) return "duster";
        if (key.contains("hrv") || key.contains("hr-v")) return "hrv";
        if (key.contains("hb20")) return "hb20";
        if (key.contains("polo")) return "polo";
        if (key.contains("compass")) return "compass";
        if (key.contains("hilux")) return "hilux";
        if (key.contains("strada")) return "strada";
        if (key.contains("sportage")) return "sportage";
        if (key.contains("tucson")) return "tucson";
        if (key.contains("argo")) return "argo";
        if (key.contains("creta")) return "creta";
        if (key.contains("tcross") || key.contains("t-cross")) return "tcross";
        if (key.contains("tracker")) return "tracker";
        if (key.contains("renegade")) return "renegade";
        if (key.contains("kicks")) return "kicks";
        if (key.contains("toro")) return "toro";
        if (key.contains("pulse")) return "pulse";
        if (key.contains("fastback")) return "fastback";
        if (key.contains("crv") || key.contains("cr-v")) return "crv";
        if (key.contains("city")) return "city";
        if (key.contains("dolphin")) return "byd_dolphin";
        if (key.contains("ranger")) return "ranger";
        if (key.contains("208")) return "peugeot_208";
        if (key.contains("virtus")) return "virtus";
        if (key.contains("haval")) return "haval_h6";
        return null;
    }

    public static boolean isBuiltIn(String slug) {
        return "fit_2007".equals(slug) || "onix_2020".equals(slug);
    }

    private static File getCacheDir(Context ctx) {
        File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar/viva_cars");
        if (!dir.exists()) dir.mkdirs();
        if (!dir.exists() || !dir.canWrite()) {
            dir = new File(ctx.getFilesDir(), "viva_cars");
            if (!dir.exists()) dir.mkdirs();
        }
        return dir;
    }

    public static LoadedPack loadCachedPack(Context ctx, String slug) {
        if (slug == null || isBuiltIn(slug)) return null;
        File dir = getCacheDir(ctx);
        File fPhoto = new File(dir, "viva_" + slug + "_photo.png");
        if (!fPhoto.exists() || fPhoto.length() < 4096) return null;

        LoadedPack pack = new LoadedPack();
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = 1;
        pack.photo = BitmapFactory.decodeFile(fPhoto.getAbsolutePath(), opts);
        File fWheels = new File(dir, "viva_" + slug + "_wheels.png");
        if (fWheels.exists() && fWheels.length() > 512) {
            pack.wheels = BitmapFactory.decodeFile(fWheels.getAbsolutePath(), opts);
        }
        File fMask = new File(dir, "viva_" + slug + "_mask.png");
        if (fMask.exists() && fMask.length() > 512) {
            pack.mask = BitmapFactory.decodeFile(fMask.getAbsolutePath(), opts);
        }
        pack.isStudioLayered = (pack.photo != null);
        return pack.photo != null ? pack : null;
    }

    public static void ensureDownloadedAsync(final Context ctx, final String slug, final OnAssetsReadyListener listener) {
        if (slug == null || isBuiltIn(slug)) return;
        if (loadCachedPack(ctx, slug) != null) {
            if (listener != null) MAIN.post(new Runnable() { @Override public void run() { listener.onReady(slug); } });
            return;
        }
        if (!IN_FLIGHT.add(slug)) return;
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    File dir = getCacheDir(appCtx);
                    boolean ok = downloadFile(BASE_URL + "viva_" + slug + "_photo.png", new File(dir, "viva_" + slug + "_photo.png"));
                    if (!ok) ok = downloadFile(FALLBACK_URL + "viva_" + slug + "_photo.png", new File(dir, "viva_" + slug + "_photo.png"));
                    if (ok) {
                        if (!downloadFile(BASE_URL + "viva_" + slug + "_wheels.png", new File(dir, "viva_" + slug + "_wheels.png"))) {
                            downloadFile(FALLBACK_URL + "viva_" + slug + "_wheels.png", new File(dir, "viva_" + slug + "_wheels.png"));
                        }
                        if (!downloadFile(BASE_URL + "viva_" + slug + "_mask.png", new File(dir, "viva_" + slug + "_mask.png"))) {
                            downloadFile(FALLBACK_URL + "viva_" + slug + "_mask.png", new File(dir, "viva_" + slug + "_mask.png"));
                        }
                        if (listener != null) {
                            MAIN.post(new Runnable() { @Override public void run() { listener.onReady(slug); } });
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    IN_FLIGHT.remove(slug);
                }
            }
        });
    }

    private static boolean downloadFile(String urlStr, File dst) {
        HttpURLConnection conn = null;
        File tmp = new File(dst.getAbsolutePath() + ".tmp");
        try {
            URL u = new URL(urlStr);
            conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("User-Agent", "RegisCarLauncher/5.1");
            int code = conn.getResponseCode();
            if (code != 200) return false;
            InputStream in = conn.getInputStream();
            FileOutputStream out = new FileOutputStream(tmp);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            out.close();
            in.close();
            if (tmp.length() > 512) {
                if (dst.exists()) dst.delete();
                return tmp.renameTo(dst);
            }
        } catch (Throwable ignored) {
            if (tmp.exists()) tmp.delete();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return false;
    }
}
