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
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** OpenAI-compatible local llama.cpp server client. No prompt is sent to cloud by this class. */
public final class DeviLocalModelClient {
    private final Context context;
    private final SharedPreferences prefs;
    private final DeviSecretStore secrets;
    public DeviLocalModelClient(Context c) {
        context = c.getApplicationContext();
        prefs = context.getSharedPreferences("devi_settings", Context.MODE_PRIVATE);
        secrets = new DeviSecretStore(context);
    }
    public boolean isEnabled() { return prefs.getBoolean("local_model_enabled", false); }
    public String endpoint() {
        String e = prefs.getString("local_model_endpoint", "http://127.0.0.1:8080");
        return e == null || e.trim().isEmpty() ? "http://127.0.0.1:8080" : e.trim().replaceAll("/+$", "");
    }
    public String generate(String systemPrompt, String userText, int maxTokens, float temperature) throws Exception {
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
            c.setRequestMethod("POST"); c.setConnectTimeout(5000); c.setReadTimeout(180000);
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
            JSONArray messages = new JSONArray();
            messages.put(new JSONObject().put("role", "system").put("content", systemPrompt == null ? "" : systemPrompt));
            messages.put(new JSONObject().put("role", "user").put("content", userText == null ? "" : userText));
            JSONObject body = new JSONObject().put("messages", messages)
                    .put("max_tokens", Math.max(64, Math.min(maxTokens, 2048)))
                    .put("temperature", Math.max(0f, Math.min(temperature, 1f)))
                    .put("session_id", sessionId == null || sessionId.trim().isEmpty()
                            ? "android-local" : sessionId.trim())
                    .put("devi_memory_sync", prefs.getBoolean("python_mind_memory_sync", false));
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = c.getOutputStream()) { out.write(data); }
            int code = c.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder response = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line; while ((line = br.readLine()) != null) response.append(line);
            }
            if (code < 200 || code >= 300) throw new IllegalStateException("Local model HTTP " + code + ": " + response);
            JSONObject root = new JSONObject(response.toString());
            String answer = root.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "").trim();
            if (answer.isEmpty()) throw new IllegalStateException("Local model returned an empty answer");
            return answer;
        } finally { if (c != null) c.disconnect(); }
    }
    public boolean ping() {
        HttpURLConnection c = null;
        try { c = (HttpURLConnection) new URL(endpoint() + "/health").openConnection(); c.setConnectTimeout(1500); c.setReadTimeout(1500); return c.getResponseCode() >= 200 && c.getResponseCode() < 300; }
        catch (Exception e) { return false; }
        finally { if (c != null) c.disconnect(); }
    }
}
