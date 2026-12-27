package com.regiscar.launcher;

import android.text.TextUtils;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

public class WeatherService {
    public static class WeatherInfo {
        public String city = "";
        public int tempC = Integer.MIN_VALUE;
        public int humidity = -1;
        public int windKmh = -1;
        public String condition = "";
        public String iconSymbol = "";
        public String source = ""; // "GPS" ou "Rede"
        public double lat = 0;
        public double lon = 0;
    }

    public static WeatherInfo fetchCurrentWeather(Double gpsLat, Double gpsLon) {
        WeatherInfo info = new WeatherInfo();
        try {
            double lat = 0;
            double lon = 0;
            boolean hasCoords = false;

            if (gpsLat != null && gpsLon != null && (Math.abs(gpsLat) > 0.001 || Math.abs(gpsLon) > 0.001)) {
                lat = gpsLat;
                lon = gpsLon;
                hasCoords = true;
                info.source = "GPS";
                info.city = reverseGeocodeCity(lat, lon);
            }

            if (!hasCoords) {
                String locJson = httpGet("http://ip-api.com/json/?fields=status,city,lat,lon", 5000);
                if (!TextUtils.isEmpty(locJson)) {
                    JSONObject loc = new JSONObject(locJson);
                    if ("success".equalsIgnoreCase(loc.optString("status"))) {
                        info.city = loc.optString("city", "");
                        lat = loc.optDouble("lat", 0);
                        lon = loc.optDouble("lon", 0);
                        hasCoords = (Math.abs(lat) > 0.001 || Math.abs(lon) > 0.001);
                        info.source = "Rede";
                    }
                }
            }

            if (!hasCoords) return info;
            info.lat = lat;
            info.lon = lon;

            String url = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code,is_day&timezone=auto",
                    lat, lon);
            String wJson = httpGet(url, 6000);
            if (!TextUtils.isEmpty(wJson)) {
                JSONObject w = new JSONObject(wJson);
                JSONObject cur = w.optJSONObject("current");
                if (cur != null) {
                    info.tempC = (int) Math.round(cur.optDouble("temperature_2m", 0));
                    info.humidity = (int) Math.round(cur.optDouble("relative_humidity_2m", -1));
                    info.windKmh = (int) Math.round(cur.optDouble("wind_speed_10m", -1));
                    int code = cur.optInt("weather_code", 0);
                    boolean isDay = cur.optInt("is_day", 1) == 1;
                    info.condition = decodeWmo(code);
                    info.iconSymbol = decodeSymbol(code, isDay);
                }
            }
        } catch (Exception ignored) {
        }
        return info;
    }

    private static String reverseGeocodeCity(double lat, double lon) {
        try {
            String url = String.format(Locale.US,
                    "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.5f&longitude=%.5f&localityLanguage=pt",
                    lat, lon);
            String json = httpGet(url, 4500);
            if (!TextUtils.isEmpty(json)) {
                JSONObject o = new JSONObject(json);
                String city = o.optString("city", "");
                if (TextUtils.isEmpty(city)) city = o.optString("locality", "");
                if (TextUtils.isEmpty(city)) city = o.optString("principalSubdivision", "");
                return city;
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static String decodeWmo(int code) {
        if (code == 0) return "Céu limpo";
        if (code <= 3) return "Parc. nublado";
        if (code <= 48) return "Neblina";
        if (code <= 57) return "Garoa";
        if (code <= 67) return "Chuva";
        if (code <= 82) return "Pancadas";
        if (code >= 95) return "Tempestade";
        return "Instável";
    }

    private static String decodeSymbol(int code, boolean isDay) {
        if (code == 0) return isDay ? "☀" : "☾";
        if (code <= 3) return isDay ? "⛅" : "☁";
        if (code <= 48) return "☁";
        if (code <= 82) return "🌧";
        if (code >= 95) return "⛈";
        return "☁";
    }

    private static String httpGet(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestProperty("User-Agent", "RegisCarLauncher/1.2");
        try {
            if (conn.getResponseCode() != 200) return null;
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }
}
