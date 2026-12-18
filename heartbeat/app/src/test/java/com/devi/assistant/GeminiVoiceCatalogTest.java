package com.devi.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class GeminiVoiceCatalogTest {

    private static final String VOICES_JSON = "{"
        + "\"voices\":["
        + "{\"id\":\"Kore\",\"display_name\":\"Kore\",\"language_code\":\"en-US\","
        + "\"accent\":\"American\",\"gender\":\"female\",\"pitch\":\"medium\","
        + "\"persona\":\"Warm, Friendly\",\"context\":\"Conversational\","
        + "\"type\":\"prebuilt\"},"
        + "{\"id\":\"Puck\",\"display_name\":\"Puck\",\"language_code\":\"hi-IN\","
        + "\"gender\":\"male\",\"type\":\"prebuilt\"},"
        + "{\"id\":\"voice_abc123\",\"display_name\":\"My Voice\","
        + "\"language_code\":\"en-GB\",\"type\":\"prompted\"}"
        + "]}";

    @Test
    public void parsesVoicesApiResponse() throws Exception {
        List<GeminiVoiceCatalog.Voice> voices =
            GeminiVoiceCatalog.parse(VOICES_JSON);
        assertEquals(3, voices.size());
        assertEquals("Kore", voices.get(0).id);
        assertTrue(voices.get(0).isPrebuilt());
        assertEquals("en-US · American", voices.get(0).languageLabel());
        assertTrue(voices.get(2).isCustom());
    }

    @Test
    public void hindiFilterKeepsHindiAndUnlabelledVoices() throws Exception {
        List<GeminiVoiceCatalog.Voice> voices =
            GeminiVoiceCatalog.parse(VOICES_JSON);
        List<GeminiVoiceCatalog.Voice> hindi =
            GeminiVoiceCatalog.filterByLanguage(voices, "hi");
        assertEquals(1, hindi.size());
        assertEquals("Puck", hindi.get(0).id);
    }

    @Test
    public void englishFilterMatchesAllEnglishRegions() throws Exception {
        List<GeminiVoiceCatalog.Voice> voices =
            GeminiVoiceCatalog.parse(VOICES_JSON);
        List<GeminiVoiceCatalog.Voice> english =
            GeminiVoiceCatalog.filterByLanguage(voices, "en");
        assertEquals(2, english.size());
    }

    @Test
    public void emptyFilterReturnsAllVoices() throws Exception {
        List<GeminiVoiceCatalog.Voice> voices =
            GeminiVoiceCatalog.parse(VOICES_JSON);
        assertEquals(3, GeminiVoiceCatalog.filterByLanguage(voices, "").size());
    }

    @Test
    public void documentedPrebuiltListContainsOfficialVoices() {
        assertTrue(GeminiVoiceCatalog.isDocumentedPrebuilt("Kore"));
        assertTrue(GeminiVoiceCatalog.isDocumentedPrebuilt("Sulafat"));
        assertTrue(GeminiVoiceCatalog.isDocumentedPrebuilt("Zephyr"));
        assertFalse(GeminiVoiceCatalog.isDocumentedPrebuilt("NotAVoice"));
        assertEquals(30, GeminiVoiceCatalog.DOCUMENTED_PREBUILT_VOICES.length);
    }

    @Test
    public void findReturnsOnlyExactVoiceId() throws Exception {
        List<GeminiVoiceCatalog.Voice> voices =
            GeminiVoiceCatalog.parse(VOICES_JSON);
        assertEquals("Kore", GeminiVoiceCatalog.find(voices, "Kore").id);
        assertNull(GeminiVoiceCatalog.find(voices, "kore"));
    }
}
