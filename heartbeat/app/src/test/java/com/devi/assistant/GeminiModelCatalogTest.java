package com.devi.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class GeminiModelCatalogTest {

    private static final String MODELS_JSON = "{"
        + "\"models\":["
        + "{\"name\":\"models/gemini-2.5-flash\",\"displayName\":\"Gemini 2.5 Flash\","
        + "\"supportedGenerationMethods\":[\"generateContent\",\"countTokens\"],"
        + "\"inputTokenLimit\":1048576,\"outputTokenLimit\":8192},"
        + "{\"name\":\"models/gemini-2.5-flash-preview-tts\",\"displayName\":\"Gemini 2.5 Flash TTS\","
        + "\"supportedGenerationMethods\":[\"generateContent\"]},"
        + "{\"name\":\"models/gemini-2.5-flash-image\",\"displayName\":\"Gemini Image\","
        + "\"supportedGenerationMethods\":[\"generateContent\"]},"
        + "{\"name\":\"models/gemini-embedding-001\",\"displayName\":\"Embedding\","
        + "\"supportedGenerationMethods\":[\"embedContent\"]},"
        + "{\"name\":\"models/gemini-live-2.5-flash-preview\",\"displayName\":\"Live\","
        + "\"supportedGenerationMethods\":[\"generateContent\"]},"
        + "{\"name\":\"models/gemini-1.5-pro\",\"displayName\":\"Gemini 1.5 Pro\","
        + "\"supportedGenerationMethods\":[\"generateContent\"]}"
        + "]}";

    @Test
    public void parsesOfficialModelsResponse() throws Exception {
        List<GeminiModelCatalog.Model> models =
            GeminiModelCatalog.parse(MODELS_JSON);
        assertEquals(6, models.size());
        assertEquals("gemini-2.5-flash", models.get(0).id);
        assertEquals("Gemini 2.5 Flash", models.get(0).displayName);
        assertTrue(models.get(0).supports("generateContent"));
        assertEquals(1048576, models.get(0).inputTokenLimit);
    }

    @Test
    public void textChatExcludesAudioImageEmbeddingAndLiveModels() throws Exception {
        List<GeminiModelCatalog.Model> models =
            GeminiModelCatalog.parse(MODELS_JSON);
        List<GeminiModelCatalog.Model> text =
            GeminiModelCatalog.filter(models, GeminiModelCatalog.Task.TEXT_CHAT);

        assertEquals(2, text.size());
        assertEquals("gemini-2.5-flash", text.get(0).id);
        assertEquals("gemini-1.5-pro", text.get(1).id);
    }

    @Test
    public void ttsModelsAreSeparatedFromTextChat() throws Exception {
        List<GeminiModelCatalog.Model> models =
            GeminiModelCatalog.parse(MODELS_JSON);
        List<GeminiModelCatalog.Model> tts =
            GeminiModelCatalog.filter(models, GeminiModelCatalog.Task.TEXT_TO_SPEECH);

        assertEquals(1, tts.size());
        assertEquals("gemini-2.5-flash-preview-tts", tts.get(0).id);
        assertFalse(GeminiModelCatalog.isTextChatId(tts.get(0).id));
    }

    @Test
    public void imageAndEmbeddingTasksAreSeparated() throws Exception {
        List<GeminiModelCatalog.Model> models =
            GeminiModelCatalog.parse(MODELS_JSON);
        assertEquals(1, GeminiModelCatalog.filter(
            models, GeminiModelCatalog.Task.IMAGE_GENERATION).size());
        assertEquals(1, GeminiModelCatalog.filter(
            models, GeminiModelCatalog.Task.EMBEDDING).size());
    }

    @Test
    public void modelWithoutGenerateContentIsNeverTextChat() {
        GeminiModelCatalog.Model embed = new GeminiModelCatalog.Model(
            "gemini-embedding-001", "Embedding",
            Arrays.asList("embedContent"), 0, 0);
        assertFalse(GeminiModelCatalog.supportsTask(
            embed, GeminiModelCatalog.Task.TEXT_CHAT));
    }

    @Test
    public void audioOnlyIdIsRejectedBeforeRequestLayer() {
        assertFalse(GeminiModelCatalog.isTextChatId("gemini-2.5-flash-preview-tts"));
        assertFalse(GeminiModelCatalog.isTextChatId("gemini-3.8-flash-tts"));
        assertFalse(GeminiModelCatalog.isTextChatId("models/gemini-2.5-flash-preview-tts"));
        assertTrue(GeminiModelCatalog.isTextChatId("gemini-2.5-flash"));
        assertTrue(GeminiModelCatalog.isTextChatId("models/gemini-1.5-pro"));
    }

    @Test
    public void selectionIsPreservedOnlyWhenCompatible() throws Exception {
        List<GeminiModelCatalog.Model> text = GeminiModelCatalog.filter(
            GeminiModelCatalog.parse(MODELS_JSON),
            GeminiModelCatalog.Task.TEXT_CHAT);

        assertEquals("gemini-2.5-flash",
            GeminiModelCatalog.resolveSelection("gemini-2.5-flash", text));
        assertEquals("",
            GeminiModelCatalog.resolveSelection("gemini-2.5-flash-preview-tts", text));
        assertEquals("",
            GeminiModelCatalog.resolveSelection("gemini-retired-model", text));
    }

    @Test
    public void unavailableSelectionIsNotSilentlySubstituted() throws Exception {
        List<GeminiModelCatalog.Model> text = GeminiModelCatalog.filter(
            GeminiModelCatalog.parse(MODELS_JSON),
            GeminiModelCatalog.Task.TEXT_CHAT);

        String resolved = GeminiModelCatalog.resolveSelection(
            "gemini-2.5-flash-preview-tts", text);
        assertTrue(resolved.isEmpty());
        assertFalse(resolved.equals(text.get(0).id));
    }

    @Test
    public void readableNameFallsBackToId() {
        GeminiModelCatalog.Model model = new GeminiModelCatalog.Model(
            "gemini-test", "", Arrays.asList("generateContent"), 0, 0);
        assertEquals("gemini-test", model.readableName());
    }
    @Test
    public void defaultModelPrefersFastStableTextModelAndNeverAudio() throws Exception {
        List<GeminiModelCatalog.Model> text = GeminiModelCatalog.filter(
            GeminiModelCatalog.parse(MODELS_JSON),
            GeminiModelCatalog.Task.TEXT_CHAT);
        assertEquals("gemini-2.5-flash",
            GeminiModelCatalog.pickDefaultTextModel(text));
        assertTrue(GeminiModelCatalog.pickDefaultTextModel(
            java.util.Collections.emptyList()).isEmpty());
        List<GeminiModelCatalog.Model> tts = GeminiModelCatalog.filter(
            GeminiModelCatalog.parse(MODELS_JSON),
            GeminiModelCatalog.Task.TEXT_TO_SPEECH);
        assertEquals("", GeminiModelCatalog.pickDefaultTextModel(tts));
    }

}
