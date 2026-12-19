package com.devi.assistant;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Gemini-only model discovery, connection test, text generation and TTS. */
public final class DeviGeminiClient {
    private static final String BASE_URL =
        "https://generativelanguage.googleapis.com/v1beta";
    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 90000;
    // Connection test must finish quickly even on a poor mobile network.
    private static final int TEST_CONNECT_TIMEOUT_MS = 5000;
    private static final int TEST_READ_TIMEOUT_MS = 12000;
    /** Last TTS model that actually returned audio; avoids per-chunk /models calls. */
    private static volatile String cachedTtsModel = "";

    public static final class ApiException extends Exception {
        public final int code;

        ApiException(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    public List<GeminiModelCatalog.Model> discoverModels(String key)
            throws Exception {
        return discoverModelsWithTimeout(
            requireKey(key), CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
    }

    /**
     * Fast one-page model list used by the connection test only when no
     * model is saved yet or a saved model returns HTTP 404.
     */
    public List<GeminiModelCatalog.Model> discoverTextChatModelsFast(String key)
            throws Exception {
        String cleanKey = requireKey(key);
        try {
            return GeminiModelCatalog.filter(
                discoverModelsWithTimeout(cleanKey,
                    TEST_CONNECT_TIMEOUT_MS, TEST_READ_TIMEOUT_MS),
                GeminiModelCatalog.Task.TEXT_CHAT);
        } catch (SocketTimeoutException timeout) {
            throw new Exception("Models load timeout (network धीमा है)। दोबारा Test करें।");
        } catch (UnknownHostException host) {
            throw new Exception("Internet/network उपलब्ध नहीं है (DNS fail)। Connection जाँचें।");
        } catch (ConnectException connect) {
            throw new Exception("Gemini server से connection नहीं बना; internet जाँचें।");
        }
    }

    private List<GeminiModelCatalog.Model> discoverModelsWithTimeout(
            String cleanKey, int connectTimeoutMs, int readTimeoutMs)
            throws Exception {
        HttpURLConnection c = open(BASE_URL + "/models?pageSize=1000",
            "GET", cleanKey, connectTimeoutMs, readTimeoutMs);
        try {
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, cleanKey);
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

    /** Official Voices API (GET /v1beta/voices), paginated. */
    public List<GeminiVoiceCatalog.Voice> discoverVoices(String key)
            throws Exception {
        String cleanKey = requireKey(key);
        java.util.ArrayList<GeminiVoiceCatalog.Voice> all =
            new java.util.ArrayList<>();
        String pageToken = "";

        for (int page = 0; page < 10; page++) {
            String address = BASE_URL + "/voices?page_size=1000";
            if (!pageToken.isEmpty()) {
                address += "&page_token=" + Uri.encode(pageToken);
            }
            HttpURLConnection c = open(address, "GET", cleanKey);
            try {
                int code = c.getResponseCode();
                String response = readBody(c);
                requireSuccess(code, response, cleanKey);
                all.addAll(GeminiVoiceCatalog.parse(response));
                pageToken = new JSONObject(response)
                    .optString("next_page_token", "");
                if (pageToken.isEmpty()) break;
            } finally {
                c.disconnect();
            }
        }
        return all;
    }

    /**
     * Fast real connection test: sends one tiny generateContent request to the
     * selected text model with short timeouts and no retry/list download.
     * Success is still only reported on a real 2xx Gemini response.
     */
    public void testConnection(String key, String model) throws Exception {
        String cleanKey = requireKey(key);
        String selected = requireTextModel(model);
        try {
            String answer = generateTestOnce(cleanKey, selected);
            if (answer == null || answer.trim().isEmpty()) {
                throw new Exception("कनेक्शन मिला, लेकिन model ने जवाब नहीं दिया।");
            }
        } catch (ApiException error) {
            if (error.code == 404) {
                throw new ApiException(404, "चुना हुआ Gemini model '" + selected
                    + "' उपलब्ध नहीं है (HTTP 404)। Models refresh करके नया model चुनें।");
            }
            throw error;
        }
    }

    private String generateTestOnce(String key, String model) throws Exception {
        String endpoint = BASE_URL + "/models/" + Uri.encode(model)
            + ":generateContent";
        HttpURLConnection c = open(endpoint, "POST", key,
            TEST_CONNECT_TIMEOUT_MS, TEST_READ_TIMEOUT_MS);
        try {
            c.setDoOutput(true);
            c.setRequestProperty(
                "Content-Type", "application/json; charset=utf-8");
            write(c, buildFastTestRequest().toString());
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key);
            return extractTestAnswer(response);
        } catch (SocketTimeoutException timeout) {
            throw new Exception("Gemini test timeout (network धीमा है)। दोबारा Test करें।");
        } catch (UnknownHostException host) {
            throw new Exception("Internet/network उपलब्ध नहीं है (DNS fail)। Connection जाँचें।");
        } catch (ConnectException connect) {
            throw new Exception("Gemini server से connection नहीं बना; internet जाँचें और दोबारा Test करें।");
        } finally {
            c.disconnect();
        }
    }

    /** Minimal probe payload so a thinking model answers quickly. */
    static JSONObject buildFastTestRequest() throws Exception {
        return new JSONObject()
            .put("contents", new JSONArray().put(new JSONObject()
                .put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject()
                    .put("text", "Reply with OK only.")))))
            .put("generationConfig", new JSONObject()
                .put("maxOutputTokens", 64)
                .put("temperature", 0)
                .put("candidateCount", 1));
    }

    /**
     * Accepts visible text, or a 2xx candidate with STOP/MAX_TOKENS finish
     * reason (some thinking models spend the tiny probe budget on thoughts).
     * Safety blocks and empty candidate lists still fail.
     */
    static String extractTestAnswer(String response) throws Exception {
        JSONObject root = new JSONObject(response == null ? "{}" : response);
        JSONArray candidates = root.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            JSONObject feedback = root.optJSONObject("promptFeedback");
            String block = feedback == null ? ""
                : feedback.optString("blockReason", "");
            throw new Exception(block.isEmpty()
                ? "Gemini ने कोई जवाब नहीं दिया।"
                : "Gemini ने request रोक दी: " + block);
        }
        JSONObject candidate = candidates.optJSONObject(0);
        if (candidate == null) {
            throw new Exception("Gemini ने खाली candidate लौटाया।");
        }
        JSONObject content = candidate.optJSONObject("content");
        JSONArray parts = content == null ? null : content.optJSONArray("parts");
        StringBuilder text = new StringBuilder();
        if (parts != null) {
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part == null || part.optBoolean("thought", false)) continue;
                String chunk = part.optString("text", "");
                if (chunk.isEmpty()) continue;
                if (text.length() > 0) text.append('\n');
                text.append(chunk);
            }
        }
        String answer = text.toString().trim();
        if (!answer.isEmpty()) return answer;
        String finish = candidate.optString("finishReason", "");
        if ("STOP".equals(finish) || "MAX_TOKENS".equals(finish)) return "OK";
        throw new Exception(finish.isEmpty()
            ? "Gemini का जवाब खाली है।"
            : "Gemini का जवाब नहीं मिला (" + finish + ")।");
    }

    public String generate(String key, String model, String system,
                           String prompt, String imageBase64) throws Exception {
        String cleanKey = requireKey(key);
        String clean = normalizeModel(model);
        if (clean.isEmpty()) {
            throw new Exception("Gemini model चुना नहीं गया। Settings → Models से text model चुनें।");
        }
        if (!GeminiModelCatalog.isTextChatId(clean)) {
            throw new Exception("चुना हुआ model '" + clean
                + "' text chat के लिए compatible नहीं है (audio/image model)। "
                + "Settings में text chat model चुनें।");
        }

        // One retry only for transient failures (429, 5xx, network/IO).
        Exception last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return generateOnce(cleanKey, clean, system, prompt, imageBase64);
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

    /**
     * Multi-turn generation: sends the full Gemini `contents` conversation
     * (user/model turns including tool results) and returns the final text.
     * The single-turn {@link #generate} method above stays unchanged.
     */
    public String generateConversation(String key, String model, String system,
                                       JSONArray contents) throws Exception {
        String cleanKey = requireKey(key);
        String clean = requireTextModel(model);
        if (contents == null || contents.length() == 0) {
            throw new Exception("बातचीत खाली है।");
        }

        Exception last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return generateConversationOnce(cleanKey, clean, system, contents);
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

    private String generateConversationOnce(String key, String model,
                                            String system, JSONArray contents)
            throws Exception {
        String endpoint = BASE_URL + "/models/" + Uri.encode(model)
            + ":generateContent";
        HttpURLConnection c = open(endpoint, "POST", key);
        try {
            c.setDoOutput(true);
            c.setRequestProperty(
                "Content-Type", "application/json; charset=utf-8");
            JSONObject body = buildConversationRequest(system, contents);
            write(c, body.toString());
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key);
            return extractConversationAnswer(response);
        } finally {
            c.disconnect();
        }
    }

    /** Pure request builder so multi-turn payloads are unit-testable. */
    static JSONObject buildConversationRequest(String system, JSONArray contents)
            throws Exception {
        return new JSONObject()
            .put("systemInstruction", new JSONObject().put("parts",
                new JSONArray().put(new JSONObject().put(
                    "text", system == null ? "" : system))))
            .put("contents", contents == null ? new JSONArray() : contents);
    }

    /** Pure response parser: joins text parts and reports blocked/empty replies. */
    static String extractConversationAnswer(String response) throws Exception {
        JSONObject root = new JSONObject(response == null ? "{}" : response);
        JSONArray candidates = root.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            JSONObject feedback = root.optJSONObject("promptFeedback");
            String block = feedback == null ? ""
                : feedback.optString("blockReason", "");
            throw new Exception(block.isEmpty()
                ? "Gemini ने कोई जवाब नहीं दिया।"
                : "Gemini ने request रोक दी: " + block);
        }
        JSONObject candidate = candidates.optJSONObject(0);
        JSONObject content = candidate == null
            ? null : candidate.optJSONObject("content");
        JSONArray parts = content == null ? null : content.optJSONArray("parts");
        StringBuilder text = new StringBuilder();
        if (parts != null) {
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part == null) continue;
                String chunk = part.optString("text", "");
                if (chunk.isEmpty()) continue;
                if (text.length() > 0) text.append('\n');
                text.append(chunk);
            }
        }
        String answer = text.toString().trim();
        if (answer.isEmpty()) {
            String finish = candidate == null ? ""
                : candidate.optString("finishReason", "");
            throw new Exception(finish.isEmpty()
                ? "Gemini का जवाब खाली है।"
                : "Gemini का जवाब खाली है (" + finish + ")।");
        }
        return answer;
    }

    private String requireTextModel(String model) throws Exception {
        String clean = normalizeModel(model);
        if (clean.isEmpty()) {
            throw new Exception("Gemini model चुना नहीं गया। Settings → Models से text model चुनें।");
        }
        if (!GeminiModelCatalog.isTextChatId(clean)) {
            throw new Exception("चुना हुआ model '" + clean
                + "' text chat के लिए compatible नहीं है (audio/image model)। "
                + "Settings में text chat model चुनें।");
        }
        return clean;
    }

    private String generateOnce(String key, String model, String system,
                                String prompt, String image) throws Exception {
        String endpoint = BASE_URL + "/models/" + Uri.encode(model)
            + ":generateContent";
        HttpURLConnection c = open(endpoint, "POST", key);
        try {
            c.setDoOutput(true);
            c.setRequestProperty(
                "Content-Type", "application/json; charset=utf-8");

            JSONArray parts = new JSONArray()
                .put(new JSONObject().put("text", prompt));
            if (image != null) {
                parts.put(new JSONObject().put("inline_data",
                    new JSONObject()
                        .put("mime_type", "image/jpeg")
                        .put("data", image)));
            }

            JSONObject body = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put(
                        "text", system == null ? "" : system))))
                .put("contents", new JSONArray().put(
                    new JSONObject().put("parts", parts)));

            write(c, body.toString());
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key);

            JSONArray candidates =
                new JSONObject(response).optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) {
                throw new Exception("Gemini ने कोई जवाब नहीं दिया।");
            }
            JSONObject content =
                candidates.getJSONObject(0).optJSONObject("content");
            JSONArray answerParts =
                content == null ? null : content.optJSONArray("parts");
            String answer = answerParts == null || answerParts.length() == 0
                ? "" : answerParts.getJSONObject(0).optString("text", "").trim();
            if (answer.isEmpty()) throw new Exception("Gemini का जवाब खाली है।");
            return answer;
        } finally {
            c.disconnect();
        }
    }

    /** Generates one complete Gemini TTS audio response. Does not play audio. */
    public JSONObject generateTts(String key, String text, String voiceName)
            throws Exception {
        String cleanKey = requireKey(key);
        if (text == null || text.trim().isEmpty()) {
            throw new Exception("आवाज़ बनाने के लिए text खाली है।");
        }
        if (voiceName == null || voiceName.trim().isEmpty()) {
            throw new Exception("पहले Settings में Natural Voice चुनें।");
        }

        String cleanText = text.trim();
        String cleanVoice = voiceName.trim();

        // Fast path: reuse the last working TTS model so each chunk needs
        // exactly one POST and no repeated /models catalog download.
        String cached = cachedTtsModel;
        if (cached != null && !cached.isEmpty()) {
            try {
                return generateTtsOnce(cleanKey, cleanText, cleanVoice, cached);
            } catch (ApiException e) {
                if (e.code != 404 && e.code != 400) throw e;
                cachedTtsModel = "";
            }
        }

        List<GeminiModelCatalog.Model> ttsModels =
            discoverTtsModels(cleanKey);
        if (ttsModels.isEmpty()) {
            throw new Exception("इस API key पर कोई Gemini TTS model उपलब्ध नहीं है। Models refresh करके देखें।");
        }

        Exception last = null;
        for (GeminiModelCatalog.Model model : ttsModels) {
            try {
                JSONObject result =
                    generateTtsOnce(cleanKey, cleanText, cleanVoice, model.id);
                cachedTtsModel = model.id;
                return result;
            } catch (ApiException e) {
                if (e.code != 404 && e.code != 400) throw e;
                last = e;
            }
        }
        throw new Exception("कोई Gemini TTS model इस voice के साथ काम नहीं कर पाया।"
            + (last == null ? "" : " " + last.getMessage()));
    }

    /** Discovers and remembers a working TTS model ahead of the next answer. */
    public String primeTtsModel(String key) throws Exception {
        String cleanKey = requireKey(key);
        String cached = cachedTtsModel;
        if (cached != null && !cached.isEmpty()) return cached;
        List<GeminiModelCatalog.Model> ttsModels =
            discoverTtsModels(cleanKey);
        if (ttsModels.isEmpty()) return "";
        cachedTtsModel = ttsModels.get(0).id;
        return cachedTtsModel;
    }

    public static String cachedTtsModelId() {
        return cachedTtsModel;
    }

    public static void clearCachedTtsModel() {
        cachedTtsModel = "";
    }

    private JSONObject generateTtsOnce(String key, String text,
                                       String voiceName, String model)
            throws Exception {
        String endpoint = BASE_URL + "/interactions";
        HttpURLConnection c = open(endpoint, "POST", key);
        try {
            c.setDoOutput(true);
            c.setRequestProperty(
                "Content-Type", "application/json; charset=utf-8");

            JSONObject textPart = new JSONObject()
                .put("type", "text")
                .put("text", text);
            JSONObject userInput = new JSONObject()
                .put("type", "user_input")
                .put("content", new JSONArray().put(textPart));

            JSONObject body = new JSONObject()
                .put("model", model)
                .put("input", new JSONArray().put(userInput))
                .put("response_format", new JSONObject().put("type", "audio"))
                .put("generation_config", new JSONObject()
                    .put("speech_config", new JSONArray().put(
                        new JSONObject().put("voice", voiceName))));

            write(c, body.toString());
            int code = c.getResponseCode();
            String response = readBody(c);
            requireSuccess(code, response, key);

            JSONObject root = new JSONObject(response);

            // Documented Interactions response: steps[] -> model_output ->
            // content[] -> audio data.
            JSONArray steps = root.optJSONArray("steps");
            if (steps != null) {
                for (int i = steps.length() - 1; i >= 0; i--) {
                    JSONObject step = steps.optJSONObject(i);
                    if (step == null) continue;
                    String stepType = step.optString("type", "");
                    if (!stepType.isEmpty() && !"model_output".equals(stepType)) {
                        continue;
                    }
                    JSONArray content = step.optJSONArray("content");
                    if (content == null) continue;
                    for (int j = content.length() - 1; j >= 0; j--) {
                        JSONObject part = content.optJSONObject(j);
                        if (part == null) continue;
                        String data = part.optString("data", "");
                        if (data.isEmpty()) continue;
                        String partType = part.optString("type", "");
                        if (!partType.isEmpty() && !"audio".equals(partType)) {
                            continue;
                        }
                        String mime = part.optString("mime_type",
                            part.optString("mimeType", "audio/wav"));
                        return new JSONObject()
                            .put("data", data)
                            .put("mimeType", mime)
                            .put("model", model);
                    }
                }
            }

            // Compatibility with the older generateContent audio shape.
            JSONArray candidates = root.optJSONArray("candidates");
            if (candidates != null) {
                for (int i = 0; i < candidates.length(); i++) {
                    JSONObject candidate = candidates.optJSONObject(i);
                    JSONObject content = candidate == null
                        ? null : candidate.optJSONObject("content");
                    JSONArray parts = content == null
                        ? null : content.optJSONArray("parts");
                    if (parts == null) continue;
                    for (int j = 0; j < parts.length(); j++) {
                        JSONObject part = parts.optJSONObject(j);
                        JSONObject audio = part == null
                            ? null : part.optJSONObject("inlineData");
                        if (audio == null) continue;
                        String data = audio.optString("data", "");
                        String mimeType = audio.optString("mimeType", "");
                        if (!data.isEmpty() && !mimeType.isEmpty()) {
                            return new JSONObject()
                                .put("data", data)
                                .put("mimeType", mimeType)
                                .put("model", model);
                        }
                    }
                }
            }

            throw new Exception("Gemini ने audio data नहीं लौटाया।");
        } finally {
            c.disconnect();
        }
    }

    public static String normalizeModel(String model) {
        String clean = model == null ? "" : model.trim();
        if (clean.startsWith("models/")) clean = clean.substring(7);
        return clean;
    }

    private String requireKey(String key) throws Exception {
        if (key == null || key.trim().isEmpty()) {
            throw new Exception("Gemini API key उपलब्ध नहीं है। Settings में key सेव करें।");
        }
        return key.trim();
    }

    private HttpURLConnection open(String address, String method, String key)
            throws Exception {
        return open(address, method, key, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
    }

    private HttpURLConnection open(String address, String method, String key,
                                   int connectTimeoutMs, int readTimeoutMs)
            throws Exception {
        HttpURLConnection c =
            (HttpURLConnection) new URL(address).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(connectTimeoutMs);
        c.setReadTimeout(readTimeoutMs);
        c.setRequestProperty("x-goog-api-key", key == null ? "" : key);
        return c;
    }

    private String readBody(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        InputStream stream =
            code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        if (stream == null) return "";
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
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

    private void requireSuccess(int code, String response, String key)
            throws ApiException {
        if (code >= 200 && code < 300) return;
        throw new ApiException(code, errorMessage(code, response, key));
    }

    /** Pure mapper so HTTP 400/401/403/404/429 handling is unit-testable. */
    static String errorMessage(int code, String response, String key) {
        String safe = response == null ? "" : response;
        if (key != null && !key.isEmpty()) safe = safe.replace(key, "[redacted]");
        if (safe.length() > 240) safe = safe.substring(0, 240);

        String reason = code == 400
            ? "Request अस्वीकार हुई (model capability या request body जाँचें)"
            : code == 404 ? "Model या endpoint उपलब्ध नहीं है (गलत/पुराना model ID)"
            : code == 401 || code == 403 ? "Authentication असफल"
            : code == 429 ? "Rate limit/quota पूरी हुई"
            : "Gemini request असफल";

        return reason + " (HTTP " + code + ")"
            + (safe.isEmpty() ? "" : ": " + safe);
    }
}
