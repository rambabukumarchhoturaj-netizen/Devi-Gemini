package com.devi.assistant;

import java.util.ArrayList;
import java.util.List;

/** Splits a Gemini text answer into speakable TTS chunks at sentence boundaries. */
public final class GeminiSpeechChunker {

    private GeminiSpeechChunker() { }

    public static List<String> split(String text, int maxChars) {
        ArrayList<String> chunks = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) return chunks;

        int limit = Math.max(100, maxChars);
        String normalized = text.trim();

        // Sentence-ish units, including Hindi danda and line breaks.
        String[] sentences = normalized.split(
            "(?<=[\\.!?।])\\s+|\\n+");
        StringBuilder current = new StringBuilder();

        for (String sentence : sentences) {
            String clean = sentence == null ? "" : sentence.trim();
            if (clean.isEmpty()) continue;

            if (clean.length() > limit) {
                flush(chunks, current);
                for (String piece : splitLongSentence(clean, limit)) {
                    chunks.add(piece);
                }
                continue;
            }

            if (current.length() == 0) {
                current.append(clean);
            } else if (current.length() + 1 + clean.length() <= limit) {
                current.append(' ').append(clean);
            } else {
                flush(chunks, current);
                current.append(clean);
            }
        }
        flush(chunks, current);
        return chunks;
    }

    private static void flush(List<String> chunks, StringBuilder current) {
        if (current.length() == 0) return;
        chunks.add(current.toString().trim());
        current.setLength(0);
    }

    private static List<String> splitLongSentence(String sentence, int limit) {
        ArrayList<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        for (String word : sentence.split("\\s+")) {
            if (word.isEmpty()) continue;

            if (word.length() > limit) {
                flushWords(out, current);
                for (int start = 0; start < word.length(); start += limit) {
                    out.add(word.substring(
                        start, Math.min(word.length(), start + limit)));
                }
                continue;
            }

            if (current.length() == 0) {
                current.append(word);
            } else if (current.length() + 1 + word.length() <= limit) {
                current.append(' ').append(word);
            } else {
                flushWords(out, current);
                current.append(word);
            }
        }
        flushWords(out, current);
        return out;
    }

    private static void flushWords(List<String> out, StringBuilder current) {
        if (current.length() == 0) return;
        out.add(current.toString().trim());
        current.setLength(0);
    }
}
