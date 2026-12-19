package com.devi.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DeviGeminiClientTest {

    @Test
    public void http400ExplainsModelCapabilityProblem() {
        String message = DeviGeminiClient.errorMessage(400, "", "key");
        assertTrue(message.contains("capability"));
        assertTrue(message.contains("HTTP 400"));
    }

    @Test
    public void http401And403AreAuthenticationErrors() {
        assertTrue(DeviGeminiClient.errorMessage(401, "", "key")
            .contains("Authentication असफल"));
        assertTrue(DeviGeminiClient.errorMessage(403, "", "key")
            .contains("Authentication असफल"));
    }

    @Test
    public void http404IsModelNotAvailable() {
        String message = DeviGeminiClient.errorMessage(404, "", "key");
        assertTrue(message.contains("Model या endpoint उपलब्ध नहीं"));
        assertTrue(message.contains("HTTP 404"));
    }

    @Test
    public void http429IsQuotaError() {
        assertTrue(DeviGeminiClient.errorMessage(429, "", "key")
            .contains("Rate limit/quota"));
    }

    @Test
    public void apiKeyIsRedactedFromErrorMessage() {
        String message = DeviGeminiClient.errorMessage(
            401, "invalid key SECRET123 rejected", "SECRET123");
        assertFalse(message.contains("SECRET123"));
        assertTrue(message.contains("[redacted]"));
    }

    @Test
    public void conversationRequestCarriesSystemAndAllTurns() throws Exception {
        org.json.JSONArray contents = new org.json.JSONArray()
            .put(new org.json.JSONObject().put("role", "user")
                .put("parts", new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("text", "website बनाओ"))))
            .put(new org.json.JSONObject().put("role", "model")
                .put("parts", new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("text", "DEVI_TOOL_CALL {}"))))
            .put(new org.json.JSONObject().put("role", "user")
                .put("parts", new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("text", "TOOL RESULT: ok"))));

        org.json.JSONObject body = DeviGeminiClient.buildConversationRequest(
            "system prompt", contents);
        assertEquals("system prompt", body.getJSONObject("systemInstruction")
            .getJSONArray("parts").getJSONObject(0).getString("text"));
        org.json.JSONArray sent = body.getJSONArray("contents");
        assertEquals(3, sent.length());
        assertEquals("user", sent.getJSONObject(0).getString("role"));
        assertEquals("model", sent.getJSONObject(1).getString("role"));
        assertTrue(sent.getJSONObject(2).getJSONArray("parts")
            .getJSONObject(0).getString("text").contains("TOOL RESULT"));
    }

    @Test
    public void conversationAnswerJoinsTextPartsAndReportsBlocks() throws Exception {
        String response = "{\"candidates\":[{\"content\":{\"parts\":["
            + "{\"text\":\"पहला\"},{\"text\":\"दूसरा\"}]}}]}";
        assertEquals("पहला\nदूसरा",
            DeviGeminiClient.extractConversationAnswer(response));

        try {
            DeviGeminiClient.extractConversationAnswer(
                "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
            org.junit.Assert.fail("blocked response must throw");
        } catch (Exception error) {
            assertTrue(error.getMessage().contains("SAFETY"));
        }

        try {
            DeviGeminiClient.extractConversationAnswer("{\"candidates\":[]}");
            org.junit.Assert.fail("empty response must throw");
        } catch (Exception error) {
            assertTrue(error.getMessage().contains("जवाब नहीं"));
        }
    }

    @Test
    public void normalizeModelStripsModelsPrefix() {
        assertEquals("gemini-2.5-flash",
            DeviGeminiClient.normalizeModel("models/gemini-2.5-flash"));
        assertEquals("", DeviGeminiClient.normalizeModel(null));
        assertEquals("", DeviGeminiClient.normalizeModel("  "));
    }
    @Test
    public void fastTestRequestIsOneTinyZeroTemperatureProbe() throws Exception {
        org.json.JSONObject body = DeviGeminiClient.buildFastTestRequest();
        assertFalse(body.has("systemInstruction"));
        org.json.JSONArray contents = body.getJSONArray("contents");
        assertEquals(1, contents.length());
        String prompt = contents.getJSONObject(0).getJSONArray("parts")
            .getJSONObject(0).getString("text");
        assertTrue(prompt.contains("OK"));
        org.json.JSONObject config = body.getJSONObject("generationConfig");
        assertEquals(64, config.getInt("maxOutputTokens"));
        assertEquals(0, config.getInt("temperature"));
        assertEquals(1, config.getInt("candidateCount"));
    }

    @Test
    public void fastTestAnswerAcceptsReplyAndTinyBudgetButRejectsBlock() throws Exception {
        assertEquals("OK", DeviGeminiClient.extractTestAnswer(
            "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK\"}]}}]}"));
        assertEquals("OK", DeviGeminiClient.extractTestAnswer(
            "{\"candidates\":[{\"finishReason\":\"MAX_TOKENS\"}]}"));
        assertEquals("OK", DeviGeminiClient.extractTestAnswer(
            "{\"candidates\":[{\"finishReason\":\"STOP\"}]}"));
        try {
            DeviGeminiClient.extractTestAnswer(
                "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
            org.junit.Assert.fail("blocked probe must throw");
        } catch (Exception error) {
            assertTrue(error.getMessage().contains("SAFETY"));
        }
        try {
            DeviGeminiClient.extractTestAnswer(
                "{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}");
            org.junit.Assert.fail("safety finish must throw");
        } catch (Exception error) {
            assertTrue(error.getMessage().contains("SAFETY"));
        }
    }

}
