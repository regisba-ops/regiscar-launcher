package com.regiscar.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public class UpdateManager {
    public static final String DEFAULT_REPO = "regisba-ops/regiscar-launcher";
    private static final String PREFS = "regiscar_updates";
    private static final String KEY_REPO = "github_repo";

    public static class AppTarget {
        public final String id;
        public final String displayName;
        public final String packageName;
        public final String defaultRepo;
        public final String dataDirHint;

        public AppTarget(String id, String displayName, String packageName, String defaultRepo, String dataDirHint) {
            this.id = id;
            this.displayName = displayName;
            this.packageName = packageName;
            this.defaultRepo = defaultRepo;
            this.dataDirHint = dataDirHint;
        }
    }

    public static final AppTarget TARGET_LAUNCHER = new AppTarget(
            "launcher", "RegisCar Launcher", "com.regiscar.launcher",
            "regisba-ops/regiscar-launcher", "/sdcard/RegisCar/");
    public static final AppTarget TARGET_RADIO = new AppTarget(
            "radio", "RegisCar Rádio", "com.lelong.k4811.radio",
            "regisba-ops/k4811-radio", "/sdcard/K4811/radio/");
    public static final AppTarget TARGET_PLAYER = new AppTarget(
            "player", "RegisCar Player", "com.regiscar.player",
            "regisba-ops/regiscar-player", "/sdcard/RegisCar/");
    public static final AppTarget TARGET_CAM360 = new AppTarget(
            "cam360", "RegisCar 360", "com.regiscar.cam360",
            "regisba-ops/regiscar-360", "/sdcard/RegisCar/360_evidencias/");
    public static final AppTarget TARGET_FONE = new AppTarget(
            "fone", "RegisCar Fone", "com.regiscar.fone",
            "regisba-ops/regiscar-fone", "/sdcard/RegisCar/fone/");
    public static final AppTarget TARGET_BOOT = new AppTarget(
            "boot", "RegisCar Boot", "com.regiscar.boot",
            "regisba-ops/regiscar-boot", "/sdcard/RegisCar/");
    public static final AppTarget TARGET_GARAGEM = new AppTarget(
            "garagem", "RegisCar Garagem", "com.regiscar.garagem",
            "regisba-ops/regiscar-garagem", "/sdcard/RegisCar/viva_cars/");

    public static final AppTarget[] ALL_TARGETS = new AppTarget[]{
            TARGET_LAUNCHER, TARGET_RADIO, TARGET_PLAYER, TARGET_CAM360, TARGET_FONE, TARGET_BOOT, TARGET_GARAGEM
    };

    public static class ReleaseInfo {
        public String tagName;
        public String title;
        public String body;
        public String publishedDate;
        public String apkUrl;
        public String apkName;
        public long apkSizeBytes;
        public int compareToInstalled; // >0 newer (or app not installed), 0 same, <0 older
        public boolean targetNotInstalled;
        public boolean isBetaOnly;
    }

    public static final String TEST_EMAIL = "regisba2026@gmail.com";
    public static final String ADMIN_EMAIL = "regisba@gmail.com";
    private static final String FIREBASE_RTDB = "https://regiscar-e09c4-default-rtdb.firebaseio.com";
    private static volatile Boolean cachedRemoteTester = null;
    private static volatile long cachedRemoteTesterMs = 0L;

    public boolean isTestAccount() {
        try {
            RegisCarCloudManager.CloudAccount acc = RegisCarCloudManager.getInstance(ctx).getAccount();
            if (acc != null && acc.userEmail != null) {
                String em = acc.userEmail.trim().toLowerCase(Locale.US);
                if (TEST_EMAIL.equals(em) || ADMIN_EMAIL.equals(em)) return true;
                if (cachedRemoteTester != null && (System.currentTimeMillis() - cachedRemoteTesterMs) < 300000L) {
                    return cachedRemoteTester;
                }
                // Fallback to persisted tester cache from last online check (for cold boot offline)
                SharedPreferences sp = ctx.getSharedPreferences("regiscar_tester_cache", Context.MODE_PRIVATE);
                if (em.equals(sp.getString("email", ""))) {
                    return sp.getBoolean("is_tester", false);
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /** Refreshes dynamic tester role from Firebase /testers/<emailKey> (called on background thread). */
    public boolean refreshIsTestAccountSync() {
        try {
            RegisCarCloudManager.CloudAccount acc = RegisCarCloudManager.getInstance(ctx).getAccount();
            if (acc == null || acc.userEmail == null || acc.userEmail.trim().isEmpty()) return false;
            String em = acc.userEmail.trim().toLowerCase(Locale.US);
            if (TEST_EMAIL.equals(em) || ADMIN_EMAIL.equals(em)) {
                cachedRemoteTester = true;
                cachedRemoteTesterMs = System.currentTimeMillis();
                return true;
            }
            String emailKey = em.replaceAll("[.#$\\[\\]/]", "_");
            HttpURLConnection c = null;
            try {
                URL u = new URL(FIREBASE_RTDB + "/testers/" + emailKey + ".json");
                c = (HttpURLConnection) u.openConnection();
                c.setRequestMethod("GET");
                c.setConnectTimeout(5000);
                c.setReadTimeout(6000);
                if (c.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    String raw = sb.toString().trim();
                    boolean isT = raw.startsWith("{") && !raw.equals("null");
                    cachedRemoteTester = isT;
                    cachedRemoteTesterMs = System.currentTimeMillis();
                    try {
                        ctx.getSharedPreferences("regiscar_tester_cache", Context.MODE_PRIVATE)
                                .edit().putString("email", em).putBoolean("is_tester", isT).apply();
                    } catch (Throwable ignored) {}
                    return isT;
                }
            } finally {
                if (c != null) c.disconnect();
            }
        } catch (Throwable ignored) {}
        return isTestAccount();
    }

    /**
     * Submits a Tester's Beta review (approved / rejected + mandatory reason) to Firebase RTDB
     * (/beta_feedback/<appId>/<safeTag>/<uid>). Does NOT auto-release to production — only Admins can release!
     */
    public boolean submitBetaReviewSync(String appId, String versionTag, boolean approved, String reason) {
        HttpURLConnection c = null;
        try {
            RegisCarCloudManager.CloudAccount acc = RegisCarCloudManager.getInstance(ctx).getAccount();
            if (acc == null || acc.userEmail == null || acc.userEmail.trim().isEmpty()) return false;
            String safeApp = (appId == null || appId.trim().isEmpty()) ? "launcher" : appId.trim();
            String cleanTag = (versionTag == null ? ("v" + getInstalledVersionName()) : versionTag.trim());
            if (!cleanTag.startsWith("v")) cleanTag = "v" + cleanTag;
            String safeTag = cleanTag.replace(".", "_").replace("/", "_");
            String whoKey = (acc.uid != null && !acc.uid.trim().isEmpty())
                    ? acc.uid.trim()
                    : acc.userEmail.trim().toLowerCase(Locale.US).replaceAll("[.#$\\[\\]/]", "_");

            String carModel = "";
            try {
                TripComputerStore.VehicleProfile vp = new TripComputerStore(ctx).loadVehicle();
                if (vp != null && vp.model != null) carModel = vp.model;
            } catch (Throwable ignored) {}

            JSONObject body = new JSONObject();
            body.put("uid", acc.uid != null ? acc.uid : "");
            body.put("email", acc.userEmail.trim().toLowerCase(Locale.US));
            body.put("name", acc.userName != null ? acc.userName : "");
            body.put("carModel", carModel);
            body.put("version", cleanTag);
            body.put("status", approved ? "approved" : "rejected");
            body.put("reason", reason != null ? reason.trim() : "");
            body.put("ts", System.currentTimeMillis());

            String urlStr = FIREBASE_RTDB + "/beta_feedback/" + safeApp + "/" + safeTag + "/" + whoKey + ".json";
            if (acc.idToken != null && !acc.idToken.trim().isEmpty()) {
                urlStr += "?auth=" + acc.idToken.trim();
            }
            c = (HttpURLConnection) new URL(urlStr).openConnection();
            c.setRequestMethod("PUT");
            c.setDoOutput(true);
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            byte[] bytes = body.toString().getBytes("UTF-8");
            c.getOutputStream().write(bytes);
            c.getOutputStream().flush();
            int code = c.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Throwable t) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private JSONObject fetchReleaseControlMap(String appId) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(FIREBASE_RTDB + "/release_control/" + appId + ".json");
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(5000);
            c.setReadTimeout(6000);
            if (c.getResponseCode() == 200) {
                BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                String raw = sb.toString().trim();
                if (raw.startsWith("{")) return new JSONObject(raw);
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
        return null;
    }

    public interface DownloadProgressListener {
        void onProgress(int percent, long downloadedBytes, long totalBytes);
    }

    private final Context ctx;
    private String lastError = "";

    public UpdateManager(Context context) {
        this.ctx = context.getApplicationContext();
    }

    public String getRepo() {
        return getRepoForTarget(TARGET_LAUNCHER);
    }

    public void setRepo(String repo) {
        setRepoForTarget(TARGET_LAUNCHER, repo);
    }

    public String getRepoForTarget(AppTarget target) {
        if (target == null) return DEFAULT_REPO;
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = TARGET_LAUNCHER.id.equals(target.id) ? KEY_REPO : ("github_repo_" + target.id);
        String r = sp.getString(key, target.defaultRepo);
        return (r == null || r.trim().isEmpty()) ? target.defaultRepo : r.trim();
    }

    public void setRepoForTarget(AppTarget target, String repo) {
        if (target == null) return;
        String clean = (repo == null) ? target.defaultRepo : repo.trim();
        clean = clean.replace("https://github.com/", "").replace("http://github.com/", "");
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        if (clean.isEmpty() || !clean.contains("/")) clean = target.defaultRepo;
        String key = TARGET_LAUNCHER.id.equals(target.id) ? KEY_REPO : ("github_repo_" + target.id);
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(key, clean).apply();
    }

    public String getInstalledVersionName() {
        String v = getInstalledVersionForPackage(ctx.getPackageName());
        return v.isEmpty() ? "1.0.0" : v;
    }

    public String getInstalledVersionForPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return "";
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(packageName, 0);
            return pi.versionName != null ? pi.versionName : "1.0.0";
        } catch (Exception e) {
            return "";
        }
    }

    public String getLastError() {
        return lastError;
    }

    public List<ReleaseInfo> fetchReleases() {
        return fetchReleasesForTarget(TARGET_LAUNCHER);
    }

    private static final long FIREBASE_CACHE_TTL_MS = 30L * 60L * 1000L; // 30 min shared cloud cache
    private static final long LOCAL_CACHE_TTL_MS = 15L * 60L * 1000L;    // 15 min local cache

    private JSONArray fetchFirebaseCachedReleases(String appId, boolean ignoreTtl) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(FIREBASE_RTDB + "/releases_cache/" + appId + ".json");
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() == 200) {
                BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                String raw = sb.toString().trim();
                if (raw.startsWith("{") && !raw.equals("null")) {
                    JSONObject wrap = new JSONObject(raw);
                    long updatedAt = wrap.optLong("updatedAt", 0L);
                    JSONArray items = wrap.optJSONArray("items");
                    if (items != null && items.length() > 0) {
                        if (ignoreTtl || (System.currentTimeMillis() - updatedAt) < FIREBASE_CACHE_TTL_MS) {
                            return items;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
        return null;
    }

    private void saveFirebaseCachedReleases(final String appId, final JSONArray compactItems) {
        if (compactItems == null || compactItems.length() == 0) return;
        HttpURLConnection c = null;
        try {
            JSONObject wrap = new JSONObject();
            wrap.put("updatedAt", System.currentTimeMillis());
            wrap.put("items", compactItems);
            URL u = new URL(FIREBASE_RTDB + "/releases_cache/" + appId + ".json");
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("PUT");
            c.setDoOutput(true);
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            byte[] payload = wrap.toString().getBytes("UTF-8");
            c.getOutputStream().write(payload);
            c.getOutputStream().flush();
            c.getResponseCode();
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private JSONArray buildCompactCacheArray(JSONArray ghArr) {
        JSONArray compact = new JSONArray();
        try {
            int max = Math.min(ghArr.length(), 15);
            for (int i = 0; i < max; i++) {
                JSONObject o = ghArr.optJSONObject(i);
                if (o == null || o.optBoolean("draft", false)) continue;
                JSONObject c = new JSONObject();
                c.put("tag_name", o.optString("tag_name", ""));
                c.put("name", o.optString("name", ""));
                c.put("body", o.optString("body", ""));
                c.put("published_at", o.optString("published_at", ""));
                c.put("prerelease", o.optBoolean("prerelease", false));
                JSONArray assets = o.optJSONArray("assets");
                JSONArray cAssets = new JSONArray();
                if (assets != null) {
                    for (int a = 0; a < assets.length(); a++) {
                        JSONObject as = assets.optJSONObject(a);
                        if (as != null && as.optString("name", "").toLowerCase(Locale.US).endsWith(".apk")) {
                            JSONObject ca = new JSONObject();
                            ca.put("name", as.optString("name", ""));
                            ca.put("browser_download_url", as.optString("browser_download_url", ""));
                            ca.put("size", as.optLong("size", 0));
                            cAssets.put(ca);
                            break;
                        }
                    }
                }
                c.put("assets", cAssets);
                compact.put(c);
            }
        } catch (Throwable ignored) {}
        return compact;
    }

    private JSONArray loadLocalCachedReleases(String appId, boolean ignoreTtl) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long ts = sp.getLong("cache_ts_" + appId, 0L);
            String json = sp.getString("cache_json_" + appId, "");
            if (!json.isEmpty() && (ignoreTtl || (System.currentTimeMillis() - ts) < LOCAL_CACHE_TTL_MS)) {
                return new JSONArray(json);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void saveLocalCachedReleases(String appId, JSONArray compact) {
        if (compact == null || compact.length() == 0) return;
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putLong("cache_ts_" + appId, System.currentTimeMillis())
                    .putString("cache_json_" + appId, compact.toString())
                    .apply();
        } catch (Throwable ignored) {}
    }

    public List<ReleaseInfo> fetchReleasesForTarget(AppTarget target) {
        lastError = "";
        List<ReleaseInfo> result = new ArrayList<ReleaseInfo>();
        if (target == null) target = TARGET_LAUNCHER;
        String repo = getRepoForTarget(target);
        String installed = getInstalledVersionForPackage(target.packageName);
        boolean notInstalled = installed.isEmpty();

        JSONArray arr = null;
        // 1. Try Firebase shared cache first (ZERO GitHub API rate limit!)
        arr = fetchFirebaseCachedReleases(target.id, false);
        // 2. Try local cache if fresh
        if (arr == null) {
            arr = loadLocalCachedReleases(target.id, false);
        }

        // 3. Only query GitHub API when caches are empty or expired
        if (arr == null) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL("https://api.github.com/repos/" + repo + "/releases?per_page=15");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "RegisCarLauncher/" + getInstalledVersionName());

                int code = conn.getResponseCode();
                if (code == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    JSONArray ghArr = new JSONArray(sb.toString());
                    arr = buildCompactCacheArray(ghArr);
                    saveLocalCachedReleases(target.id, arr);
                    saveFirebaseCachedReleases(target.id, arr);
                } else {
                    // Rate limited or temporary error: fallback gracefully to stale Firebase or local cache!
                    arr = fetchFirebaseCachedReleases(target.id, true);
                    if (arr == null) arr = loadLocalCachedReleases(target.id, true);
                    if (arr == null) {
                        if (code == 404) {
                            lastError = "Repositório \"" + repo + "\" não encontrado ou privado (HTTP 404).";
                        } else if (code == 403 || code == 429) {
                            lastError = "Limite do GitHub atingido (HTTP " + code + "). Atualize as Regras do Firebase para ativar o cache ilimitado.";
                        } else {
                            lastError = "Erro ao consultar GitHub (HTTP " + code + ").";
                        }
                        return result;
                    }
                }
            } catch (Exception e) {
                arr = fetchFirebaseCachedReleases(target.id, true);
                if (arr == null) arr = loadLocalCachedReleases(target.id, true);
                if (arr == null) {
                    lastError = "Falha de rede: " + e.getMessage();
                    return result;
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        }

        try {
            boolean isTester = refreshIsTestAccountSync();
            JSONObject ctrlMap = fetchReleaseControlMap(target.id);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                if (obj.optBoolean("draft", false)) continue;

                boolean ghPre = obj.optBoolean("prerelease", false);
                String tag = obj.optString("tag_name", "").trim();
                String safeTag = tag.replace(".", "_").replace("/", "_");
                JSONObject ctrl = (ctrlMap != null) ? ctrlMap.optJSONObject(safeTag) : null;
                boolean adminDisabled = (ctrl != null && ctrl.optBoolean("disabled", false));
                boolean adminBetaOnly = (ctrl != null && ctrl.optBoolean("betaOnly", false));
                boolean adminForcePublic = (ctrl != null && ctrl.optBoolean("forcePublic", false));

                // Non-test users NEVER see disabled releases or beta/prerelease test builds!
                if (!isTester) {
                    if (adminDisabled) continue;
                    if ((ghPre || adminBetaOnly) && !adminForcePublic) continue;
                }

                ReleaseInfo info = new ReleaseInfo();
                info.tagName = tag;
                info.isBetaOnly = ghPre || adminBetaOnly;
                info.title = obj.optString("name", "").trim();
                if (info.title.isEmpty()) info.title = target.displayName + " " + info.tagName;
                if (isTester && adminDisabled) {
                    info.title = "[⛔ DESATIVADA P/ USUÁRIOS] " + info.title;
                } else if (isTester && info.isBetaOnly && !adminForcePublic) {
                    info.title = "[🧪 TESTE BETA] " + info.title;
                }
                info.body = obj.optString("body", "").trim();
                info.publishedDate = formatIsoDate(obj.optString("published_at", ""));

                JSONArray assets = obj.optJSONArray("assets");
                if (assets != null) {
                    for (int a = 0; a < assets.length(); a++) {
                        JSONObject asset = assets.getJSONObject(a);
                        String aName = asset.optString("name", "");
                        if (aName.toLowerCase(Locale.US).endsWith(".apk")) {
                            info.apkName = aName;
                            info.apkUrl = asset.optString("browser_download_url", "");
                            info.apkSizeBytes = asset.optLong("size", 0);
                            break;
                        }
                    }
                }
                if (info.apkUrl == null || info.apkUrl.isEmpty()) continue;

                info.targetNotInstalled = notInstalled;
                info.compareToInstalled = notInstalled ? 1 : compareVersions(info.tagName, installed);
                result.add(info);
            }
        } catch (Exception e) {
            lastError = "Sem conexão com o servidor de atualizações (" + e.getClass().getSimpleName() + "). Verifique o Wi-Fi da central.";
        }
        return result;
    }

    public File downloadApk(ReleaseInfo release, DownloadProgressListener listener) {
        lastError = "";
        if (release == null || release.apkUrl == null || release.apkUrl.isEmpty()) {
            lastError = "Link do APK inválido.";
            return null;
        }
        File dir = resolveDownloadDir();
        if (!dir.exists()) dir.mkdirs();

        String safeName = release.apkName;
        if (safeName == null || safeName.trim().isEmpty()) {
            safeName = "RegisCar-" + release.tagName + ".apk";
        }
        safeName = safeName.replaceAll("[^a-zA-Z0-9._-]", "_");
        File outFile = new File(dir, safeName);
        File tmpFile = new File(dir, safeName + ".part");

        HttpURLConnection conn = null;
        InputStream in = null;
        FileOutputStream fos = null;
        try {
            String currentUrl = release.apkUrl;
            int redirects = 0;
            while (redirects < 6) {
                URL u = new URL(currentUrl);
                conn = (HttpURLConnection) u.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("User-Agent", "RegisCarLauncher/" + getInstalledVersionName());
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (loc == null || loc.isEmpty()) break;
                    currentUrl = loc;
                    redirects++;
                    continue;
                }
                if (code != 200) {
                    lastError = "Falha no download (HTTP " + code + ").";
                    return null;
                }
                break;
            }
            if (conn == null) {
                lastError = "Falha ao conectar ao servidor de download.";
                return null;
            }

            long total = conn.getContentLength();
            if (total <= 0) total = release.apkSizeBytes;

            in = new BufferedInputStream(conn.getInputStream());
            fos = new FileOutputStream(tmpFile);
            byte[] buf = new byte[16384];
            long downloaded = 0;
            int read;
            int lastPct = -1;
            while ((read = in.read(buf)) != -1) {
                fos.write(buf, 0, read);
                downloaded += read;
                if (listener != null) {
                    int pct = (total > 0) ? (int) Math.min(100, (downloaded * 100L) / total) : -1;
                    if (pct != lastPct) {
                        lastPct = pct;
                        listener.onProgress(pct, downloaded, total);
                    }
                }
            }
            fos.flush();
            fos.close();
            fos = null;
            in.close();
            in = null;

            if (outFile.exists()) outFile.delete();
            if (!tmpFile.renameTo(outFile)) {
                lastError = "Não foi possível salvar o APK em " + outFile.getAbsolutePath();
                return null;
            }
            ApkContentProvider.getUriForFile(outFile);
            return outFile;
        } catch (Exception e) {
            lastError = "Erro ao baixar APK: " + e.getMessage();
            if (tmpFile.exists()) tmpFile.delete();
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (fos != null) fos.close(); } catch (Exception ignored) {}
            if (conn != null) conn.disconnect();
        }
    }

    public boolean canInstallPackages(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return activity.getPackageManager().canRequestPackageInstalls();
        }
        return true;
    }

    public void openUnknownSourcesSettings(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(i);
            } catch (Exception ignored) {
                activity.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
            }
        }
    }

    public boolean launchApkInstaller(Activity activity, File apkFile) {
        try {
            Uri uri = ApkContentProvider.getUriForFile(apkFile);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
            return true;
        } catch (Exception e) {
            lastError = "Erro ao abrir instalador: " + e.getMessage();
            return false;
        }
    }

    public void launchUninstallCurrent(Activity activity) {
        launchUninstallPackage(activity, activity.getPackageName());
    }

    public void launchUninstallPackage(Activity activity, String packageName) {
        Intent intent = new Intent(Intent.ACTION_DELETE);
        intent.setData(Uri.parse("package:" + packageName));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.startActivity(intent);
    }

    private File resolveDownloadDir() {
        try {
            File pub = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (pub != null && (pub.exists() || pub.mkdirs()) && pub.canWrite()) {
                return pub;
            }
        } catch (Exception ignored) {}
        File ext = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (ext != null && (ext.exists() || ext.mkdirs())) return ext;
        return ctx.getCacheDir();
    }

    public static int compareVersions(String v1, String v2) {
        int[] p1 = parseVersionParts(v1);
        int[] p2 = parseVersionParts(v2);
        int len = Math.max(p1.length, p2.length);
        for (int i = 0; i < len; i++) {
            int a = (i < p1.length) ? p1[i] : 0;
            int b = (i < p2.length) ? p2[i] : 0;
            if (a != b) return a > b ? 1 : -1;
        }
        return 0;
    }

    private static int[] parseVersionParts(String v) {
        if (v == null) return new int[]{0};
        String clean = v.trim();
        if (clean.startsWith("v") || clean.startsWith("V")) clean = clean.substring(1);
        int dash = clean.indexOf('-');
        if (dash > 0) clean = clean.substring(0, dash);
        String[] segs = clean.split("\\.");
        int[] out = new int[segs.length];
        for (int i = 0; i < segs.length; i++) {
            try {
                out[i] = Integer.parseInt(segs[i].replaceAll("[^0-9]", ""));
            } catch (Exception e) {
                out[i] = 0;
            }
        }
        return out;
    }

    private static String formatIsoDate(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            in.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = in.parse(iso);
            if (d != null) {
                return new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("pt", "BR")).format(d);
            }
        } catch (Exception ignored) {}
        return iso.length() >= 10 ? iso.substring(0, 10) : iso;
    }

    public static String formatSize(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024 * 1024) {
            return String.format(new Locale("pt", "BR"), "%.0f KB", bytes / 1024.0);
        }
        return String.format(new Locale("pt", "BR"), "%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
