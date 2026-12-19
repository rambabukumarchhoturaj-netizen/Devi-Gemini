package com.devi.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenAI-compatible local llama.cpp / Ollama / LM Studio client.
 * This class only talks to loopback (127.0.0.1 / localhost / ::1); no prompt
 * is ever sent to a cloud host by this class and no API key is required.
 */
public final class DeviLocalModelClient {
    private final Context context;
    private final SharedPreferences prefs;
    private final DeviSecretStore secrets;

    public DeviLocalModelClient(Context c) {
        context = c.getApplicationContext();
        prefs = context.getSharedPreferences("devi_settings", Context.MODE_PRIVATE);
        secrets = new DeviSecretStore(context);
    }

    public boolean isEnabled() {
        return prefs.getBoolean("local_model_enabled", false);
    }

    public String endpoint() {
        String e = prefs.getString("local_model_endpoint", "http://127.0.0.1:8080");
        return normalizeEndpoint(e);
    }

    public String modelName() {
        String value = prefs.getString("local_model_name", "");
        return value == null ? "" : value.trim();
    }

    /** Normalizes a loopback HTTP endpoint; throws for any non-local host. */
    public static String normalizeEndpoint(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return "http://127.0.0.1:8080";
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                throw new IllegalArgumentException("Local endpoint http:// से शुरू होना चाहिए");
            }
            if (!isLoopbackHost(host)) {
                throw new IllegalArgumentException(
                    "सिर्फ localhost endpoint चलेगा (127.0.0.1 / localhost / ::1); "
                        + "बाहर data नहीं भेजा जाएगा");
            }
            if (uri.getPort() > 65535) {
                throw new IllegalArgumentException("Local endpoint port गलत है");
            }
            String path = uri.getPath();
            if ((path != null && !path.isEmpty() && !"/".equals(path))
                    || uri.getQuery() != null || uri.getUserInfo() != null
                    || uri.getFragment() != null) {
                throw new IllegalArgumentException(
                    "Local endpoint में path/query/user-info नहीं चाहिए");
            }
            return uri.getScheme().toLowerCase() + "://" + uri.getHost().toLowerCase()
                + (uri.getPort() >= 0 ? ":" + uri.getPort() : "");
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Local endpoint URL गलत है: " + e.getMessage());
        }
    }

    public static boolean isLoopbackHost(String host) {
        if (host == null) return false;
        String value = host.trim().toLowerCase();
        return "127.0.0.1".equals(value)
            || "localhost".equals(value)
            || "::1".equals(value)
            || "[::1]".equals(value);
    }

    public String generate(String systemPrompt, String userText, int maxTokens, float temperature)
            throws Exception {
        return generate(systemPrompt, userText, maxTokens, temperature, null);
    }

    public String generate(String systemPrompt, String userText, int maxTokens,
                           float temperature, String sessionId) throws Exception {
        if (!isEnabled()) throw new IllegalStateException("Local model disabled in Devi settings");
        return generateInternal(systemPrompt, userText, maxTokens, temperature, sessionId);
    }

    public String testGenerate(String systemPrompt, String userText) throws Exception {
        return generateInternal(systemPrompt, userText, 48, 0f, null);
    }

    private String generateInternal(String systemPrompt, String userText, int maxTokens,
                                    float temperature, String sessionId) throws Exception {
        HttpURLConnection c = null;
        try {
            URL url = new URL(endpoint() + "/v1/chat/completions");
            c = (HttpURLConnection) url.openConnection();
            c.setRequestMethod("POST"); c.setConnectTimeout(4000); c.setReadTimeout(180000);
            c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            String localToken = secrets.get("local_mind_token");
            String targetEndpoint = endpoint();
            boolean pythonMindEndpoint =
                    "http://127.0.0.1:8766".equals(targetEndpoint)
                    || "http://localhost:8766".equals(targetEndpoint);
            if (pythonMindEndpoint && localToken.isEmpty()) {
                throw new IllegalStateException(
                        "Python Devi Mind bearer token is required in Settings");
            }
            if (!localToken.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + localToken);
            JSONObject body = buildChatRequest(
                systemPrompt, userText, maxTokens, temperature, sessionId,
                modelName(), prefs.getBoolean("python_mind_memory_sync", false));
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = c.getOutputStream()) { out.write(data); }
            int code = c.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder response = new StringBuilder();
            if (stream != null) {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line; while ((line = br.readLine()) != null) response.append(line);
                }
            }
            if (code < 200 || code >= 300) throw new IllegalStateException("Local model HTTP " + code + ": " + response);
            String answer = parseChatAnswer(response.toString());
            if (answer.isEmpty()) throw new IllegalStateException("Local model returned an empty answer");
            return answer;
        } finally { if (c != null) c.disconnect(); }
    }

    /** Pure request builder so model selection and parameters are unit-testable. */
    public static JSONObject buildChatRequest(String systemPrompt, String userText,
                                              int maxTokens, float temperature,
                                              String sessionId, String modelName,
                                              boolean memorySync) throws Exception {
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system")
            .put("content", systemPrompt == null ? "" : systemPrompt));
        messages.put(new JSONObject().put("role", "user")
            .put("content", userText == null ? "" : userText));
        JSONObject body = new JSONObject()
            .put("messages", messages)
            .put("max_tokens", Math.max(16, Math.min(maxTokens, 2048)))
            .put("temperature", Math.max(0f, Math.min(temperature, 1f)))
            .put("session_id", sessionId == null || sessionId.trim().isEmpty()
                ? "android-local" : sessionId.trim())
            .put("devi_memory_sync", memorySync);
        String model = modelName == null ? "" : modelName.trim();
        if (!model.isEmpty()) body.put("model", model);
        return body;
    }

    public static String parseChatAnswer(String response) {
        try {
            JSONObject root = new JSONObject(response == null ? "{}" : response);
            return root.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content", "").trim();
        } catch (Exception error) {
            return "";
        }
    }

    /** Lists model ids exposed by the local OpenAI-compatible server. */
    public List<String> listModels() throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(endpoint() + "/v1/models").openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(3000);
            c.setReadTimeout(5000);
            String token = secrets.get("local_mind_token");
            if (!token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
            int code = c.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder response = new StringBuilder();
            if (stream != null) {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line; while ((line = br.readLine()) != null) response.append(line);
                }
            }
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("Local models HTTP " + code + ": " + response);
            }
            return parseModelIds(response.toString());
        } finally { if (c != null) c.disconnect(); }
    }

    /** Pure parser for OpenAI-compatible GET /v1/models response. */
    public static List<String> parseModelIds(String response) {
        ArrayList<String> ids = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(response == null ? "{}" : response);
            JSONArray data = root.optJSONArray("data");
            if (data == null) return ids;
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id", "").trim();
                if (!id.isEmpty() && !ids.contains(id)) ids.add(id);
            }
        } catch (Exception ignored) { }
        return ids;
    }

    public boolean ping() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(endpoint() + "/health").openConnection();
            c.setConnectTimeout(1500); c.setReadTimeout(1500);
            return c.getResponseCode() >= 200 && c.getResponseCode() < 300;
        } catch (Exception e) { return false; }
        finally { if (c != null) c.disconnect(); }
    }
}
