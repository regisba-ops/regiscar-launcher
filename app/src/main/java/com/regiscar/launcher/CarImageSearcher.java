package com.regiscar.launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CarImageSearcher {
    public static class SearchResult {
        public final String title;
        public final String thumbUrl;
        public final String fullUrl;

        public SearchResult(String title, String thumbUrl, String fullUrl) {
            this.title = title;
            this.thumbUrl = thumbUrl;
            this.fullUrl = fullUrl;
        }
    }

    public static List<SearchResult> searchRearCarImages(String carQuery) {
        List<SearchResult> results = new ArrayList<>();
        if (TextUtils.isEmpty(carQuery)) return results;
        Set<String> seen = new LinkedHashSet<>();

        // 1. Primary: Bing Images async endpoint with Desktop Chrome UA (returns crisp real rear car photos)
        try {
            String q = carQuery.trim() + " traseira rear view";
            String url = "https://www.bing.com/images/async?q=" + URLEncoder.encode(q, "UTF-8") + "&first=1&count=15";
            String html = httpGetString(url, 8000,
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            if (!TextUtils.isEmpty(html)) {
                Pattern pPair = Pattern.compile("murl&quot;:&quot;(https?://[^&]+?)&quot;.*?turl&quot;:&quot;(https?://[^&]+?)&quot;");
                Matcher m = pPair.matcher(html);
                while (m.find() && results.size() < 12) {
                    String full = decodeHtmlUrl(m.group(1));
                    String thumb = decodeHtmlUrl(m.group(2));
                    if (seen.add(full)) {
                        results.add(new SearchResult(carQuery.trim(), thumb, full));
                    }
                }
                if (results.size() < 6) {
                    Pattern pMurl = Pattern.compile("murl&quot;:&quot;(https?://[^&]+?)&quot;");
                    Matcher m2 = pMurl.matcher(html);
                    while (m2.find() && results.size() < 12) {
                        String full = decodeHtmlUrl(m2.group(1));
                        if (seen.add(full)) {
                            results.add(new SearchResult(carQuery.trim(), full, full));
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // 2. Fallback / Supplement: Wikimedia Commons API (clean real rear-view car photos)
        if (results.size() < 6) {
            try {
                String cleanEn = translateSimpleColors(carQuery.trim()) + " rear";
                String api = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrlimit=12&prop=imageinfo&iiprop=url|mime&iiurlwidth=560&format=json&gsrsearch="
                        + URLEncoder.encode(cleanEn, "UTF-8");
                String json = httpGetString(api, 7000, "RegisCarLauncher/2.0 (Android; contact@regiscar.local)");
                if (!TextUtils.isEmpty(json)) {
                    JSONObject root = new JSONObject(json);
                    JSONObject query = root.optJSONObject("query");
                    JSONObject pages = query != null ? query.optJSONObject("pages") : null;
                    if (pages != null) {
                        Iterator<String> keys = pages.keys();
                        while (keys.hasNext() && results.size() < 12) {
                            JSONObject page = pages.optJSONObject(keys.next());
                            if (page == null) continue;
                            JSONArray ii = page.optJSONArray("imageinfo");
                            if (ii == null || ii.length() == 0) continue;
                            JSONObject info = ii.optJSONObject(0);
                            if (info == null) continue;
                            String mime = info.optString("mime", "");
                            if (!mime.startsWith("image/jpeg") && !mime.startsWith("image/png")) continue;
                            String thumb = info.optString("thumburl", info.optString("url", ""));
                            String full = info.optString("thumburl", info.optString("url", ""));
                            if (!TextUtils.isEmpty(full) && seen.add(full)) {
                                String title = page.optString("title", carQuery).replace("File:", "").replaceAll("\\.[^.]+$", "");
                                results.add(new SearchResult(title, thumb, full));
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return results;
    }

    private static String translateSimpleColors(String q) {
        String s = q.toLowerCase(Locale.US);
        s = s.replace("prata", "silver").replace("preto", "black").replace("branco", "white")
                .replace("vermelho", "red").replace("azul", "blue").replace("cinza", "gray");
        return s;
    }

    public static Bitmap downloadBitmap(String urlStr, int maxDim) {
        if (TextUtils.isEmpty(urlStr)) return null;
        try {
            byte[] bytes = httpGetBytes(urlStr, 8000,
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            if (bytes == null || bytes.length < 200) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            int sample = 1;
            while (maxDim > 0 && (o.outWidth / sample) > maxDim * 2 && (o.outHeight / sample) > maxDim * 2) {
                sample *= 2;
            }
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o2);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static File saveCarToGarage(String displayName, String imageUrl, String fallbackThumbUrl) {
        Bitmap bmp = downloadBitmap(imageUrl, 640);
        if (bmp == null && !TextUtils.isEmpty(fallbackThumbUrl)) {
            bmp = downloadBitmap(fallbackThumbUrl, 640);
        }
        if (bmp == null) return null;

        try {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            int maxSide = 640;
            if (w > maxSide || h > maxSide) {
                float ratio = Math.min((float) maxSide / w, (float) maxSide / h);
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(w * ratio)), Math.max(1, Math.round(h * ratio)), true);
                if (scaled != bmp) bmp.recycle();
                bmp = scaled;
            }

            File dir = new File(Environment.getExternalStorageDirectory(), "RegisCar/cars");
            if (!dir.exists()) dir.mkdirs();

            String safe = displayName.trim().replaceAll("[^a-zA-Z0-9\\u00C0-\\u017F _-]", "").replaceAll("\\s+", "_");
            if (safe.isEmpty()) safe = "Meu_Carro_" + System.currentTimeMillis();
            if (safe.length() > 42) safe = safe.substring(0, 42);

            File outFile = new File(dir, safe + ".jpg");
            int suffix = 2;
            while (outFile.exists()) {
                outFile = new File(dir, safe + "_" + suffix + ".jpg");
                suffix++;
            }

            FileOutputStream fos = new FileOutputStream(outFile);
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            fos.flush();
            fos.close();
            bmp.recycle();
            return outFile;
        } catch (Exception e) {
            return null;
        }
    }

    private static String decodeHtmlUrl(String s) {
        return s.replace("&amp;", "&").replace("\\u0026", "&").replace("\\/", "/");
    }

    private static String httpGetString(String urlStr, int timeoutMs, String ua) throws Exception {
        byte[] data = httpGetBytes(urlStr, timeoutMs, ua);
        return data != null ? new String(data, "UTF-8") : null;
    }

    private static byte[] httpGetBytes(String urlStr, int timeoutMs, String ua) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", ua);
        conn.setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9,en;q=0.8");
        try {
            if (conn.getResponseCode() != 200) return null;
            InputStream is = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 6 * 1024 * 1024) break;
            }
            is.close();
            return bos.toByteArray();
        } finally {
            conn.disconnect();
        }
    }
}
