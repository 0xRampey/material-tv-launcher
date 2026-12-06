package com.rampey.materialtv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Stores the user's home city (or resolves approximate city/coordinates via ipwho.is on explicit voice queries)
 * so Veronica always knows where she is and reports accurate Open-Meteo weather.
 */
final class VoiceLocation {
    private static final String PREFS = "veronica_location";
    private static final String KEY_CITY = "city";
    private static final String KEY_LABEL = "label";
    private static final String KEY_LAT = "lat";
    private static final String KEY_LON = "lon";
    private static final String KEY_AUTO_AT = "auto_at";
    private static final long AUTO_TTL_MS = 6 * 3_600_000L;

    static final class Place {
        final String label;
        final double lat;
        final double lon;

        Place(String label, double lat, double lon) {
            this.label = label;
            this.lat = lat;
            this.lon = lon;
        }
    }

    private VoiceLocation() {
    }

    static String savedLabel(Context context) {
        if (context == null) return "";
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return prefs.getString(KEY_LABEL, "");
    }

    static Place savedPlace(Context context) {
        if (context == null) return null;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String label = prefs.getString(KEY_LABEL, "");
        float lat = prefs.getFloat(KEY_LAT, Float.NaN);
        float lon = prefs.getFloat(KEY_LON, Float.NaN);
        if (label.isEmpty() || Float.isNaN(lat) || Float.isNaN(lon)) return null;
        return new Place(label, lat, lon);
    }

    static Place setHomeCity(Context context, String city) {
        if (context == null) return null;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String clean = city == null ? "" : city.trim();
        if (clean.isEmpty()) {
            prefs.edit().clear().apply();
            return null;
        }
        Place geo = geocode(clean);
        if (geo != null) {
            prefs.edit()
                    .putString(KEY_CITY, clean)
                    .putString(KEY_LABEL, geo.label)
                    .putFloat(KEY_LAT, (float) geo.lat)
                    .putFloat(KEY_LON, (float) geo.lon)
                    .putLong(KEY_AUTO_AT, 0L)
                    .apply();
            return geo;
        }
        return null;
    }

    static Place resolveCurrent(Context context) {
        if (context == null) return null;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String manualCity = prefs.getString(KEY_CITY, "");
        Place saved = savedPlace(context);
        if (!manualCity.isEmpty() && saved != null) return saved;
        long autoAt = prefs.getLong(KEY_AUTO_AT, 0L);
        if (saved != null && System.currentTimeMillis() - autoAt < AUTO_TTL_MS) return saved;
        Place auto = geolocateIp();
        if (auto != null) {
            prefs.edit()
                    .putString(KEY_CITY, "")
                    .putString(KEY_LABEL, auto.label)
                    .putFloat(KEY_LAT, (float) auto.lat)
                    .putFloat(KEY_LON, (float) auto.lon)
                    .putLong(KEY_AUTO_AT, System.currentTimeMillis())
                    .apply();
            return auto;
        }
        return saved;
    }

    static Place geocode(String city) {
        try {
            String url = "https://geocoding-api.open-meteo.com/v1/search?name="
                    + URLEncoder.encode(city, "UTF-8") + "&count=1&language=en&format=json";
            JSONObject json = new JSONObject(httpGet(url, 2500));
            JSONArray results = json.optJSONArray("results");
            if (results == null || results.length() == 0) return null;
            JSONObject first = results.optJSONObject(0);
            if (first == null) return null;
            String name = first.optString("name", city);
            String admin1 = first.optString("admin1", "");
            String country = first.optString("country", "");
            StringBuilder label = new StringBuilder(name);
            if (!admin1.isEmpty() && !admin1.equalsIgnoreCase(name)) label.append(", ").append(admin1);
            if (!country.isEmpty()) label.append(", ").append(country);
            return new Place(label.toString(), first.getDouble("latitude"), first.getDouble("longitude"));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Place geolocateIp() {
        try {
            JSONObject json = new JSONObject(httpGet("https://ipwho.is/", 2500));
            if (!json.optBoolean("success", false)) return null;
            String city = json.optString("city", "");
            String region = json.optString("region", "");
            String country = json.optString("country", "");
            double lat = json.getDouble("latitude");
            double lon = json.getDouble("longitude");
            StringBuilder label = new StringBuilder();
            if (!city.isEmpty()) label.append(city);
            if (!region.isEmpty() && !region.equalsIgnoreCase(city)) {
                if (label.length() > 0) label.append(", ");
                label.append(region);
            }
            if (!country.isEmpty()) {
                if (label.length() > 0) label.append(", ");
                label.append(country);
            }
            return new Place(label.length() > 0 ? label.toString() : "Current location", lat, lon);
        } catch (Exception ignored) {
            return null;
        }
    }

    static String httpGet(String url, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("User-Agent", "MaterialTVLauncher/0.1.5");
        if (c.getResponseCode() >= 400) throw new IllegalStateException("HTTP " + c.getResponseCode());
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) buf.write(b, 0, n);
            return buf.toString(StandardCharsets.UTF_8.name());
        }
    }
}
