package com.rampey.materialtv;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight local persistence for app launches so the dock remembers the user's most-used apps
 * even when PACKAGE_USAGE_STATS is unavailable, reset, or broken by an offline/skewed system clock.
 * Recency uses a monotonic launch sequence number instead of wall-clock timestamps.
 */
final class AppUsageStore {
    private static final String PREFS = "app_usage";
    private static final String KEY_SEQ = "launch_seq";
    private static final String KEY_DOCK = "saved_dock";
    private static final String PREFIX_COUNT = "c:";
    private static final String PREFIX_SEQ = "s:";

    private AppUsageStore() {
    }

    static void recordLaunch(Context context, String pkg) {
        if (context == null || pkg == null || pkg.isEmpty() || pkg.startsWith("input:")) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long seq = prefs.getLong(KEY_SEQ, 0L) + 1L;
        int count = prefs.getInt(PREFIX_COUNT + pkg, 0) + 1;
        prefs.edit()
                .putLong(KEY_SEQ, seq)
                .putInt(PREFIX_COUNT + pkg, count)
                .putLong(PREFIX_SEQ + pkg, seq)
                .apply();
    }

    static Map<String, Integer> counts(Context context) {
        Map<String, Integer> out = new HashMap<>();
        if (context == null) return out;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (key.startsWith(PREFIX_COUNT) && entry.getValue() instanceof Number) {
                int count = ((Number) entry.getValue()).intValue();
                if (count > 0) out.put(key.substring(PREFIX_COUNT.length()), count);
            }
        }
        return out;
    }

    static Map<String, Long> sequences(Context context) {
        Map<String, Long> out = new HashMap<>();
        if (context == null) return out;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (key.startsWith(PREFIX_SEQ) && entry.getValue() instanceof Number) {
                long seq = ((Number) entry.getValue()).longValue();
                if (seq > 0L) out.put(key.substring(PREFIX_SEQ.length()), seq);
            }
        }
        return out;
    }

    static void saveDock(Context context, List<String> dockItems) {
        if (context == null || dockItems == null) return;
        List<String> pkgs = new ArrayList<>();
        for (String item : dockItems) {
            if (item != null && !item.isEmpty() && !item.startsWith("input:")) pkgs.add(item);
        }
        if (pkgs.isEmpty()) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DOCK, TextUtils.join(",", pkgs))
                .apply();
    }

    static List<String> savedDock(Context context) {
        List<String> out = new ArrayList<>();
        if (context == null) return out;
        String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_DOCK, "");
        if (raw == null || raw.isEmpty()) return out;
        for (String part : raw.split(",")) {
            if (!part.isEmpty()) out.add(part);
        }
        return out;
    }
}
