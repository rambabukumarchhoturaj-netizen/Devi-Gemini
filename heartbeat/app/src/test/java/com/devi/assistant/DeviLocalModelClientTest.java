package com.devi.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public class DeviLocalModelClientTest {

    @Test
    public void loopbackEndpointsAreNormalized() {
        assertEquals("http://127.0.0.1:8080",
            DeviLocalModelClient.normalizeEndpoint(null));
        assertEquals("http://127.0.0.1:8080",
            DeviLocalModelClient.normalizeEndpoint(""));
        assertEquals("http://127.0.0.1:8080",
            DeviLocalModelClient.normalizeEndpoint(" HTTP://127.0.0.1:8080/ "));
        assertEquals("http://localhost:11434",
            DeviLocalModelClient.normalizeEndpoint("http://localhost:11434///"));
        assertEquals("http://[::1]:8766",
            DeviLocalModelClient.normalizeEndpoint("http://[::1]:8766/"));
    }

    @Test
    public void nonLoopbackAndUnsafeEndpointsAreRejected() {
        String[] rejected = {
            "http://example.com:8080",
            "https://generativelanguage.googleapis.com",
            "http://127.0.0.1.evil.com:8080",
            "http://localhost:8080/path?x=1",
            "http://user:pass@127.0.0.1:8080",
            "ftp://127.0.0.1:8080",
            "not a url"
        };
        for (String raw : rejected) {
            try {
                DeviLocalModelClient.normalizeEndpoint(raw);
                org.junit.Assert.fail("must reject " + raw);
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().length() > 0);
            }
        }
    }

    @Test
    public void loopbackHostRecognition() {
        assertTrue(DeviLocalModelClient.isLoopbackHost("127.0.0.1"));
        assertTrue(DeviLocalModelClient.isLoopbackHost("LOCALHOST"));
        assertTrue(DeviLocalModelClient.isLoopbackHost("::1"));
        assertFalse(DeviLocalModelClient.isLoopbackHost("10.0.0.1"));
        assertFalse(DeviLocalModelClient.isLoopbackHost(null));
    }

    @Test
    public void requestBuilderIncludesOptionalModelAndLoopbackSafeFields() throws Exception {
        JSONObject body = DeviLocalModelClient.buildChatRequest(
            "system", "hello", 5000, 2f, "session-1", " qwen2.5 ", true);
        assertEquals("system", body.getJSONArray("messages")
            .getJSONObject(0).getString("content"));
        assertEquals("hello", body.getJSONArray("messages")
            .getJSONObject(1).getString("content"));
        assertEquals(2048, body.getInt("max_tokens"));
        assertEquals(1.0, body.getDouble("temperature"), 0.0001);
        assertEquals("qwen2.5", body.getString("model"));
        assertEquals("session-1", body.getString("session_id"));
        assertTrue(body.getBoolean("devi_memory_sync"));

        JSONObject noModel = DeviLocalModelClient.buildChatRequest(
            "s", "u", 16, 0f, null, "", false);
        assertFalse(noModel.has("model"));
        assertEquals("android-local", noModel.getString("session_id"));
        assertEquals(16, noModel.getInt("max_tokens"));
        assertEquals(0.0, noModel.getDouble("temperature"), 0.0001);
    }

    @Test
    public void modelListAndAnswerParsersWorkForOpenAiCompatibleResponses() {
        List<String> ids = DeviLocalModelClient.parseModelIds(
            "{\"data\":[{\"id\":\"llama3.2\"},{\"id\":\"qwen2.5\"},"
                + "{\"id\":\"llama3.2\"},{\"id\":\" \"}]}");
        assertEquals(2, ids.size());
        assertEquals("llama3.2", ids.get(0));
        assertEquals("qwen2.5", ids.get(1));
        assertTrue(DeviLocalModelClient.parseModelIds("{}").isEmpty());

        assertEquals("OK", DeviLocalModelClient.parseChatAnswer(
            "{\"choices\":[{\"message\":{\"content\":\" OK \"}}]}"));
        assertEquals("", DeviLocalModelClient.parseChatAnswer("not json"));
    }
}
