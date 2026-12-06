package com.rampey.materialtv;

import android.content.Context;
import com.rampey.voice.Hear;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Supplies the speech detector and offline Parakeet 110M speech-to-text assets without blocking the UI thread. */
final class VoiceAssets {
    private static final String MODEL_TAG = "parakeet-110m-v1";
    private static final String[] ASSETS = {
        "silero_vad.onnx",
        "parakeet.onnx",
        "tokens.txt"
    };
    private static final String[] OBSOLETE = {
        "encoder_model.ort",
        "decoder_model_merged.ort"
    };

    private VoiceAssets() { }

    static File directory(Context context) {
        return new File(context.getFilesDir(), "voice-capture");
    }

    /** Returns immediately for Voice.Builder; call {@link #prepareAsync} to extract bundled assets off the UI thread. */
    static Hear capture(Context context) {
        return Hear.auto(directory(context));
    }

    static void prepareAsync(Context context, Runnable onReady) {
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            File dir = directory(app);
            File marker = new File(dir, ".model_tag");
            boolean refresh = !MODEL_TAG.equals(readTag(marker));
            if (refresh) {
                for (String old : OBSOLETE) {
                    new File(dir, old).delete();
                }
            }
            boolean allOk = true;
            for (String name : ASSETS) {
                File target = new File(dir, name);
                if (refresh || !target.isFile()) {
                    File temporary = new File(dir, name + ".tmp");
                    try {
                        Files.createDirectories(dir.toPath());
                        try (InputStream input = app.getAssets().open("voice/" + name)) {
                            Files.copy(input, temporary.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        }
                        Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    } catch (Exception failure) {
                        allOk = false;
                        temporary.delete();
                        android.util.Log.w("MaterialTvVoice", "Voice asset unavailable: " + name);
                    }
                }
            }
            if (allOk && refresh) {
                try {
                    Files.write(marker.toPath(), MODEL_TAG.getBytes(StandardCharsets.UTF_8));
                } catch (Exception ignored) { }
            }
            if (onReady != null) onReady.run();
        }, "voice-assets").start();
    }

    private static String readTag(File marker) {
        if (!marker.isFile()) return "";
        try {
            return new String(Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8).trim();
        } catch (Exception ignored) {
            return "";
        }
    }
}
