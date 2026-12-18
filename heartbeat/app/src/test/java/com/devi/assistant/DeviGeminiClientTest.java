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
    public void normalizeModelStripsModelsPrefix() {
        assertEquals("gemini-2.5-flash",
            DeviGeminiClient.normalizeModel("models/gemini-2.5-flash"));
        assertEquals("", DeviGeminiClient.normalizeModel(null));
        assertEquals("", DeviGeminiClient.normalizeModel("  "));
    }
}
