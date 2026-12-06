package com.rampey.materialtv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Instant (< 2 ms) deterministic fast-path for unambiguous local TV commands after STT:
 * app launches (with phonetic/fuzzy matching for local app names), media/volume/navigation,
 * HDMI inputs, and explicit "<play/search/open> <query> on <app>" requests.
 * Complex, conversational, or ambiguous requests fall through to VoiceAgent.
 */
final class VoiceFastPath {
    private static final Pattern ON_APP = Pattern.compile(
            "^(?:play|search(?: for)?|find|watch|look up|open)\\s+(.+?)\\s+(?:on|in)\\s+(.+)$");
    private static final Pattern SET_CITY = Pattern.compile(
            "^(?:set (?:my |our )?(?:location|city) to|i live in|my city is|we are in|i am in)\\s+([a-z][a-z\\s]{1,30})$");
    private static final Pattern OPEN_APP = Pattern.compile("^(?:open|openen|opening|launch|start|go to|switch to)\\s+(.+)$");

    private VoiceFastPath() {
    }

    static VoiceAgent.Result tryMatch(String rawText, JSONObject context) {
        if (rawText == null || context == null) return null;
        String text = clean(rawText);
        if (text.isEmpty()) return null;

        // 1. Simple system / media / volume commands
        VoiceAgent.Result simple = matchSimple(text, context);
        if (simple != null) return simple;

        Matcher setCity = SET_CITY.matcher(text);
        if (setCity.matches()) {
            String city = setCity.group(1).trim();
            return actionResult("Setting location to " + city, "location", new Object[]{"city", city});
        }

        // 2. Explicit "<play/search/open> <query> on <app>"
        Matcher onApp = ON_APP.matcher(text);
        if (onApp.matches()) {
            String query = clean(onApp.group(1));
            String target = clean(onApp.group(2));
            if (!query.isEmpty() && !target.isEmpty()) {
                JSONObject app = matchApp(target, context.optJSONArray("apps"));
                if (app != null) {
                    String pkg = app.optString("package");
                    String name = app.optString("name", pkg);
                    boolean canPlay = app.optBoolean("content_play_intent");
                    boolean canSearch = app.optBoolean("content_search_intent");
                    boolean wantsPlay = text.startsWith("play ") || text.startsWith("watch ");
                    if (canPlay || canSearch) {
                        String mode = (wantsPlay && canPlay) ? "play" : "search";
                        return actionResult((wantsPlay ? "Requesting in " : "Searching ") + name,
                                "content", new Object[]{"package", pkg, "query", query, "mode", mode});
                    }
                    // App has no search/play intent (e.g. Netflix/Prime/Z5): let VoiceAgent explain or open honestly.
                    return null;
                }
            }
        }

        // 3. Open / launch app or switch HDMI input
        Matcher open = OPEN_APP.matcher(text);
        if (open.matches()) {
            String target = clean(open.group(1));
            String inputId = matchInput(target, context.optJSONArray("inputs"));
            if (inputId != null) {
                return actionResult("Switching input", "input", new Object[]{"input_id", inputId});
            }
            JSONObject app = matchApp(target, context.optJSONArray("apps"));
            if (app != null) {
                return actionResult("Opening " + app.optString("name", "app"),
                        "open", new Object[]{"package", app.optString("package")});
            }
        }

        // 4. Bare app name (e.g. "YouTube", "JioHotstar")
        if (text.split("\\s+").length <= 3) {
            JSONObject app = matchApp(text, context.optJSONArray("apps"));
            if (app != null) {
                return actionResult("Opening " + app.optString("name", "app"),
                        "open", new Object[]{"package", app.optString("package")});
            }
        }

        return null;
    }

    private static VoiceAgent.Result matchSimple(String text, JSONObject context) {
        switch (text) {
            case "home":
            case "go home":
            case "home screen":
                return actionResult("Going Home", "home", null);
            case "settings":
            case "tv settings":
            case "open settings":
                return actionResult("Opening Settings", "settings", new Object[]{"action", "android.settings.SETTINGS"});
            case "wifi":
            case "wifi settings":
            case "network settings":
                return actionResult("Opening network settings", "settings", new Object[]{"action", "android.settings.WIFI_SETTINGS"});
            case "pause":
            case "pause video":
            case "pause music":
            case "stop":
                return actionResult("Paused", "media", new Object[]{"command", "pause"});
            case "resume":
            case "unpause":
            case "continue":
                return actionResult("Playing", "media", new Object[]{"command", "play"});
            case "play":
                return context.has("now_playing") ? actionResult("Playing", "media", new Object[]{"command", "play"}) : null;
            case "next":
            case "skip":
            case "next song":
            case "next video":
                return actionResult("Next", "media", new Object[]{"command", "next"});
            case "previous":
            case "previous song":
                return actionResult("Previous", "media", new Object[]{"command", "previous"});
            case "mute":
            case "mute volume":
            case "mute audio":
                return actionResult("Muted", "volume", new Object[]{"direction", "mute"});
            case "unmute":
            case "unmute volume":
                return actionResult("Unmuted", "volume", new Object[]{"direction", "unmute"});
            case "volume up":
            case "louder":
            case "turn up":
            case "turn volume up":
            case "increase volume":
                return actionResult("Volume up", "volume", new Object[]{"direction", "up", "steps", 2});
            case "volume down":
            case "quieter":
            case "softer":
            case "turn down":
            case "turn volume down":
            case "decrease volume":
                return actionResult("Volume down", "volume", new Object[]{"direction", "down", "steps", 2});
            default:
                return null;
        }
    }

    private static String matchInput(String target, JSONArray inputs) {
        if (inputs == null || target.isEmpty()) return null;
        String normTarget = alnum(target);
        for (int i = 0; i < inputs.length(); i++) {
            JSONObject in = inputs.optJSONObject(i);
            if (in == null) continue;
            String name = alnum(in.optString("name"));
            if (!name.isEmpty() && (name.equals(normTarget) || name.contains(normTarget) || normTarget.contains(name))) {
                return in.optString("input_id", null);
            }
        }
        return null;
    }

    /** Matches an installed app name using exact, alias, and phonetic/edit-distance similarity. */
    static JSONObject matchApp(String target, JSONArray apps) {
        if (apps == null || target.isEmpty()) return null;
        String query = stripAppFiller(target);
        if (query.isEmpty()) return null;
        String qAlnum = alnum(query);
        String qPhon = phonetic(query);

        // Pass 1: exact normalized match or known Indian/TV streaming alias
        for (int i = 0; i < apps.length(); i++) {
            JSONObject app = apps.optJSONObject(i);
            if (app == null) continue;
            String name = app.optString("name", "");
            String pkg = app.optString("package", "");
            for (String candidate : aliases(name, pkg)) {
                if (alnum(candidate).equals(qAlnum)) return app;
            }
        }

        // Pass 2: fuzzy/phonetic match (e.g. STT "giohod show" -> "JioHotstar", "stream io" -> "Stremio")
        JSONObject best = null;
        double bestScore = 0.0;
        for (int i = 0; i < apps.length(); i++) {
            JSONObject app = apps.optJSONObject(i);
            if (app == null) continue;
            String name = app.optString("name", "");
            String pkg = app.optString("package", "");
            for (String candidate : aliases(name, pkg)) {
                String cAlnum = alnum(candidate);
                String cPhon = phonetic(candidate);
                double s = Math.max(similarity(qAlnum, cAlnum), similarity(qPhon, cPhon));
                if (qPhon.length() >= 5 && cPhon.length() > qPhon.length() && cPhon.startsWith(qPhon.substring(0, 2))) {
                    s = Math.max(s, similarity(qPhon, cPhon.substring(0, qPhon.length())) * 0.92);
                }
                if (s > bestScore) {
                    bestScore = s;
                    best = app;
                }
            }
        }
        return bestScore >= 0.62 ? best : null;
    }

    private static List<String> aliases(String name, String pkg) {
        List<String> out = new ArrayList<>();
        out.add(name);
        String low = name.toLowerCase(Locale.ROOT);
        if (low.contains("jiohotstar") || pkg.contains("hotstar")) {
            out.add("hotstar");
            out.add("jio hotstar");
        }
        if (low.equals("z5") || pkg.equals("com.graymatrix.did")) {
            out.add("zee5");
            out.add("zee 5");
            out.add("zee five");
        }
        if (low.contains("prime video")) out.add("amazon prime");
        if (low.contains("youtube") && !low.contains("music")) out.add("you tube");
        if (low.contains("sonyliv")) out.add("sony live");
        if (low.contains("shemaroo")) out.add("shemaroo");
        return out;
    }

    private static String stripAppFiller(String s) {
        return s.replaceAll("\\b(?:the|app|application|channel|show)\\b", " ").replaceAll("\\s+", " ").trim();
    }

    private static String clean(String raw) {
        String s = raw.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        s = s.replaceFirst("^(?:uh|um|erm|ah|oh|please|can you|could you|hey|hi|hello|ok|okay|veronica|tv)\\s+", "");
        s = s.replaceFirst("^(?:veronica|uh|um|please|can you|could you)\\s+", "");
        return s.trim();
    }

    private static String alnum(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** Coarse phonetic normalization so STT slips like "giohod" / "jiohot" or "streamio" / "stremio" align. */
    private static String phonetic(String s) {
        String a = alnum(s);
        a = a.replace("ph", "f").replace("gh", "g").replace("ck", "k")
                .replace("ee", "i").replace("oo", "u").replace("ea", "i")
                .replace('g', 'j').replace('z', 's').replace('c', 'k').replace('q', 'k')
                .replace("x", "ks");
        StringBuilder out = new StringBuilder(a.length());
        char prev = 0;
        for (int i = 0; i < a.length(); i++) {
            char ch = a.charAt(i);
            if (ch != prev) {
                out.append(ch);
                prev = ch;
            }
        }
        return out.toString();
    }

    private static double similarity(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        if (a.equals(b)) return 1.0;
        int max = Math.max(a.length(), b.length());
        return 1.0 - (levenshtein(a, b) / (double) max);
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int[] cur = new int[b.length() + 1];
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            prev = cur;
        }
        return prev[b.length()];
    }

    private static VoiceAgent.Result actionResult(String say, String type, Object[] kvs) {
        try {
            JSONObject action = new JSONObject().put("type", type);
            if (kvs != null) {
                for (int i = 0; i + 1 < kvs.length; i += 2) action.put((String) kvs[i], kvs[i + 1]);
            }
            VoiceAgent.Result r = new VoiceAgent.Result(say, new JSONArray().put(action), null, 0);
            r.interpreter = "fast_path";
            r.modelUsed = "local_fast_path";
            return r;
        } catch (Exception impossible) {
            return null;
        }
    }
}
