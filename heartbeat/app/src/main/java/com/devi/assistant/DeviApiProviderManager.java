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
        if (model != null && !model.trim().isEmpty() && !contains(models, selected)) {
            // कस्टम/नया model ID भी आज़माएँ; 404 आने पर generate सूची से काम करने वाला
            // model अपने आप चुन लेगा, इसलिए test सिर्फ list की वजह से fail नहीं होता।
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

    /** Sirf API key se mili hui generateContent models. */
    private String[] liveGeminiModels(String key) throws Exception {
        ArrayList<String> dynamic = new ArrayList<>();
        HttpURLConnection c = open("https://generativelanguage.googleapis.com/v1beta/models", "GET", key);
        try {
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key);
            JSONArray models = new JSONObject(response).optJSONArray("models");
            if (models != null) for (int i = 0; i < models.length(); i++) {
                JSONObject item = models.optJSONObject(i);
                JSONArray methods = item == null ? null : item.optJSONArray("supportedGenerationMethods");
                if (methods == null || !contains(methods, "generateContent")) continue;
                String id = item.optString("name", "");
                if (id.startsWith("models/")) id = id.substring(7);
                if (!id.isEmpty() && !dynamic.contains(id)) dynamic.add(id);
            }
        } finally { c.disconnect(); }
        return dynamic.toArray(new String[0]);
    }

    private String[] geminiModels(String key) throws Exception {
        String[] dynamic;
        try {
            dynamic = liveGeminiModels(key);
        } catch (ApiException e) {
            // key से model list न मिले तो भी built-in catalogue दिखाएँ; 401/403 जैसी
            // authentication गलती को ज़रूर रिपोर्ट करें।
            if (e.code != 404) throw e;
            dynamic = new String[0];
        }
        ArrayList<String> ids = new ArrayList<>();
        for (String builtIn : GEMINI_MODELS) ids.add(builtIn);
        for (String id : dynamic) if (!ids.contains(id)) ids.add(id);
        if (ids.isEmpty()) throw new Exception("इस API key पर generateContent model उपलब्ध नहीं है।");
        return ids.toArray(new String[0]);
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

        try {
            return generateGeminiOnce(key, clean, system, prompt, image);
        } catch (ApiException first) {
            if (first.code != 404) throw first;
            // चुना हुआ model इस key पर उपलब्ध नहीं है (404)। key की असली सूची से
            // काम करने वाला model ढूँढ़कर उसी के साथ जवाब दो, ताकि बार-बार 404 न आए।
            ArrayList<String> ordered = new ArrayList<>();
            ordered.add(GEMINI_DEFAULT_MODEL);
            ordered.add(GEMINI_FALLBACK_MODEL);
            try {
                for (String live : liveGeminiModels(key)) if (!ordered.contains(live)) ordered.add(live);
            } catch (Exception ignored) { }
            String[] candidates = ordered.toArray(new String[0]);
            for (String candidate : candidates) {
                if (candidate.equals(clean)) continue;
                try {
                    return generateGeminiOnce(key, candidate, system, prompt, image);
                } catch (ApiException retry) {
                    if (retry.code != 404) throw retry;
                }
            }
            throw new Exception("Gemini model '" + clean + "' इस API key पर उपलब्ध नहीं है (HTTP 404)। "
                + "Model Selection में दूसरा model चुनें या Refresh करें।");
        }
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

        // 3.8 पहले, फिर पुराने TTS model — जिस key पर 3.8 नहीं है उसे 404 नहीं दें।
        String[] ttsModels = {
            "gemini-3.8-flash-tts",
            "gemini-2.5-flash-preview-tts",
            "gemini-2.5-pro-preview-tts"
        };
        Exception last = null;
        for (String model : ttsModels) {
            try {
                return generateGeminiTtsOnce(key.trim(), text.trim(), voiceName, model);
            } catch (ApiException e) {
                if (e.code != 404) throw e;
                last = e;
            }
        }
        throw new Exception("इस API key पर कोई Gemini TTS model उपलब्ध नहीं है (HTTP 404)।"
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
        String reason = code == 404 ? "Model या endpoint उपलब्ध नहीं है (गलत/पुराना model ID)" :
            code == 401 || code == 403 ? "Authentication असफल" :
            code == 429 ? "Rate limit/quota पूरी हुई" : "Provider request असफल";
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
