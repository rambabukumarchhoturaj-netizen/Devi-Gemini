package com.devi.assistant;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Provider-agnostic tool orchestration loop for DEVI.
 *
 * The orchestrator sends the user request to a {@link Brain} (Gemini in the
 * app), validates any DEVI_TOOL_CALL against real execution through a
 * {@link ToolRunner}, appends the structured real result back into the
 * conversation, and lets the brain decide the next step or final answer.
 *
 * This class has no Android imports so the whole loop is unit-testable on
 * the JVM with fake brains and tool runners.
 */
public final class DeviToolOrchestrator {

    public static final int MAX_TOOL_CALLS = 6;
    public static final int MAX_BRAIN_CALLS = MAX_TOOL_CALLS + 2;
    public static final long DEFAULT_DEADLINE_MS = 180_000L;
    public static final int MAX_RESULT_CHARS = 4000;

    public DeviToolOrchestrator() { }

    /** Cancellation token shared by a chat/voice request, dialog and engine. */
    public static final class CancellationSignal {
        private final java.util.concurrent.atomic.AtomicBoolean cancelled =
            new java.util.concurrent.atomic.AtomicBoolean(false);

        public void cancel() {
            cancelled.set(true);
        }

        public boolean isCancelled() {
            return cancelled.get();
        }
    }

    /** One Gemini turn provider: sends the conversation and returns raw text. */
    public interface Brain {
        String complete(String systemPrompt, JSONArray contents) throws Exception;
    }

    /** Executes one validated tool call and reports the real outcome. */
    public interface ToolRunner {
        ToolOutcome execute(String toolId, String action, JSONObject params);
    }

    /** Progress callbacks for visible UI updates. */
    public interface Listener {
        void onProgress(String message);
        void onToolResult(String toolId, String action, ToolOutcome outcome);
    }

    public static final Listener NO_LISTENER = new Listener() {
        @Override public void onProgress(String message) { }
        @Override public void onToolResult(String toolId, String action,
                                           ToolOutcome outcome) { }
    };

    /** Structured outcome of one real tool execution. */
    public static final class ToolOutcome {
        public final boolean ok;
        public final boolean cancelled;
        public final boolean consentDenied;
        public final String message;

        public ToolOutcome(boolean ok, boolean cancelled, boolean consentDenied,
                           String message) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.consentDenied = consentDenied;
            this.message = message == null ? "" : message;
        }

        public static ToolOutcome ok(String message) {
            return new ToolOutcome(true, false, false, message);
        }

        public static ToolOutcome fail(String message) {
            return new ToolOutcome(false, false, false, message);
        }

        public static ToolOutcome cancelled(String message) {
            return new ToolOutcome(false, true, false, message);
        }

        public static ToolOutcome consentDenied(String message) {
            return new ToolOutcome(false, false, true, message);
        }

        /**
         * Maps the existing executeToolAction() string convention
         * ("सफल: …" / "असफल: …" / "CONSENT_REQUIRED: …") to a structured
         * outcome without changing every legacy tool executor.
         */
        public static ToolOutcome fromToolMessage(String message) {
            String text = message == null ? "" : message.trim();
            if (text.startsWith("सफल")) {
                return new ToolOutcome(true, false, false, text);
            }
            boolean denied = text.startsWith("CONSENT_REQUIRED")
                || text.contains("अनुमति नहीं दी")
                || text.contains("consent dialog timeout");
            return new ToolOutcome(false, false, denied, text);
        }
    }

    /** Final orchestration result. */
    public static final class Result {
        public final boolean ok;
        public final boolean cancelled;
        public final String answer;
        public final String error;
        public final int toolCalls;
        public final List<ToolOutcome> outcomes;

        Result(boolean ok, boolean cancelled, String answer, String error,
               int toolCalls, List<ToolOutcome> outcomes) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.answer = answer == null ? "" : answer;
            this.error = error == null ? "" : error;
            this.toolCalls = toolCalls;
            this.outcomes = Collections.unmodifiableList(
                new ArrayList<>(outcomes));
        }
    }

    public Result run(String systemPrompt, String question, String imageBase64,
                      Brain brain, ToolRunner runner) {
        return run(systemPrompt, question, imageBase64, brain, runner,
            NO_LISTENER, new CancellationSignal(), DEFAULT_DEADLINE_MS);
    }

    public Result run(String systemPrompt, String question, String imageBase64,
                      Brain brain, ToolRunner runner, Listener listener,
                      CancellationSignal cancel, long deadlineMs) {
        try {
            return runChecked(systemPrompt, question, imageBase64, brain,
                runner, listener, cancel, deadlineMs);
        } catch (Exception error) {
            String message = error.getMessage() == null
                || error.getMessage().trim().isEmpty()
                ? error.getClass().getSimpleName() : error.getMessage();
            return new Result(false, false, "", message, 0,
                new ArrayList<>());
        }
    }

    private Result runChecked(String systemPrompt, String question,
                              String imageBase64, Brain brain,
                              ToolRunner runner, Listener listener,
                              CancellationSignal cancel, long deadlineMs)
            throws Exception {
        Listener ui = listener == null ? NO_LISTENER : listener;
        CancellationSignal token = cancel == null
            ? new CancellationSignal() : cancel;
        long budget = deadlineMs <= 0 ? DEFAULT_DEADLINE_MS : deadlineMs;
        long deadline = System.currentTimeMillis() + budget;
        List<ToolOutcome> outcomes = new ArrayList<>();

        if (brain == null || runner == null) {
            return new Result(false, false, "", "Orchestrator dependencies missing",
                0, outcomes);
        }
        String cleanQuestion = question == null ? "" : question.trim();
        if (cleanQuestion.isEmpty()) {
            return new Result(false, false, "", "संदेश खाली है।", 0, outcomes);
        }

        JSONArray contents = new JSONArray();
        contents.put(userTurn(cleanQuestion, imageBase64));

        int toolCalls = 0;
        String lastFailedKey = null;
        String lastVisible = "";

        for (int brainCall = 0; brainCall < MAX_BRAIN_CALLS; brainCall++) {
            if (token.isCancelled()) {
                return new Result(false, true, lastVisible,
                    "अनुरोध रद्द किया गया।", toolCalls, outcomes);
            }
            if (System.currentTimeMillis() > deadline) {
                return new Result(false, false, lastVisible,
                    "समय सीमा पार हो गई; request रोक दिया गया।", toolCalls, outcomes);
            }

            String answer;
            try {
                answer = brain.complete(systemPrompt, contents);
            } catch (Exception error) {
                if (token.isCancelled()) {
                    return new Result(false, true, lastVisible,
                        "अनुरोध रद्द किया गया।", toolCalls, outcomes);
                }
                String message = error.getMessage() == null
                    || error.getMessage().trim().isEmpty()
                    ? error.getClass().getSimpleName() : error.getMessage();
                return new Result(false, false, lastVisible, message,
                    toolCalls, outcomes);
            }
            if (answer == null) answer = "";
            answer = answer.trim();

            if (token.isCancelled()) {
                return new Result(false, true, lastVisible,
                    "अनुरोध रद्द किया गया।", toolCalls, outcomes);
            }
            if (System.currentTimeMillis() > deadline) {
                return new Result(false, false, lastVisible,
                    "समय सीमा पार हो गई; request रोक दिया गया।", toolCalls, outcomes);
            }

            if (!answer.contains(DeviToolRegistry.PROTOCOL_MARKER)) {
                return new Result(true, false,
                    answer.isEmpty() ? lastVisible : answer, "", toolCalls, outcomes);
            }

            String visible = DeviToolRegistry.stripToolCall(answer);
            if (!visible.isEmpty()) lastVisible = visible;

            DeviToolRegistry.ToolCall call =
                DeviToolRegistry.parseToolCall(answer);
            if (call == null) {
                contents.put(modelTurn(answer));
                contents.put(userTurn(toolResultTurn(
                    "(malformed)", "(none)", "ERROR",
                    "Tool call protocol line malformed. Reply with a valid JSON "
                        + "tool call using only registered tools/actions, or a "
                        + "normal final answer.")));
                ui.onProgress("Tool request गलत format में था; Gemini को बताया गया।");
                continue;
            }

            if (toolCalls >= MAX_TOOL_CALLS) {
                String prefix = visible.isEmpty() ? "ठीक है।" : visible;
                return new Result(true, false,
                    prefix + "\n\n⚠️ Tool step limit (" + MAX_TOOL_CALLS
                        + ") पूरी हुई; बाकी काम के लिए नया request भेजें।",
                    "", toolCalls, outcomes);
            }

            String callKey = call.toolId + "|" + call.action + "|"
                + call.params.toString();
            if (callKey.equals(lastFailedKey)) {
                contents.put(modelTurn(answer));
                contents.put(userTurn(toolResultTurn(
                    call.toolId, call.action, "BLOCKED",
                    "यह वही tool call है जो पिछले step पर fail हुआ था; "
                        + "दोबारा execute नहीं किया गया। अलग arguments आज़माएँ "
                        + "या उपयोगकर्ता को असली समस्या बताएँ।")));
                ui.onProgress("वही failing tool call दोबारा नहीं चलाया गया।");
                continue;
            }

            // Paired model turn + tool result turn keeps the Gemini
            // conversation valid across multiple execution steps.
            contents.put(modelTurn(answer));
            ui.onProgress("Tool चल रहा है: " + call.toolId + " › " + call.action);

            ToolOutcome outcome;
            try {
                outcome = runner.execute(call.toolId, call.action, call.params);
            } catch (RuntimeException error) {
                outcome = ToolOutcome.fail("Tool execution exception: "
                    + (error.getMessage() == null
                        ? error.getClass().getSimpleName() : error.getMessage()));
            }
            if (outcome == null) {
                outcome = ToolOutcome.fail("Tool ने कोई result नहीं दिया");
            }
            toolCalls++;
            outcomes.add(outcome);
            ui.onToolResult(call.toolId, call.action, outcome);

            if (token.isCancelled() || outcome.cancelled) {
                return new Result(false, true, lastVisible,
                    "अनुरोध रद्द किया गया।", toolCalls, outcomes);
            }

            String status = outcome.ok ? "SUCCESS"
                : outcome.consentDenied ? "DENIED_BY_USER" : "FAILURE";
            contents.put(userTurn(toolResultTurn(
                call.toolId, call.action, status, outcome.message)));

            if (outcome.ok) {
                lastFailedKey = null;
            } else {
                lastFailedKey = callKey;
            }
        }

        return new Result(false, false, lastVisible,
            "Tool loop की step सीमा पूरी हुई; अधिक काम के लिए नया request भेजें।",
            toolCalls, outcomes);
    }

    /** Builds a text-only user/system turn (tool results and feedback). */
    static JSONObject userTurn(String text) throws org.json.JSONException {
        return userTurn(text, null);
    }

    /** Builds the first user turn (text plus optional base64 JPEG image). */
    static JSONObject userTurn(String text, String imageBase64) throws org.json.JSONException {
        JSONArray parts = new JSONArray()
            .put(new JSONObject().put("text", text == null ? "" : text));
        if (imageBase64 != null && !imageBase64.isEmpty()) {
            parts.put(new JSONObject().put("inline_data",
                new JSONObject()
                    .put("mime_type", "image/jpeg")
                    .put("data", imageBase64)));
        }
        return new JSONObject().put("role", "user").put("parts", parts);
    }

    static JSONObject modelTurn(String text) throws org.json.JSONException {
        return new JSONObject()
            .put("role", "model")
            .put("parts", new JSONArray().put(new JSONObject()
                .put("text", text == null ? "" : text)));
    }

    /** Formats one verified tool result turn for the Gemini conversation. */
    static String toolResultTurn(String toolId, String action, String status,
                                 String message) {
        String body = message == null ? "" : message.trim();
        if (body.length() > MAX_RESULT_CHARS) {
            body = body.substring(0, MAX_RESULT_CHARS) + "\n…(truncated)";
        }
        return "SYSTEM TOOL RESULT (verified by the DEVI app, not model-generated)\n"
            + "tool: " + toolId + "\n"
            + "action: " + action + "\n"
            + "status: " + status + "\n"
            + "result:\n" + body + "\n\n"
            + "Use this real result to decide the next step. Do not claim anything "
            + "beyond it. If it failed, either fix and retry with different "
            + "arguments or honestly explain the failure. When the task is "
            + "complete, reply to the user with the final outcome and include "
            + "the real project path/location shown in results. Never output a "
            + "tool call inside a sentence; it must be one separate line at the end.";
    }
}
