package com.rampey.materialtv;

import android.content.Context;

import com.rampey.voice.Act;
import com.rampey.voice.Understand;
import com.rampey.voice.Utterance;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.function.Function;

/** The launcher's stages for the voice loop (Hear -> Understand -> Act -> Reply). */
final class VoiceStages {
    private VoiceStages() {
    }

    /** Understand: enrich context with location/weather, check fast-path, else ask Veronica via OpenRouter. */
    static final class Brain implements Understand<JSONObject, VoiceAgent.Result> {
        private final Context app;
        private final VoiceAgent agent;

        Brain(Context context, VoiceAgent agent) {
            this.app = context.getApplicationContext();
            this.agent = agent;
        }

        @Override public VoiceAgent.Result understand(Utterance u, JSONObject context) {
            if (u.text == null) return agent.askAudio(u.audio, context);

            JSONObject enriched = enrichContext(context, u.text);
            VoiceAgent.Result fast = VoiceFastPath.tryMatch(u.text, enriched);
            if (fast != null) {
                return applyLocationActions(fast);
            }
            VoiceAgent.Result result = agent.ask(u.text, enriched);
            return applyLocationActions(result);
        }

        private JSONObject enrichContext(JSONObject context, String text) {
            try {
                JSONObject copy = new JSONObject(context.toString());
                VoiceLocation.Place place = VoiceLocation.resolveCurrent(app);
                if (place != null) copy.put("location", place.label);
                String weather = VoiceWeather.fetchForQuestion(app, text);
                if (weather != null) copy.put("weather", weather);
                return copy;
            } catch (Exception ignored) {
                return context;
            }
        }

        private VoiceAgent.Result applyLocationActions(VoiceAgent.Result result) {
            if (result == null || result.error != null || result.actions == null) return result;
            for (int i = 0; i < result.actions.length(); i++) {
                JSONObject a = result.actions.optJSONObject(i);
                if (a != null && "location".equals(a.optString("type"))) {
                    String city = a.optString("city", "").trim();
                    VoiceLocation.Place saved = city.isEmpty() ? null : VoiceLocation.setHomeCity(app, city);
                    if (saved != null) {
                        if ("fast_path".equals(result.interpreter)) {
                            VoiceAgent.Result updated = new VoiceAgent.Result(
                                    "Got it, I've set our location to " + saved.label + ".",
                                    result.actions, null, result.millis);
                            updated.interpreter = result.interpreter;
                            updated.modelUsed = result.modelUsed;
                            return updated;
                        }
                    } else if ("fast_path".equals(result.interpreter)) {
                        VoiceAgent.Result failed = new VoiceAgent.Result(
                                "I couldn't find that city. Try saying the city name again.",
                                new JSONArray(), null, result.millis);
                        failed.interpreter = result.interpreter;
                        failed.modelUsed = result.modelUsed;
                        return failed;
                    }
                }
            }
            return result;
        }
    }

    /** Act: the plan's actions, run by the launcher (open apps, switch inputs, ...). */
    static final class Actions implements Act<VoiceAgent.Result> {
        private final Function<JSONArray, String> run;

        Actions(Function<JSONArray, String> run) {
            this.run = run;
        }

        @Override public String act(VoiceAgent.Result plan) {
            return run.apply(plan.actions);
        }
    }
}
