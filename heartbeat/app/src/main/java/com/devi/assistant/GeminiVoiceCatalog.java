package com.devi.assistant;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses the Gemini Voices API (GET /v1beta/voices) and keeps the documented
 * prebuilt catalogue as an explicit fallback when the live list is unavailable.
 */
public final class GeminiVoiceCatalog {

    /** Official prebuilt studio voices from the Gemini speech-generation docs. */
    public static final String[] DOCUMENTED_PREBUILT_VOICES = {
        "Zephyr", "Puck", "Charon", "Kore", "Fenrir", "Leda", "Orus", "Aoede",
        "Callirrhoe", "Autonoe", "Enceladus", "Iapetus", "Umbriel", "Algieba",
        "Despina", "Erinome", "Algenib", "Rasalgethi", "Laomedeia", "Achernar",
        "Alnilam", "Schedar", "Gacrux", "Pulcherrima", "Achird",
        "Zubenelgenubi", "Vindemiatrix", "Sadachbia", "Sadaltager", "Sulafat"
    };

    public static final class Voice {
        public final String id;
        public final String displayName;
        public final String languageCode;
        public final String regionCode;
        public final String accent;
        public final String gender;
        public final String pitch;
        public final String persona;
        public final String context;
        public final String description;
        public final String type;
        public final String model;

        public Voice(String id, String displayName, String languageCode,
                     String regionCode, String accent, String gender,
                     String pitch, String persona, String context,
                     String description, String type, String model) {
            this.id = id == null ? "" : id;
            this.displayName = displayName == null ? "" : displayName;
            this.languageCode = languageCode == null ? "" : languageCode;
            this.regionCode = regionCode == null ? "" : regionCode;
            this.accent = accent == null ? "" : accent;
            this.gender = gender == null ? "" : gender;
            this.pitch = pitch == null ? "" : pitch;
            this.persona = persona == null ? "" : persona;
            this.context = context == null ? "" : context;
            this.description = description == null ? "" : description;
            this.type = type == null ? "" : type;
            this.model = model == null ? "" : model;
        }

        public boolean isPrebuilt() {
            return "prebuilt".equalsIgnoreCase(type);
        }

        public boolean isCustom() {
            return id.startsWith("voice_") || id.startsWith("voicekey_");
        }

        public String readableName() {
            String name = displayName.trim();
            if (name.isEmpty()) name = id;
            return name.equals(id) ? id : name + " (" + id + ")";
        }

        public String languageLabel() {
            String base = languageCode.trim();
            if (base.isEmpty()) return "Language: auto / not reported";
            if (!regionCode.trim().isEmpty() && !base.contains("-")) {
                base += "-" + regionCode.trim();
            }
            if (!accent.trim().isEmpty()) base += " · " + accent.trim();
            return base;
        }

        public String detailLabel() {
            StringBuilder out = new StringBuilder(languageLabel());
            if (!gender.trim().isEmpty()) out.append(" · ").append(gender);
            if (!pitch.trim().isEmpty()) out.append(" · pitch ").append(pitch);
            if (!persona.trim().isEmpty()) out.append(" · ").append(persona);
            if (!context.trim().isEmpty()) out.append(" · ").append(context);
            return out.toString();
        }
    }

    private GeminiVoiceCatalog() { }

    public static List<Voice> parse(String responseJson) throws Exception {
        ArrayList<Voice> result = new ArrayList<>();
        JSONObject root = new JSONObject(
            responseJson == null || responseJson.trim().isEmpty()
                ? "{}" : responseJson);
        JSONArray voices = root.optJSONArray("voices");
        if (voices == null) return result;

        for (int i = 0; i < voices.length(); i++) {
            JSONObject item = voices.optJSONObject(i);
            if (item == null) continue;

            String id = item.optString("id", "").trim();
            if (id.isEmpty()) {
                id = item.optString("name", "").trim();
                if (id.startsWith("voices/")) id = id.substring("voices/".length());
            }
            if (id.isEmpty()) continue;

            result.add(new Voice(
                id,
                item.optString("display_name", item.optString("displayName", "")),
                item.optString("language_code", item.optString("languageCode", "")),
                item.optString("region_code", item.optString("regionCode", "")),
                item.optString("accent", ""),
                item.optString("gender", ""),
                item.optString("pitch", ""),
                item.optString("persona", ""),
                item.optString("context", ""),
                item.optString("description", ""),
                item.optString("type", ""),
                item.optString("model", "")
            ));
        }
        return result;
    }

    /** Metadata-based filter. Voices without a reported language stay visible. */
    public static List<Voice> filterByLanguage(List<Voice> voices, String languagePrefix) {
        String prefix = languagePrefix == null
            ? "" : languagePrefix.trim().toLowerCase(Locale.ROOT);
        ArrayList<Voice> result = new ArrayList<>();
        if (voices == null) return result;
        if (prefix.isEmpty()) {
            result.addAll(voices);
            return result;
        }
        for (Voice voice : voices) {
            String language = voice.languageCode.toLowerCase(Locale.ROOT);
            if (language.isEmpty()
                    || language.startsWith(prefix)
                    || language.contains("multi")) {
                result.add(voice);
            }
        }
        return result;
    }

    public static Voice find(List<Voice> voices, String id) {
        if (voices == null || id == null) return null;
        for (Voice voice : voices) {
            if (id.equals(voice.id)) return voice;
        }
        return null;
    }

    public static boolean isDocumentedPrebuilt(String id) {
        if (id == null) return false;
        for (String voice : DOCUMENTED_PREBUILT_VOICES) {
            if (voice.equals(id)) return true;
        }
        return false;
    }

    public static List<String> documentedPrebuiltNames() {
        ArrayList<String> names = new ArrayList<>();
        for (String voice : DOCUMENTED_PREBUILT_VOICES) names.add(voice);
        return names;
    }
}
