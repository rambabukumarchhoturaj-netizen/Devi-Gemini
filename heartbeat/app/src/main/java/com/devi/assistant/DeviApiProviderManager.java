package com.devi.assistant;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Shared model discovery, connectivity checks and chat requests for cloud providers. */
public final class DeviApiProviderManager {
    public static final int OPENROUTER = 0;
    public static final int GEMINI = 1;
    public static final int GROQ = 2;

    /** Built-in Gemini catalogue (1.5 → 3.8). Shown even when the key cannot
     *  reach models.list, so a model can always be chosen and a stale model
     *  never causes a silent HTTP 404. Availability still depends on the key. */
    public static final String[] GEMINI_MODELS = {
        "gemini-3.8-pro",
        "gemini-3.8-flash",
        "gemini-3.8-flash-lite",
        "gemini-3.8-flash-tts",
        "gemini-3-pro-preview",
        "gemini-3-flash-preview",
        "gemini-2.5-pro",
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash",
        "gemini-2.0-flash-lite",
        "gemini-1.5-pro",
        "gemini-1.5-flash",
        "gemini-1.5-flash-8b"
    };
    public static final String GEMINI_DEFAULT_MODEL = "gemini-2.5-flash";
    public static final String GEMINI_FALLBACK_MODEL = "gemini-1.5-flash";
    public static final String OPENROUTER_DEFAULT_MODEL = "openai/gpt-oss-20b";
    public static final String GROQ_DEFAULT_MODEL = "llama-3.3-70b-versatile";

    /** HTTP status is kept so callers can react to 404 (unknown model) only. */
    public static final class ApiException extends Exception {
        public final int code;

        ApiException(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    public String[] fetchModels(int provider, String key) throws Exception {
        if (provider == GEMINI) return geminiModels(key);
        String endpoint = provider == GROQ
            ? "https://api.groq.com/openai/v1/models"
            : "https://openrouter.ai/api/v1/models?output_modalities=text";
        HttpURLConnection c = open(endpoint, "GET", key);
        try {
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key);
            JSONArray data = new JSONObject(response).optJSONArray("data");
            if (data == null) throw new Exception("Provider ने model list नहीं दी।");
            ArrayList<String> ids = new ArrayList<>();
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) continue;
                if (provider == GROQ && item.has("active") && !item.optBoolean("active")) continue;
                String id = item.optString("id", "").trim();
                if (id.isEmpty()) continue;
                if (provider == OPENROUTER) {
                    JSONObject architecture = item.optJSONObject("architecture");
                    JSONArray modalities = architecture == null ? null
                        : architecture.optJSONArray("input_modalities");
                    if (modalities != null && !contains(modalities, "text")) continue;
                }
                ids.add(id);
            }
            Collections.sort(ids, (a, b) -> {
                boolean af = a.endsWith(":free") || a.equals("openrouter/free");
                boolean bf = b.endsWith(":free") || b.equals("openrouter/free");
                if (af != bf) return af ? -1 : 1;
                return a.compareToIgnoreCase(b);
            });
            if (provider == OPENROUTER && !ids.contains("openrouter/free")) ids.add(0, "openrouter/free");
            if (ids.isEmpty()) throw new Exception("इस API key पर कोई usable text model नहीं मिला।");
            return ids.toArray(new String[0]);
        } finally { c.disconnect(); }
    }

    public void testConnection(int provider, String key, String model) throws Exception {
        if (key == null || key.trim().isEmpty()) throw new Exception("API key दर्ज करें।");
        String[] models = fetchModels(provider, key.trim());
        String selected = normalizeModel(model, provider);
        if (provider == GEMINI) {
            if (!GeminiModelCatalog.isTextChatId(selected)
                    || !contains(models, selected)) {
                throw new Exception("चुना हुआ Gemini model '" + selected
                    + "' इस API key पर text chat के लिए उपलब्ध नहीं है। "
                    + "Models refresh करके दूसरा model चुनें।");
            }
        } else if (model != null && !model.trim().isEmpty()
                && !contains(models, selected)) {
            selected = model.trim();
        }
        String answer = generate(provider, key.trim(), selected,
            "Reply with OK only.", "Connection test", null);
        if (answer.trim().isEmpty()) throw new Exception("कनेक्शन मिला, लेकिन model ने जवाब नहीं दिया।");
    }

    public String generate(int provider, String key, String model,
                           String system, String prompt, String imageBase64) throws Exception {
        if (provider == GEMINI) return generateGemini(key, model, system, prompt, imageBase64);
        return generateCompatible(provider, key, model, system, prompt, imageBase64);
    }

    /** Official models.list metadata, unfiltered. */
    public List<GeminiModelCatalog.Model> discoverModels(String key) throws Exception {
        if (key == null || key.trim().isEmpty()) {
            throw new Exception("API key दर्ज करें।");
        }
        HttpURLConnection c = open(
            "https://generativelanguage.googleapis.com/v1beta/models",
            "GET", key.trim());
        try {
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key.trim());
            return GeminiModelCatalog.parse(response);
        } finally {
            c.disconnect();
        }
    }

    public List<GeminiModelCatalog.Model> discoverTextChatModels(String key)
            throws Exception {
        return GeminiModelCatalog.filter(
            discoverModels(key), GeminiModelCatalog.Task.TEXT_CHAT);
    }

    public List<GeminiModelCatalog.Model> discoverTtsModels(String key)
            throws Exception {
        return GeminiModelCatalog.filter(
            discoverModels(key), GeminiModelCatalog.Task.TEXT_TO_SPEECH);
    }

    /** Sirf API key se mili hui compatible text chat models. */
    private String[] liveGeminiModels(String key) throws Exception {
        ArrayList<String> dynamic = new ArrayList<>();
        for (GeminiModelCatalog.Model model : discoverTextChatModels(key)) {
            if (!dynamic.contains(model.id)) dynamic.add(model.id);
        }
        return dynamic.toArray(new String[0]);
    }

    private String[] geminiModels(String key) throws Exception {
        String[] dynamic = liveGeminiModels(key);
        if (dynamic.length == 0) {
            throw new Exception(
                "इस API key पर कोई compatible text chat model नहीं मिला।");
        }
        return dynamic;
    }

    /** एक model ID को safe बनाएँ: खाली हो या 'models/' prefix हो तो साफ़ करें। */
    public static String normalizeModel(String providerModel, int provider) {
        String clean = providerModel == null ? "" : providerModel.trim();
        if (clean.startsWith("models/")) clean = clean.substring(7);
        if (clean.isEmpty()) {
            if (provider == GEMINI) return GEMINI_DEFAULT_MODEL;
            if (provider == GROQ) return GROQ_DEFAULT_MODEL;
            return OPENROUTER_DEFAULT_MODEL;
        }
        return clean;
    }

    private String generateCompatible(int provider, String key, String model,
                                      String system, String prompt, String image) throws Exception {
        String base = provider == GROQ ? "https://api.groq.com/openai/v1" : "https://openrouter.ai/api/v1";
        HttpURLConnection c = open(base + "/chat/completions", "POST", key);
        try {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            JSONObject body = new JSONObject().put("model", model)
                .put("max_tokens", 700).put("messages", compatibleMessages(system, prompt, image));
            write(c, body.toString());
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key);
            JSONArray choices = new JSONObject(response).optJSONArray("choices");
            if (choices == null || choices.length() == 0) throw new Exception("Provider ने कोई जवाब नहीं दिया।");
            JSONObject message = choices.getJSONObject(0).optJSONObject("message");
            String answer = message == null ? "" : message.optString("content", "").trim();
            if (answer.isEmpty()) throw new Exception("Provider का जवाब खाली है।");
            return answer;
        } finally { c.disconnect(); }
    }

    private JSONArray compatibleMessages(String system, String prompt, String image) throws Exception {
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", system == null ? "" : system));
        JSONObject user = new JSONObject().put("role", "user");
        if (image == null) user.put("content", prompt);
        else {
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("type", "text").put("text", prompt));
            parts.put(new JSONObject().put("type", "image_url")
                .put("image_url", new JSONObject().put("url", "data:image/jpeg;base64," + image)));
            user.put("content", parts);
        }
        messages.put(user);
        return messages;
    }

    private String generateGemini(String key, String model, String system,
                                  String prompt, String image) throws Exception {
        String clean = normalizeModel(model, GEMINI);
        if (!GeminiModelCatalog.isTextChatId(clean)) {
            throw new Exception("चुना हुआ model '" + clean
                + "' text chat के लिए compatible नहीं है (audio/image model)। "
                + "Settings में text chat model चुनें।");
        }

        // One retry only for transient failures (429, 5xx, network/IO).
        Exception last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return generateGeminiOnce(key, clean, system, prompt, image);
            } catch (ApiException e) {
                last = e;
                if (attempt == 1 || (e.code != 429 && e.code < 500)) throw e;
            } catch (java.io.IOException e) {
                last = e;
                if (attempt == 1) throw e;
            }
            try {
                Thread.sleep(1200);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw last == null ? interrupted : last;
            }
        }
        throw last == null ? new Exception("Gemini request असफल") : last;
    }

    private String generateGeminiOnce(String key, String clean, String system,
                                      String prompt, String image) throws Exception {
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/"
            + Uri.encode(clean) + ":generateContent";
        HttpURLConnection c = open(endpoint, "POST", key);
        try {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
            if (image != null) parts.put(new JSONObject().put("inline_data",
                new JSONObject().put("mime_type", "image/jpeg").put("data", image)));
            JSONObject body = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put("text", system == null ? "" : system))))
                .put("contents", new JSONArray().put(new JSONObject()
                    .put("parts", parts)));
            write(c, body.toString());
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key);
            JSONArray candidates = new JSONObject(response).optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) throw new Exception("Gemini ने कोई जवाब नहीं दिया।");
            JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
            JSONArray answerParts = content == null ? null : content.optJSONArray("parts");
            String answer = answerParts == null || answerParts.length() == 0 ? ""
                : answerParts.getJSONObject(0).optString("text", "").trim();
            if (answer.isEmpty()) throw new Exception("Gemini का जवाब खाली है।");
            return answer;
        } finally { c.disconnect(); }
    }


    /** Generates one complete Gemini TTS audio response. Does not play audio. */
    public JSONObject generateGeminiTts(String key, String text, String voiceName)
            throws Exception {
        if (key == null || key.trim().isEmpty())
            throw new Exception("Gemini API Key उपलब्ध नहीं है।");
        if (text == null || text.trim().isEmpty())
            throw new Exception("आवाज़ बनाने के लिए text खाली है।");

        String[] supportedVoices = {
            "Kore", "Aoede", "Leda", "Achernar", "Sulafat", "Laomedeia"
        };
        boolean validVoice = false;
        for (String voice : supportedVoices) {
            if (voice.equals(voiceName)) {
                validVoice = true;
                break;
            }
        }
        if (!validVoice)
            throw new Exception("चुनी हुई Gemini voice सूची में उपलब्ध नहीं है।");

        // Only models the key actually exposes for speech are tried.
        java.util.List<GeminiModelCatalog.Model> ttsModels =
            discoverTtsModels(key.trim());
        if (ttsModels.isEmpty()) {
            throw new Exception("इस API key पर कोई Gemini TTS model उपलब्ध नहीं है। Models refresh करके देखें।");
        }
        Exception last = null;
        for (GeminiModelCatalog.Model model : ttsModels) {
            try {
                return generateGeminiTtsOnce(
                    key.trim(), text.trim(), voiceName, model.id);
            } catch (ApiException e) {
                if (e.code != 404) throw e;
                last = e;
            }
        }
        throw new Exception("कोई Gemini TTS model काम नहीं कर पाया।"
            + (last == null ? "" : " " + last.getMessage()));
    }

    private JSONObject generateGeminiTtsOnce(String key, String text, String voiceName,
                                             String model) throws Exception {
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/"
            + Uri.encode(model) + ":generateContent";

        HttpURLConnection c = open(endpoint, "POST", key);
        try {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");

            JSONObject voiceConfig = new JSONObject()
                .put("prebuiltVoiceConfig",
                    new JSONObject().put("voiceName", voiceName));

            JSONObject generationConfig = new JSONObject()
                .put("responseModalities", new JSONArray().put("AUDIO"))
                .put("speechConfig",
                    new JSONObject().put("voiceConfig", voiceConfig));

            JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(
                    new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", text)))))
                .put("generationConfig", generationConfig);

            write(c, body.toString());

            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key);

            JSONArray candidates = new JSONObject(response).optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0)
                throw new Exception("Gemini TTS ने कोई candidate नहीं लौटाया।");

            for (int i = 0; i < candidates.length(); i++) {
                JSONObject candidate = candidates.optJSONObject(i);
                JSONObject content = candidate == null ? null
                    : candidate.optJSONObject("content");
                JSONArray parts = content == null ? null : content.optJSONArray("parts");
                if (parts == null) continue;

                for (int j = 0; j < parts.length(); j++) {
                    JSONObject part = parts.optJSONObject(j);
                    JSONObject audio = part == null ? null
                        : part.optJSONObject("inlineData");
                    if (audio == null) continue;

                    String data = audio.optString("data", "");
                    String mimeType = audio.optString("mimeType", "");
                    if (!data.isEmpty() && !mimeType.isEmpty()) {
                        return new JSONObject()
                            .put("data", data)
                            .put("mimeType", mimeType);
                    }
                }
            }

            throw new Exception("Gemini ने audio data नहीं लौटाया।");
        } finally {
            c.disconnect();
        }
    }

    private HttpURLConnection open(String address, String method, String key) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000);
        c.setReadTimeout(90000);
        if (key != null && !key.isEmpty()
                && !address.startsWith("https://generativelanguage.googleapis.com/")) {
            c.setRequestProperty("Authorization", "Bearer " + key);
        }
        if (address.startsWith("https://generativelanguage.googleapis.com/")) {
            c.setRequestProperty("x-goog-api-key", key == null ? "" : key);
        }
        if (address.startsWith("https://openrouter.ai/")) {
            c.setRequestProperty("HTTP-Referer", "https://devi.ai");
            c.setRequestProperty("X-Title", "Devi AI");
        }
        return c;
    }

    private String readBody(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        if (stream == null) return "";
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line);
        }
        return out.toString();
    }

    private void write(HttpURLConnection c, String body) throws Exception {
        try (OutputStream out = c.getOutputStream()) {
            out.write(body.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void requireSuccess(int code, String response, String key) throws ApiException {
        if (code >= 200 && code < 300) return;
        String safe = response == null ? "" : response;
        if (key != null && !key.isEmpty()) safe = safe.replace(key, "[redacted]");
        if (safe.length() > 240) safe = safe.substring(0, 240);
        String reason = code == 400
            ? "Request अस्वीकार हुई (model capability या request body जाँचें)"
            : code == 404 ? "Model या endpoint उपलब्ध नहीं है (गलत/पुराना model ID)"
            : code == 401 || code == 403 ? "Authentication असफल"
            : code == 429 ? "Rate limit/quota पूरी हुई" : "Provider request असफल";
        throw new ApiException(code,
            reason + " (HTTP " + code + ")" + (safe.isEmpty() ? "" : ": " + safe));
    }

    private boolean contains(JSONArray array, String value) {
        for (int i = 0; i < array.length(); i++) if (value.equals(array.optString(i))) return true;
        return false;
    }
    private boolean contains(String[] array, String value) {
        for (String entry : array) if (value.equals(entry)) return true;
        return false;
    }
}
