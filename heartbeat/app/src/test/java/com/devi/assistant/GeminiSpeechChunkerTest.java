package com.devi.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class GeminiSpeechChunkerTest {

    @Test
    public void shortTextStaysOneChunk() {
        List<String> chunks = GeminiSpeechChunker.split("नमस्ते, मैं देवी हूँ।", 900);
        assertEquals(1, chunks.size());
        assertEquals("नमस्ते, मैं देवी हूँ।", chunks.get(0));
    }

    @Test
    public void emptyTextReturnsNoChunks() {
        assertTrue(GeminiSpeechChunker.split(null, 900).isEmpty());
        assertTrue(GeminiSpeechChunker.split("   ", 900).isEmpty());
    }

    @Test
    public void sentencesArePackedUnderTheLimit() {
        String text = "पहला वाक्य। दूसरा वाक्य। तीसरा वाक्य।";
        List<String> chunks = GeminiSpeechChunker.split(text, 100);
        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).length() <= 100);
    }

    @Test
    public void hindiDandaCreatesChunkBoundaries() {
        String text = "यह पहला है। यह दूसरा है। यह तीसरा है।";
        List<String> chunks = GeminiSpeechChunker.split(text, 100);
        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).contains("तीसरा"));
    }

    @Test
    public void longTextIsSplitWithoutLosingWords() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            text.append("यह वाक्य संख्या ").append(i).append(" है। ");
        }
        List<String> chunks = GeminiSpeechChunker.split(text.toString(), 120);
        assertTrue(chunks.size() > 1);
        for (String chunk : chunks) {
            assertTrue("chunk too long: " + chunk.length(), chunk.length() <= 120);
        }
        String joined = String.join(" ", chunks);
        assertTrue(joined.contains("संख्या 0"));
        assertTrue(joined.contains("संख्या 39"));
    }

    @Test
    public void mixedHindiEnglishIsPreserved() {
        String text = "Hello दोस्त, आज weather अच्छा है। Let us chat in mixed style!";
        List<String> chunks = GeminiSpeechChunker.split(text, 200);
        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).contains("weather"));
        assertTrue(chunks.get(0).contains("mixed style"));
    }

    @Test
    public void streamingSplitStartsWithShortFirstChunk() {
        String text = "नमस्ते दोस्तों, आज का दिन बहुत अच्छा है और हम बात करेंगे। "
            + "दूसरा वाक्य यहाँ है। तीसरा वाक्य भी है।";
        List<String> chunks = GeminiSpeechChunker.splitForStreaming(text, 60, 400);
        assertTrue(chunks.size() > 1);
        assertTrue("first chunk should be short: " + chunks.get(0).length(),
            chunks.get(0).length() <= 60);
        String joined = String.join(" ", chunks);
        assertTrue(joined.contains("नमस्ते दोस्तों"));
        assertTrue(joined.contains("तीसरा वाक्य"));
        for (String chunk : chunks) {
            assertTrue("chunk too long: " + chunk.length(), chunk.length() <= 400);
        }
    }

    @Test
    public void streamingSplitKeepsShortTextAsSingleChunk() {
        String text = "नमस्ते, मैं देवी हूँ।";
        List<String> chunks = GeminiSpeechChunker.splitForStreaming(text, 140, 700);
        assertEquals(1, chunks.size());
        assertEquals(text, chunks.get(0));
    }

    @Test
    public void streamingSplitEmptyTextReturnsNoChunks() {
        assertTrue(GeminiSpeechChunker.splitForStreaming(null, 140, 700).isEmpty());
        assertTrue(GeminiSpeechChunker.splitForStreaming("   ", 140, 700).isEmpty());
    }

    @Test
    public void veryLongWordIsHardSplit() {
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < 350; i++) word.append('क');
        List<String> chunks = GeminiSpeechChunker.split(word.toString(), 100);
        assertEquals(4, chunks.size());
        for (String chunk : chunks) assertTrue(chunk.length() <= 100);
    }
}
