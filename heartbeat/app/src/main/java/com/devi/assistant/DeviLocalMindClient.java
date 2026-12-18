package com.devi.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Authenticated client for the optional loopback Devi Mind/PTy service in Termux. */
public final class DeviLocalMindClient {
    private final SharedPreferences prefs;
    private final DeviSecretStore secrets;

    public DeviLocalMindClient(Context context) {
        Context app = context.getApplicationContext();
        prefs = app.getSharedPreferences("devi_settings", Context.MODE_PRIVATE);
        secrets = new DeviSecretStore(app);
    }

    private String endpoint() {
        String value = prefs.getString("local_model_endpoint", "http://127.0.0.1:8080");
        return value == null ? "" : value.trim().replaceAll("/+$", "");
    }

    public boolean isPythonMindEndpoint() {
        String value = endpoint();
        return "http://127.0.0.1:8766".equals(value)
                || "http://localhost:8766".equals(value);
    }

    public void syncAndroidMemories(JSONArray memories) throws Exception {
        if (!isPythonMindEndpoint()) throw new IllegalStateException("Set the Python Devi Mind endpoint first");
        if (memories == null) return;
        for (int start = 0; start < memories.length(); start += 4) {
            JSONArray batch = new JSONArray();
            for (int i = start; i < Math.min(start + 4, memories.length()); i++) {
                batch.put(memories.getJSONObject(i));
            }
            request("POST", "/v1/mind/sync/memories", new JSONObject().put("memories", batch));
        }
    }

    public JSONObject addKnowledgeDocument(String title, String content) throws Exception {
        if (!isPythonMindEndpoint()) throw new IllegalStateException("Set the Python Devi Mind endpoint first");
        return request("POST", "/v1/mind/knowledge", new JSONObject()
                .put("title", title).put("content", content).put("source", "Devi Android local import"));
    }

    private JSONObject request(String method, String path, JSONObject body) throws Exception {
        String token = secrets.get("local_mind_token");
        if (token.isEmpty()) throw new IllegalStateException("Local Mind bearer token is not configured");
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(endpoint() + path).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(7000);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Accept", "application/json");
            if (body != null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
            }
            int code = connection.getResponseCode();
            InputStream input = code >= 200 && code < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            if (input != null) {
                try (InputStream in = input) {
                    byte[] buffer = new byte[8192]; int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (result.size() + read > 1024 * 1024) throw new IllegalStateException("Local Mind response exceeds 1 MB");
                        result.write(buffer, 0, read);
                    }
                }
            }
            String text = result.toString("UTF-8");
            JSONObject response = text.isEmpty() ? new JSONObject() : new JSONObject(text);
            if (code < 200 || code >= 300) {
                String message = response.optJSONObject("error") == null
                        ? "Local Mind HTTP " + code
                        : response.optJSONObject("error").optString("message", "Local Mind HTTP " + code);
                throw new IllegalStateException(message);
            }
            return response;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    public JSONObject createTerminal(String directory, int columns, int rows) throws Exception {
        return request("POST", "/terminal/sessions", new JSONObject()
                .put("cwd", directory).put("columns", columns).put("rows", rows));
    }

    public JSONObject writeTerminal(String sessionId, String command) throws Exception {
        return request("POST", "/terminal/sessions/" + sessionId + "/input",
                new JSONObject().put("command", command));
    }

    public JSONObject pollTerminal(String sessionId, long offset) throws Exception {
        return request("GET", "/terminal/sessions/" + sessionId + "/output?offset=" + Math.max(0, offset), null);
    }

    public JSONObject listTerminals() throws Exception {
        return request("GET", "/terminal/sessions", null);
    }

    public JSONObject closeTerminal(String sessionId) throws Exception {
        return request("DELETE", "/terminal/sessions/" + sessionId, null);
    }
}
