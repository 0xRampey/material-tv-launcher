package com.rampey.materialtv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * On-demand Open-Meteo live weather lookup (only when a spoken request explicitly asks about weather).
 * Uses the saved home city (or IP geolocation) and Open-Meteo geocoding for requested cities.
 */
final class VoiceWeather {
    private static final Pattern WEATHER_WORDS = Pattern.compile(
            "\\b(?:weather|temperature|temp|forecast|rain|raining|rainy|umbrella|humidity|humid|hot|cold|warm|cool|sunny|cloudy|climate|monsoon)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IN_CITY = Pattern.compile(
            "\\b(?:in|at|for)\\s+([A-Za-z][A-Za-z\\s]{1,30})$",
            Pattern.CASE_INSENSITIVE);

    private VoiceWeather() {
    }

    static boolean isWeatherAsk(String text) {
        return text != null && WEATHER_WORDS.matcher(text).find();
    }

    static String fetchForQuestion(Context context, String text) {
        if (!isWeatherAsk(text)) return null;
        String requestedCity = "";
        String cleaned = text.replaceAll("[^A-Za-z0-9\\s]", " ").replaceAll("\\s+", " ").trim();
        Matcher m = IN_CITY.matcher(cleaned);
        if (m.find()) {
            String candidate = m.group(1).trim();
            if (!candidate.equalsIgnoreCase("today") && !candidate.equalsIgnoreCase("now")
                    && !candidate.equalsIgnoreCase("tomorrow") && !candidate.equalsIgnoreCase("outside")
                    && !candidate.equalsIgnoreCase("here") && !candidate.equalsIgnoreCase("my area")) {
                requestedCity = candidate;
            }
        }
        VoiceLocation.Place place = requestedCity.isEmpty()
                ? VoiceLocation.resolveCurrent(context)
                : VoiceLocation.geocode(requestedCity);
        if (place == null) return null;

        try {
            String url = String.format(Locale.ROOT,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                            + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m"
                            + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=2&timezone=auto",
                    place.lat, place.lon);
            JSONObject json = new JSONObject(VoiceLocation.httpGet(url, 3000));
            JSONObject cur = json.optJSONObject("current");
            if (cur == null) return null;
            int temp = (int) Math.round(cur.optDouble("temperature_2m"));
            int feels = (int) Math.round(cur.optDouble("apparent_temperature"));
            int hum = cur.optInt("relative_humidity_2m");
            int wind = (int) Math.round(cur.optDouble("wind_speed_10m"));
            String cond = describeWmo(cur.optInt("weather_code", -1));

            String dailyNote = "";
            JSONObject daily = json.optJSONObject("daily");
            if (daily != null) {
                JSONArray hi = daily.optJSONArray("temperature_2m_max");
                JSONArray lo = daily.optJSONArray("temperature_2m_min");
                JSONArray rain = daily.optJSONArray("precipitation_probability_max");
                if (hi != null && lo != null && hi.length() > 0 && lo.length() > 0) {
                    dailyNote = String.format(Locale.ROOT, ", today's high %d C and low %d C",
                            Math.round(hi.optDouble(0)), Math.round(lo.optDouble(0)));
                }
                if (rain != null && rain.length() > 0) {
                    dailyNote += ", rain chance " + rain.optInt(0) + "%";
                }
                if (hi != null && lo != null && hi.length() > 1 && lo.length() > 1) {
                    dailyNote += String.format(Locale.ROOT, "; tomorrow %s with high %d C and low %d C",
                            rain != null && rain.length() > 1 && rain.optInt(1) >= 40 ? "chance of rain" : "mostly clear",
                            Math.round(hi.optDouble(1)), Math.round(lo.optDouble(1)));
                }
            }
            return place.label + ": " + cond + ", " + temp + " C (feels like " + feels + " C), humidity "
                    + hum + "%, wind " + wind + " km/h" + dailyNote;
        } catch (Exception unavailable) {
            return null;
        }
    }

    private static String describeWmo(int code) {
        if (code == 0) return "clear sky";
        if (code == 1) return "mainly clear";
        if (code == 2) return "partly cloudy";
        if (code == 3) return "overcast";
        if (code == 45 || code == 48) return "foggy";
        if (code >= 51 && code <= 57) return "drizzle";
        if (code >= 61 && code <= 67) return "rain";
        if (code >= 71 && code <= 77) return "snow";
        if (code >= 80 && code <= 82) return "rain showers";
        if (code >= 95) return "thunderstorm";
        return "mild";
    }
}
