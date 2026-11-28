package com.rampey.materialtv;

import android.content.Context;
import com.rampey.voice.Hear;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Supplies the speech detector and offline Moonshine Tiny speech-to-text assets. */
final class VoiceAssets {
    private static final String[] ASSETS = {
        "silero_vad.onnx",
        "encoder_model.ort",
        "decoder_model_merged.ort",
        "tokens.txt"
    };

    private VoiceAssets() { }

    static Hear capture(Context context) {
        File dir = new File(context.getFilesDir(), "voice-capture");
        for (String name : ASSETS) {
            File target = new File(dir, name);
            if (!target.isFile()) {
                File temporary = new File(dir, name + ".tmp");
                try {
                    Files.createDirectories(dir.toPath());
                    try (InputStream input = context.getAssets().open("voice/" + name)) {
                        Files.copy(input, temporary.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }
                    Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception failure) {
                    temporary.delete();
                    android.util.Log.w("MaterialTvVoice", "Voice asset unavailable: " + name);
                }
            }
        }
        return Hear.auto(dir);
    }
}
