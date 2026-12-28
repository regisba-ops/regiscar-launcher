package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class BackupManager {
    private static final String[] PREF_FILES = new String[]{
            "regis_launcher_prefs",
            "regiscar_dock_prefs",
            "regiscar_car_prefs",
            "regiscar_media_slots",
            "regiscar_updates",
            "regiscar_obd2_prefs",
            "regiscar_voice_prefs"
    };

    public static class BackupResult {
        public boolean ok;
        public File zipFile;
        public int fileCount;
        public String message;
    }

    private final Context ctx;

    public BackupManager(Context context) {
        this.ctx = context.getApplicationContext();
    }

    public BackupResult createFullBackup() {
        BackupResult res = new BackupResult();
        String ts = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        String name = "RegisCar-Backup-" + ts + ".zip";

        File dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (dlDir == null || (!dlDir.exists() && !dlDir.mkdirs()) || !dlDir.canWrite()) {
            dlDir = new File(Environment.getExternalStorageDirectory(), "RegisCar/backups");
            if (!dlDir.exists()) dlDir.mkdirs();
        }
        File outZip = new File(dlDir, name);

        ZipOutputStream zos = null;
        try {
            zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(outZip)));
            int[] count = new int[]{0};

            // 1. Export all SharedPreferences (dock 12 apps, theme, day/night, speedo, car, repos)
            byte[] prefsJson = exportPreferencesJson().getBytes("UTF-8");
            ZipEntry pe = new ZipEntry("prefs/launcher_prefs.json");
            zos.putNextEntry(pe);
            zos.write(prefsJson);
            zos.closeEntry();
            count[0]++;

            // 2. Pack /sdcard/RegisCar/ (veiculo, abastecimentos, trajetos, manutencoes, cars/, covers/, wallpaper)
            File regisDir = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            if (regisDir.exists() && regisDir.isDirectory()) {
                addDirectoryToZip(zos, regisDir, "regiscar/", count);
            }

            // 3. Pack /sdcard/K4811/radio/ (radio.config.json + station logos)
            File radioDir = new File(Environment.getExternalStorageDirectory(), "K4811/radio");
            if (radioDir.exists() && radioDir.isDirectory()) {
                addDirectoryToZip(zos, radioDir, "k4811_radio/", count);
            }

            zos.flush();
            zos.close();
            zos = null;

            res.ok = true;
            res.zipFile = outZip;
            res.fileCount = count[0];
            res.message = "Backup salvo (" + count[0] + " arquivos, "
                    + UpdateManager.formatSize(outZip.length()) + ") em:\n" + outZip.getAbsolutePath();
            return res;
        } catch (Exception e) {
            res.ok = false;
            res.message = "Erro ao criar backup: " + e.getMessage();
            return res;
        } finally {
            try { if (zos != null) zos.close(); } catch (Exception ignored) {}
        }
    }

    public List<File> listAvailableBackups() {
        List<File> found = new ArrayList<File>();
        File[] dirs = new File[]{
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                new File(Environment.getExternalStorageDirectory(), "RegisCar/backups"),
                new File(Environment.getExternalStorageDirectory(), "RegisCar")
        };
        for (File d : dirs) {
            if (d == null || !d.exists() || !d.isDirectory()) continue;
            File[] files = d.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile() || f.length() < 128) continue;
                String n = f.getName().toLowerCase(Locale.US);
                if (n.endsWith(".zip") && n.contains("regiscar")) {
                    boolean dup = false;
                    for (File ex : found) {
                        if (ex.getAbsolutePath().equals(f.getAbsolutePath())) { dup = true; break; }
                    }
                    if (!dup) found.add(f);
                }
            }
        }
        Collections.sort(found, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        return found;
    }

    public BackupResult restoreBackupFromFile(File zipFile) {
        try {
            return restoreFromStream(new FileInputStream(zipFile), zipFile.getName());
        } catch (Exception e) {
            BackupResult r = new BackupResult();
            r.ok = false;
            r.message = "Não foi possível abrir o arquivo: " + e.getMessage();
            return r;
        }
    }

    public BackupResult restoreBackupFromUri(Uri uri) {
        try {
            InputStream in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) {
                BackupResult r = new BackupResult();
                r.ok = false;
                r.message = "Não foi possível ler o arquivo selecionado.";
                return r;
            }
            return restoreFromStream(in, "backup.zip");
        } catch (Exception e) {
            BackupResult r = new BackupResult();
            r.ok = false;
            r.message = "Erro ao ler backup: " + e.getMessage();
            return r;
        }
    }

    private BackupResult restoreFromStream(InputStream rawIn, String label) {
        BackupResult res = new BackupResult();
        ZipInputStream zis = null;
        try {
            zis = new ZipInputStream(new BufferedInputStream(rawIn));
            File regisRoot = new File(Environment.getExternalStorageDirectory(), "RegisCar");
            File radioRoot = new File(Environment.getExternalStorageDirectory(), "K4811/radio");
            if (!regisRoot.exists()) regisRoot.mkdirs();
            if (!radioRoot.exists()) radioRoot.mkdirs();

            String regisCanon = regisRoot.getCanonicalPath();
            String radioCanon = radioRoot.getCanonicalPath();
            int count = 0;
            byte[] buf = new byte[16384];

            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || name == null || name.contains("..")) {
                    zis.closeEntry();
                    continue;
                }

                if ("prefs/launcher_prefs.json".equals(name)) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    int r;
                    while ((r = zis.read(buf)) != -1) baos.write(buf, 0, r);
                    importPreferencesJson(new String(baos.toByteArray(), "UTF-8"));
                    count++;
                } else if (name.startsWith("regiscar/")) {
                    String rel = name.substring("regiscar/".length());
                    File dst = new File(regisRoot, rel);
                    if (dst.getCanonicalPath().startsWith(regisCanon)) {
                        writeEntryToFile(zis, dst, buf);
                        count++;
                    }
                } else if (name.startsWith("k4811_radio/")) {
                    String rel = name.substring("k4811_radio/".length());
                    File dst = new File(radioRoot, rel);
                    if (dst.getCanonicalPath().startsWith(radioCanon)) {
                        writeEntryToFile(zis, dst, buf);
                        count++;
                    }
                }
                zis.closeEntry();
            }

            res.ok = count > 0;
            res.fileCount = count;
            res.message = count > 0
                    ? ("Restauração concluída! " + count + " item(ns) restaurado(s) de " + label + ".")
                    : "O arquivo selecionado não contém dados válidos do RegisCar.";
            return res;
        } catch (Exception e) {
            res.ok = false;
            res.message = "Erro na restauração: " + e.getMessage();
            return res;
        } finally {
            try { if (zis != null) zis.close(); } catch (Exception ignored) {}
        }
    }

    private void addDirectoryToZip(ZipOutputStream zos, File dir, String prefix, int[] count) throws Exception {
        File[] files = dir.listFiles();
        if (files == null) return;
        byte[] buf = new byte[16384];
        for (File f : files) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                // Skip backup archives & huge video folders to keep backup fast and compact
                if ("backups".equalsIgnoreCase(n) || "videos".equalsIgnoreCase(n)) continue;
                addDirectoryToZip(zos, f, prefix + n + "/", count);
            } else if (f.isFile()) {
                if (n.toLowerCase(Locale.US).endsWith(".zip") || n.toLowerCase(Locale.US).endsWith(".apk")) continue;
                ZipEntry ze = new ZipEntry(prefix + n);
                zos.putNextEntry(ze);
                FileInputStream fis = null;
                try {
                    fis = new FileInputStream(f);
                    int r;
                    while ((r = fis.read(buf)) != -1) zos.write(buf, 0, r);
                } finally {
                    try { if (fis != null) fis.close(); } catch (Exception ignored) {}
                }
                zos.closeEntry();
                count[0]++;
            }
        }
    }

    private void writeEntryToFile(ZipInputStream zis, File dst, byte[] buf) throws Exception {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(dst);
            int r;
            while ((r = zis.read(buf)) != -1) fos.write(buf, 0, r);
            fos.flush();
        } finally {
            try { if (fos != null) fos.close(); } catch (Exception ignored) {}
        }
    }

    private String exportPreferencesJson() {
        JSONObject root = new JSONObject();
        try {
            for (String pName : PREF_FILES) {
                SharedPreferences sp = ctx.getSharedPreferences(pName, Context.MODE_PRIVATE);
                Map<String, ?> all = sp.getAll();
                JSONObject obj = new JSONObject();
                for (Map.Entry<String, ?> e : all.entrySet()) {
                    Object v = e.getValue();
                    if (v instanceof Boolean) {
                        JSONObject typed = new JSONObject();
                        typed.put("t", "b");
                        typed.put("v", (Boolean) v);
                        obj.put(e.getKey(), typed);
                    } else if (v instanceof Integer) {
                        JSONObject typed = new JSONObject();
                        typed.put("t", "i");
                        typed.put("v", (Integer) v);
                        obj.put(e.getKey(), typed);
                    } else if (v instanceof Long) {
                        JSONObject typed = new JSONObject();
                        typed.put("t", "l");
                        typed.put("v", (Long) v);
                        obj.put(e.getKey(), typed);
                    } else if (v instanceof String) {
                        JSONObject typed = new JSONObject();
                        typed.put("t", "s");
                        typed.put("v", (String) v);
                        obj.put(e.getKey(), typed);
                    }
                }
                root.put(pName, obj);
            }
        } catch (Exception ignored) {}
        return root.toString();
    }

    private void importPreferencesJson(String json) {
        try {
            JSONObject root = new JSONObject(json);
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String pName = keys.next();
                JSONObject obj = root.optJSONObject(pName);
                if (obj == null) continue;
                SharedPreferences.Editor ed = ctx.getSharedPreferences(pName, Context.MODE_PRIVATE).edit();
                Iterator<String> pk = obj.keys();
                while (pk.hasNext()) {
                    String k = pk.next();
                    JSONObject typed = obj.optJSONObject(k);
                    if (typed == null) continue;
                    String t = typed.optString("t", "s");
                    if ("b".equals(t)) ed.putBoolean(k, typed.optBoolean("v", false));
                    else if ("i".equals(t)) ed.putInt(k, typed.optInt("v", 0));
                    else if ("l".equals(t)) ed.putLong(k, typed.optLong("v", 0L));
                    else ed.putString(k, typed.optString("v", ""));
                }
                ed.apply();
            }
        } catch (Exception ignored) {}
    }
}
