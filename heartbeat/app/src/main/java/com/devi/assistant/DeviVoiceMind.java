package com.devi.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.BreakIterator;
import java.util.Locale;

/** Independent speech preparation and voice-context storage. Original answer is never mutated. */
public final class DeviVoiceMind {
    private final SharedPreferences memory;
    private final String masterPrompt;

    public DeviVoiceMind(Context context) {
        memory = context.getApplicationContext().getSharedPreferences("devi_voice_mind_memory", Context.MODE_PRIVATE);
        String p;
        try {
            java.io.InputStream in = context.getAssets().open("devi_voice_mind_master_prompt.txt");
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[2048]; int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            in.close(); p = out.toString("UTF-8");
        } catch (Exception e) { p = "Speak clearly, naturally and faithfully. Never add facts."; }
        masterPrompt = p;
    }

    public String getMasterPrompt() { return masterPrompt; }

    public void saveVoiceContext(String key, String value) {
        if (key == null || value == null || key.trim().isEmpty()) return;
        memory.edit().putString(key, value).apply();
    }

    public String getVoiceContext(String key) { return memory.getString(key, ""); }

    /** Uses the local Gemma/Qwen-compatible endpoint for voice phrasing; falls back safely to deterministic cleanup. */
    public String prepareForSpeechWithLocalModel(DeviLocalModelClient client, String originalAnswer) {
        String fallback = prepareForSpeech(originalAnswer);
        if (client == null || !client.isEnabled() || originalAnswer == null || originalAnswer.trim().isEmpty()) return fallback;
        try {
            String prompt = masterPrompt + "\n\nVOICE MEMORY (private local context): "
                    + getVoiceContext("voice_preferences") + "\n\n"
                    + "Convert the following assistant answer into natural spoken Hindi/English. Preserve every factual claim, number, warning, condition and instruction. Do not add facts, remove important details, summarize, or change intent. Output only speech text.\n\nANSWER:\n" + originalAnswer;
            String generated = client.generate("You are Devi Voice Mind. Follow the supplied voice rules exactly; preserve source meaning and facts.", prompt, 1536, 0.25f);
            return generated == null || generated.trim().isEmpty() ? fallback : generated.trim();
        } catch (Exception unavailable) { return fallback; }
    }

    /** Deterministic TTS cleanup; keeps all factual words and does not summarize or invent. */
    public String prepareForSpeech(String answer) {
        if (answer == null) return "";
        String s = answer.replaceAll("```[\\s\\S]*?```", " कोड ब्लॉक ")
                .replaceAll("(?m)^\\s{0,3}#{1,6}\\s*", "")
                .replaceAll("(?m)^\\s*[-*]\\s+", "")
                .replace("**", "").replace("__", "").replace("`", "")
                .replaceAll("https?://\\S+", " लिंक ")
                .replaceAll("[\\t ]+", " ").trim();
        return s;
    }
}
