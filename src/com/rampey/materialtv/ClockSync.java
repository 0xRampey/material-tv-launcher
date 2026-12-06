package com.rampey.materialtv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateFormat;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Offline-resilient wall clock helper.
 * When a TV without a battery-backed RTC boots offline (resetting System.currentTimeMillis() to epoch or build date),
 * this falls back to the last known valid wall-clock checkpoint advanced by SystemClock.elapsedRealtime().
 */
final class ClockSync {
    /** 2024-01-01T00:00:00Z — anything older indicates an unsynced RTC/epoch clock. */
    private static final long MIN_VALID_WALL_MS = 1704067200000L;
    private static final long SAVE_INTERVAL_MS = 5 * 60_000L;
    private static final String PREFS = "clock_sync";
    private static final String KEY_WALL = "wall_ms";
    private static final String KEY_ELAPSED = "elapsed_ms";
    private static final String KEY_BOOT = "boot_count";

    private static long lastSavedElapsed = -SAVE_INTERVAL_MS;
    private static int cachedBootCount = Integer.MIN_VALUE;
    private static String lastTimePattern = "";
    private static Locale lastLocale;
    private static SimpleDateFormat timeFmt;
    private static SimpleDateFormat dateFmt;

    private ClockSync() {
    }

    static boolean isSystemClockSane() {
        return System.currentTimeMillis() >= MIN_VALID_WALL_MS;
    }

    static long nowMillis(Context context) {
        long sys = System.currentTimeMillis();
        long elapsed = SystemClock.elapsedRealtime();
        int bootCount = bootCount(context);
        if (context == null) return sys;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (sys >= MIN_VALID_WALL_MS) {
            int savedBoot = prefs.getInt(KEY_BOOT, -1);
            if (elapsed - lastSavedElapsed >= SAVE_INTERVAL_MS || savedBoot != bootCount || !prefs.contains(KEY_WALL)) {
                lastSavedElapsed = elapsed;
                prefs.edit()
                        .putLong(KEY_WALL, sys)
                        .putLong(KEY_ELAPSED, elapsed)
                        .putInt(KEY_BOOT, bootCount)
                        .apply();
            }
            return sys;
        }
        long savedWall = prefs.getLong(KEY_WALL, 0L);
        if (savedWall < MIN_VALID_WALL_MS) return sys;
        long savedElapsed = prefs.getLong(KEY_ELAPSED, 0L);
        int savedBoot = prefs.getInt(KEY_BOOT, -1);
        if (bootCount >= 0 && bootCount == savedBoot && elapsed >= savedElapsed) {
            return savedWall + (elapsed - savedElapsed);
        }
        return savedWall + Math.max(0L, elapsed);
    }

    static Calendar calendar(Context context) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(nowMillis(context));
        return cal;
    }

    static synchronized String formatTime(Context context, long millis) {
        String pattern = context != null && DateFormat.is24HourFormat(context) ? "H:mm" : "h:mm";
        Locale loc = Locale.getDefault();
        if (timeFmt == null || !pattern.equals(lastTimePattern) || !loc.equals(lastLocale)) {
            lastTimePattern = pattern;
            lastLocale = loc;
            timeFmt = new SimpleDateFormat(pattern, loc);
            dateFmt = new SimpleDateFormat("EEEE, MMMM d", loc);
        }
        return timeFmt.format(new Date(millis));
    }

    static synchronized String formatDate(long millis) {
        Locale loc = Locale.getDefault();
        if (dateFmt == null || !loc.equals(lastLocale)) {
            lastLocale = loc;
            dateFmt = new SimpleDateFormat("EEEE, MMMM d", loc);
        }
        return dateFmt.format(new Date(millis));
    }

    static IntentFilter timeChangeFilter() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_DATE_CHANGED);
        return filter;
    }

    static void registerTimeReceiver(Context context, BroadcastReceiver receiver) {
        if (context == null || receiver == null) return;
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, timeChangeFilter(), Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(receiver, timeChangeFilter());
        }
    }

    private static int bootCount(Context context) {
        if (cachedBootCount != Integer.MIN_VALUE) return cachedBootCount;
        if (context == null) return -1;
        try {
            cachedBootCount = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
            return cachedBootCount;
        } catch (RuntimeException ignored) {
            return -1;
        }
    }
}
