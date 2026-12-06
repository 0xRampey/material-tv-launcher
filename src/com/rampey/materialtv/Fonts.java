package com.rampey.materialtv;

import android.content.Context;
import android.graphics.Typeface;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Process-wide Google Sans Flex Typeface cache so screens and overlays avoid re-parsing the 3.9 MB font file. */
final class Fonts {
    private static final Map<Integer, Typeface> CACHE = new ConcurrentHashMap<>();

    private Fonts() {
    }

    static Typeface get(Context context, int weight, int opsz) {
        int key = weight * 100 + opsz;
        Typeface cached = CACHE.get(key);
        if (cached != null) return cached;
        Typeface built;
        try {
            built = new Typeface.Builder(context.getAssets(), "fonts/GoogleSansFlex.ttf")
                    .setFontVariationSettings("'wght' " + weight + ", 'opsz' " + opsz + ", 'ROND' 0")
                    .build();
        } catch (RuntimeException e) {
            built = Typeface.create("sans-serif", weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
        }
        Typeface existing = CACHE.putIfAbsent(key, built);
        return existing != null ? existing : built;
    }
}
