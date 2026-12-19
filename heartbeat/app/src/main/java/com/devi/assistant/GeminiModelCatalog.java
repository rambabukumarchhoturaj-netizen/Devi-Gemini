package com.devi.assistant;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Discovers Gemini models from the official models.list response and keeps
 * text chat, audio (TTS), image and embedding capabilities strictly separate.
 *
 * The API does not guarantee that every documented model is available to every
 * key, and an audio-only model must never reach the text chat request layer.
 */
public final class GeminiModelCatalog {

    public enum Task { TEXT_CHAT, TEXT_TO_SPEECH, IMAGE_GENERATION, EMBEDDING }

    public static final class Model {
        public final String id;
        public final String displayName;
        public final List<String> methods;
        public final int inputTokenLimit;
        public final int outputTokenLimit;

        public Model(String id, String displayName, List<String> methods,
                     int inputTokenLimit, int outputTokenLimit) {
            this.id = id == null ? "" : id;
            this.displayName = displayName == null ? "" : displayName;
            this.methods = methods == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(methods));
            this.inputTokenLimit = inputTokenLimit;
            this.outputTokenLimit = outputTokenLimit;
        }

        public boolean supports(String method) {
            return method != null && methods.contains(method);
        }

        public String readableName() {
            String name = displayName.trim();
            return name.isEmpty() ? id : name + " (" + id + ")";
        }

        @Override
        public String toString() {
            return id;
        }
    }

    private GeminiModelCatalog() { }

    /** Parses GET https://generativelanguage.googleapis.com/v1beta/models. */
    public static List<Model> parse(String responseJson) throws Exception {
        ArrayList<Model> result = new ArrayList<>();
        JSONObject root = new JSONObject(
            responseJson == null || responseJson.trim().isEmpty()
                ? "{}" : responseJson);
        JSONArray models = root.optJSONArray("models");
        if (models == null) return result;

        for (int i = 0; i < models.length(); i++) {
            JSONObject item = models.optJSONObject(i);
            if (item == null) continue;

            String id = item.optString("name", "").trim();
            if (id.startsWith("models/")) id = id.substring(7);
            if (id.isEmpty()) continue;

            ArrayList<String> methods = new ArrayList<>();
            JSONArray supported = item.optJSONArray("supportedGenerationMethods");
            if (supported != null) {
                for (int j = 0; j < supported.length(); j++) {
                    String method = supported.optString(j, "").trim();
                    if (!method.isEmpty() && !methods.contains(method)) methods.add(method);
                }
            }

            result.add(new Model(
                id,
                item.optString("displayName", ""),
                methods,
                item.optInt("inputTokenLimit", 0),
                item.optInt("outputTokenLimit", 0)
            ));
        }
        return result;
    }

    public static boolean supportsTask(Model model, Task task) {
        if (model == null || task == null) return false;
        if (task == Task.EMBEDDING) {
            return model.supports("embedContent") || isEmbeddingId(model.id);
        }
        // TTS uses the speech/interactions endpoint; the TTS model family is
        // the authoritative capability signal there.
        if (task == Task.TEXT_TO_SPEECH) {
            return isTtsId(model.id);
        }
        if (!model.supports("generateContent")) return false;

        switch (task) {
            case TEXT_CHAT:
                return isTextChatId(model.id);
            case IMAGE_GENERATION:
                return isImageId(model.id);
            default:
                return false;
        }
    }

    public static List<Model> filter(List<Model> models, Task task) {
        ArrayList<Model> result = new ArrayList<>();
        if (models == null) return result;
        for (Model model : models) {
            if (supportsTask(model, task)) result.add(model);
        }
        return result;
    }

    /**
     * Returns the saved model only when it is still available for the task.
     * Empty means "the saved model is not compatible" and the caller must ask
     * the user to choose. This method never silently substitutes another model.
     */
    public static String resolveSelection(String savedModel, List<Model> compatible) {
        String saved = normalizeId(savedModel);
        if (saved.isEmpty() || compatible == null) return "";
        for (Model model : compatible) {
            if (saved.equals(model.id)) return saved;
        }
        return "";
    }

    /**
     * Picks a fast, stable text model only when the user has never selected a
     * model for this key. A saved-but-unavailable model must not be silently
     * replaced; the caller reports this choice explicitly.
     */
    public static String pickDefaultTextModel(List<Model> compatible) {
        if (compatible == null || compatible.isEmpty()) return "";
        String[] priority = {
            "gemini-2.5-flash-lite", "gemini-2.5-flash",
            "gemini-2.0-flash-lite", "gemini-2.0-flash",
            "gemini-1.5-flash", "gemini-1.5-pro"
        };
        for (String wanted : priority) {
            for (Model model : compatible) {
                if (model != null && wanted.equals(normalizeId(model.id))
                        && isTextChatId(model.id)) {
                    return wanted;
                }
            }
        }
        for (Model model : compatible) {
            String id = model == null ? "" : normalizeId(model.id);
            if (id.isEmpty() || !isTextChatId(id)) continue;
            if (!id.contains("preview") && !id.contains("experimental")) {
                return model.id;
            }
        }
        for (Model model : compatible) {
            if (model != null && isTextChatId(model.id)) return model.id;
        }
        return "";
    }

    /**
     * Conservative ID guard used before every text request. It rejects audio,
     * image, embedding, live and video families even when models.list is stale.
     */
    public static boolean isTextChatId(String modelId) {
        String id = normalizeId(modelId);
        if (id.isEmpty()) return false;
        String[] blocked = {
            "tts", "audio", "speech", "image", "imagen", "embedding", "embed",
            "aqa", "veo", "video", "live", "native-audio", "computer-use"
        };
        for (String marker : blocked) {
            if (id.contains(marker)) return false;
        }
        return id.startsWith("gemini-")
            || id.startsWith("gemma-")
            || id.startsWith("learnlm-");
    }

    public static boolean isTtsId(String modelId) {
        String id = normalizeId(modelId);
        return !id.isEmpty()
            && (id.contains("tts") || id.contains("text-to-speech"));
    }

    public static boolean isImageId(String modelId) {
        String id = normalizeId(modelId);
        return !id.isEmpty()
            && (id.contains("image") || id.contains("imagen"));
    }

    public static boolean isEmbeddingId(String modelId) {
        String id = normalizeId(modelId);
        return !id.isEmpty() && id.contains("embedding");
    }

    public static String normalizeId(String modelId) {
        String id = modelId == null ? "" : modelId.trim().toLowerCase(Locale.ROOT);
        if (id.startsWith("models/")) id = id.substring(7);
        return id;
    }
}
