package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;
import android.util.Base64;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Syncs dynamic Cloud Garage cars (with Brand, Model, Version, Year, FIPE value, Rear image,
 * Skin 3 Viva image & 360° image URLs) and Cloud Themes directly from Firebase RTDB
 * (/garage_catalog and /themes_catalog) with automatic local disk caching so new cars
 * appear on every head unit WITHOUT publishing a new APK!
 */
public class CloudGarageManager {
    private static final String FIREBASE_RTDB = "https://regiscar-e09c4-default-rtdb.firebaseio.com";

    public static class CloudCar {
        public String id;
        public String brand;
        public String model;
        public String name;
        public String version;
        public String year;
        public String fipeValue;
        public String defaultColor;
        public String imageRearUrl;
        public String imageVivaUrl;
        public String cam360TopUrl;
        public String cam360FrontUrl;
    }

    public static class CloudTheme {
        public String id;
        public String name;
        public String bgUrl;
        public String accent;
    }

    private final Context ctx;
    private final File cacheDir;

    public CloudGarageManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        File base = new File(Environment.getExternalStorageDirectory(), "RegisCar/cloud_garage");
        if (!base.exists()) base.mkdirs();
        if (!base.canWrite()) {
            base = new File(this.ctx.getFilesDir(), "cloud_garage");
            if (!base.exists()) base.mkdirs();
        }
        this.cacheDir = base;
    }

    public void syncFromFirebaseSync() {
        fetchAndSaveJson("/garage_catalog.json", "garage_catalog.json");
        fetchAndSaveJson("/themes_catalog.json", "themes_catalog.json");
        // Pre-cache images for offline car viewing
        for (CloudCar c : loadCachedCars()) {
            ensureImageCached(c.id + "_rear.jpg", c.imageRearUrl);
            ensureImageCached(c.id + "_viva.jpg", c.imageVivaUrl);
        }
    }

    private void fetchAndSaveJson(String path, String localName) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(FIREBASE_RTDB + path);
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(7000);
            c.setReadTimeout(10000);
            if (c.getResponseCode() == 200) {
                BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String ln;
                while ((ln = br.readLine()) != null) sb.append(ln);
                br.close();
                String raw = sb.toString().trim();
                if (raw.startsWith("{") && !raw.equals("null")) {
                    File out = new File(cacheDir, localName);
                    FileOutputStream fos = new FileOutputStream(out);
                    fos.write(raw.getBytes("UTF-8"));
                    fos.flush();
                    fos.close();
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public List<CloudCar> loadCachedCars() {
        List<CloudCar> out = new ArrayList<>();
        try {
            File f = new File(cacheDir, "garage_catalog.json");
            if (!f.exists()) return out;
            String raw = readAll(f);
            if (raw.isEmpty()) return out;
            JSONObject root = new JSONObject(raw);
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String id = keys.next();
                JSONObject o = root.optJSONObject(id);
                if (o == null) continue;
                CloudCar c = new CloudCar();
                c.id = id;
                c.brand = o.optString("brand", "");
                c.model = o.optString("model", "");
                c.name = o.optString("name", id);
                c.version = o.optString("version", "");
                c.year = o.optString("year", "");
                c.fipeValue = o.optString("fipeValue", "");
                c.defaultColor = o.optString("defaultColor", "original");
                c.imageRearUrl = o.optString("imageRearUrl", "");
                c.imageVivaUrl = o.optString("imageVivaUrl", "");
                c.cam360TopUrl = o.optString("cam360TopUrl", "");
                c.cam360FrontUrl = o.optString("cam360FrontUrl", "");
                out.add(c);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public CloudCar findCarById(String id) {
        if (id == null || id.isEmpty()) return null;
        for (CloudCar c : loadCachedCars()) {
            if (id.equals(c.id)) return c;
        }
        return null;
    }

    public Bitmap loadCarBitmap(String carId, boolean preferViva) {
        File f1 = new File(cacheDir, carId + (preferViva ? "_viva.jpg" : "_rear.jpg"));
        File f2 = new File(cacheDir, carId + (preferViva ? "_rear.jpg" : "_viva.jpg"));
        File chosen = (f1.exists() && f1.length() > 1024) ? f1 : ((f2.exists() && f2.length() > 1024) ? f2 : null);
        if (chosen == null) return null;
        try {
            return BitmapFactory.decodeFile(chosen.getAbsolutePath());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void ensureImageCached(String fileName, String urlOrData) {
        if (urlOrData == null || urlOrData.trim().isEmpty()) return;
        File dst = new File(cacheDir, fileName);
        if (dst.exists() && dst.length() > 1024) return;
        try {
            if (urlOrData.startsWith("data:image/")) {
                int comma = urlOrData.indexOf(',');
                if (comma > 0) {
                    byte[] bytes = Base64.decode(urlOrData.substring(comma + 1), Base64.DEFAULT);
                    FileOutputStream fos = new FileOutputStream(dst);
                    fos.write(bytes);
                    fos.flush();
                    fos.close();
                }
                return;
            }
            if (urlOrData.startsWith("http://") || urlOrData.startsWith("https://")) {
                HttpURLConnection c = (HttpURLConnection) new URL(urlOrData).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(12000);
                c.setRequestProperty("User-Agent", "RegisCarLauncher/5.1");
                if (c.getResponseCode() == 200) {
                    InputStream in = c.getInputStream();
                    FileOutputStream fos = new FileOutputStream(dst);
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) != -1) fos.write(buf, 0, n);
                    fos.flush();
                    fos.close();
                    in.close();
                }
                c.disconnect();
            }
        } catch (Throwable ignored) {}
    }

    private static String readAll(File f) {
        try {
            FileInputStream fis = new FileInputStream(f);
            byte[] b = new byte[(int) f.length()];
            int r = fis.read(b);
            fis.close();
            return r > 0 ? new String(b, 0, r, "UTF-8") : "";
        } catch (Throwable ignored) {
            return "";
        }
    }
}
