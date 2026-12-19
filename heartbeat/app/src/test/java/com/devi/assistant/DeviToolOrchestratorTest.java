package com.devi.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class DeviToolOrchestratorTest {

    private static String toolCall(String tool, String action, JSONObject params) throws Exception {
        return "DEVI_TOOL_CALL "
            + new JSONObject()
                .put("tool", tool)
                .put("action", action)
                .put("params", params)
            .toString();
    }

    private static String lastUserText(JSONArray contents) throws Exception {
        JSONObject turn = contents.getJSONObject(contents.length() - 1);
        assertEquals("user", turn.getString("role"));
        return turn.getJSONArray("parts").getJSONObject(0).getString("text");
    }

    @Test
    public void toolResultIsSentBackIntoGeminiConversation() throws Exception {
        final List<JSONArray> seen = new ArrayList<>();
        final AtomicInteger runs = new AtomicInteger();
        String[] script = {
            "वेबसाइट project बना रही हूँ।\n" + toolCall(
                "projects.workspace", "create_project",
                new JSONObject().put("name", "site").put("template", "web")),
            "Project बन गया: antigem/workspace/site — files ready."
        };
        DeviToolOrchestrator.Brain brain = (system, contents) -> {
            seen.add(new JSONArray(contents.toString()));
            return script[seen.size() - 1];
        };
        DeviToolOrchestrator.ToolRunner runner = (tool, action, params) -> {
            runs.incrementAndGet();
            return DeviToolOrchestrator.ToolOutcome.ok(
                "सफल: project बन गया: " + params.optString("name")
                    + " → antigem/workspace/" + params.optString("name"));
        };

        DeviToolOrchestrator.Result result =
            new DeviToolOrchestrator().run("system", "website बनाओ", null,
                brain, runner);

        assertTrue(result.ok);
        assertFalse(result.cancelled);
        assertEquals(1, result.toolCalls);
        assertEquals(1, runs.get());
        assertEquals("Project बन गया: antigem/workspace/site — files ready.",
            result.answer);
        assertEquals(2, seen.size());
        assertEquals(1, seen.get(0).length());
        assertEquals(3, seen.get(1).length());
        try {
            String feedback = lastUserText(seen.get(1));
            assertTrue(feedback.contains("SYSTEM TOOL RESULT"));
            assertTrue(feedback.contains("projects.workspace"));
            assertTrue(feedback.contains("status: SUCCESS"));
            assertTrue(feedback.contains("antigem/workspace/site"));
        } catch (Exception error) {
            throw new AssertionError(error);
        }
        // Protocol line never leaks into the final answer.
        assertFalse(result.answer.contains(DeviToolRegistry.PROTOCOL_MARKER));
    }

    @Test
    public void websiteProjectFlowRunsMultipleRealStepsInOrder() throws Exception {
        final List<String> executed = new ArrayList<>();
        final List<String> thirdConversation = new ArrayList<>();
        String[] script = {
            "Project बनाना शुरू कर रही हूँ।\n" + toolCall(
                "projects.workspace", "create_project",
                new JSONObject().put("name", "myweb").put("template", "web")),
            "अब index.html लिख रही हूँ।\n" + toolCall(
                "files.workspace", "write",
                new JSONObject().put("path", "myweb/index.html")
                    .put("content", "<h1>DEVI</h1>")),
            "वेबसाइट तैयार है: /antigem/workspace/myweb/index.html"
        };
        final AtomicInteger call = new AtomicInteger();
        DeviToolOrchestrator.Brain brain = (system, contents) -> {
            int n = call.getAndIncrement();
            if (n == 2) {
                for (int i = 0; i < contents.length(); i++) {
                    thirdConversation.add(contents.get(i).toString());
                }
            }
            return script[n];
        };
        DeviToolOrchestrator.ToolRunner runner = (tool, action, params) -> {
            executed.add(tool + ":" + action);
            if (tool.equals("projects.workspace")) {
                return DeviToolOrchestrator.ToolOutcome.ok("सफल: project बन गया");
            }
            return DeviToolOrchestrator.ToolOutcome.ok("सफल: फाइल सेव हो गई");
        };

        DeviToolOrchestrator.Result result =
            new DeviToolOrchestrator().run("system", "DEVI, मेरे लिए एक वेबसाइट बनाओ।",
                null, brain, runner);

        assertTrue(result.ok);
        assertEquals(2, result.toolCalls);
        assertEquals(2, result.outcomes.size());
        assertTrue(result.outcomes.get(0).ok);
        assertTrue(result.outcomes.get(1).ok);
        assertEquals(java.util.Arrays.asList(
            "projects.workspace:create_project",
            "files.workspace:write"), executed);
        assertTrue(result.answer.contains("myweb/index.html"));
        // Final call sees both real results (user, model, result, model, result).
        assertEquals(5, thirdConversation.size());
        assertTrue(thirdConversation.get(2).contains("project बन गया"));
        assertTrue(thirdConversation.get(4).contains("फाइल सेव हो गई"));
    }

    @Test
    public void failedToolResultAllowsGeminiToRecoverWithNextStep() throws Exception {
        final List<String> seenByBrain = new ArrayList<>();
        final AtomicInteger runs = new AtomicInteger();
        String[] script = {
            "पहले project बनाती हूँ।\n" + toolCall(
                "projects.workspace", "create_project",
                new JSONObject().put("name", "bad/name").put("template", "web")),
            "नाम गलत था; सुधारकर बना रही हूँ।\n" + toolCall(
                "projects.workspace", "create_project",
                new JSONObject().put("name", "good-name").put("template", "web")),
            "सुधार के बाद project बन गया: good-name"
        };
        final AtomicInteger call = new AtomicInteger();
        DeviToolOrchestrator.Brain brain = (system, contents) -> {
            int n = call.getAndIncrement();
            ArraysHelper.addTurns(seenByBrain, contents);
            return script[n];
        };
        DeviToolOrchestrator.ToolRunner runner = (tool, action, params) -> {
            int n = runs.getAndIncrement();
            if (n == 0) {
                return DeviToolOrchestrator.ToolOutcome.fail(
                    "असफल: project name में path नहीं हो सकता");
            }
            return DeviToolOrchestrator.ToolOutcome.ok("सफल: project बन गया: good-name");
        };

        DeviToolOrchestrator.Result result =
            new DeviToolOrchestrator().run("system", "website बनाओ", null,
                brain, runner);

        assertTrue(result.ok);
        assertEquals(2, result.toolCalls);
        assertEquals(2, runs.get());
        assertFalse(result.outcomes.get(0).ok);
        assertTrue(result.outcomes.get(1).ok);
        assertTrue(result.answer.contains("good-name"));
        String transcript = String.join("\n", seenByBrain);
        assertTrue(transcript.contains("status: FAILURE"));
        assertTrue(transcript.contains("path नहीं हो सकता"));
    }

    @Test
    public void identicalFailingCallIsNotExecutedTwice() throws Exception {
        final AtomicInteger runs = new AtomicInteger();
        final AtomicInteger brainCalls = new AtomicInteger();
        DeviToolOrchestrator.Brain brain = (system, contents) -> {
            brainCalls.incrementAndGet();
            return "कोशिश कर रही हूँ।\n" + toolCall(
                "files.workspace", "read",
                new JSONObject().put("path", "missing.txt"));
        };
        DeviToolOrchestrator.ToolRunner runner = (tool, action, params) -> {
            runs.incrementAndGet();
            return DeviToolOrchestrator.ToolOutcome.fail("असफल: फाइल नहीं मिली");
        };

        DeviToolOrchestrator.Result result =
            new DeviToolOrchestrator().run("system", "file पढ़ो", null,
                brain, runner);

        assertFalse(result.ok);
        assertEquals(1, runs.get());
        assertEquals(1, result.toolCalls);
        assertTrue(brainCalls.get() >= 2);
        assertTrue(brainCalls.get() <= DeviToolOrchestrator.MAX_BRAIN_CALLS);
        assertTrue(result.error.contains("सीमा"));
        assertEquals("कोशिश कर रही हूँ।", result.answer);
    }

    @Test
    public void maxToolCallsCapsExecutionAndReturnsNotice() throws Exception {
        final AtomicInteger runs = new AtomicInteger();
        final AtomicInteger brainCalls = new AtomicInteger();
        DeviToolOrchestrator.Brain brain = (system, contents) -> {
            int n = brainCalls.incrementAndGet();
            return "Step " + n + " चल रहा है।\n" + toolCall(
                "files.workspace", "write",
                new JSONObject().put("path", "f" + n + ".txt")
                    .put("content", "x"));
        };
        DeviToolOrchestrator.ToolRunner runner = (tool, action, params) -> {
            runs.incrementAndGet();
            return DeviToolOrchestrator.ToolOutcome.ok("सफल: फाइल सेव हो गई");
        };

        DeviToolOrchestrator.Result result =
            new DeviToolOrchestrator().run("system", "बहुत सारे files बनाओ", null,
                brain, runner);

        assertTrue(result.ok);
        assertEquals(DeviToolOrchestrator.MAX_TOOL_CALLS, runs.get());
        assertEquals(DeviToolOrchestrator.MAX_TOOL_CALLS, result.toolCalls);
        assertTrue(result.answer.contains("Tool step limit"));
    }

    @Test
    public void cancellationStopsLoopAndFurtherToolExecution() throws Exception {
        final DeviToolOrchestrator.CancellationSignal cancel =
            new DeviToolOrchestrator.CancellationSignal();
        final AtomicInteger runs = new AtomicInteger();
        final AtomicInteger brainCalls = new AtomicInteger();
        DeviToolOrchestrator.Brain brain = (system, contents) -> {
            brainCalls.incrementAndGet();
            return "चल रहा हूँ।\n" + toolCall(
                "terminal.shell", "run_command",
                new JSONObject().put("command", "echo ok"));
        };
        DeviToolOrchestrator.ToolRunner runner = (tool, action, params) -> {
            runs.incrementAndGet();
            cancel.cancel();
            return DeviToolOrchestrator.ToolOutcome.cancelled("अनुरोध रद्द किया गया।");
        };

        DeviToolOrchestrator.Result result =
            new DeviToolOrchestrator().run("system", "command चलाओ", null,
                brain, runner, DeviToolOrchestrator.NO_LISTENER, cancel,
                DeviToolOrchestrator.DEFAULT_DEADLINE_MS);

        assertFalse(result.ok);
        assertTrue(result.cancelled);
        assertEquals(1, runs.get());
        assertEquals(1, brainCalls.get());
        assertEquals(1, result.toolCalls);
    }

    @Test
    public void malformedToolCallIsFedBackInsteadOfShown() throws Exception {
        final AtomicInteger call = new AtomicInteger();
        final List<String> feedback = new ArrayList<>();
        DeviToolOrchestrator.Brain brain = (system, contents) -> {
            int n = call.getAndIncrement();
            if (n == 0) return "ठीक है।\nDEVI_TOOL_CALL {broken";
            try {
                feedback.add(lastUserText(contents));
            } catch (Exception error) {
                throw new RuntimeException(error);
            }
            return "माफ़ कीजिए, tool request गलत थी; बिना tool के जवाब: तैयार है।";
        };

        DeviToolOrchestrator.Result result =
            new DeviToolOrchestrator().run("system", "कुछ करो", null, brain,
                (tool, action, params) -> {
                    throw new AssertionError("malformed call must not execute");
                });

        assertTrue(result.ok);
        assertEquals(0, result.toolCalls);
        assertEquals("माफ़ कीजिए, tool request गलत थी; बिना tool के जवाब: तैयार है।",
            result.answer);
        assertFalse(result.answer.contains(DeviToolRegistry.PROTOCOL_MARKER));
        assertTrue(feedback.get(0).contains("malformed"));
    }

    @Test
    public void alreadyCancelledSignalStopsBeforeCallingBrain() throws Exception {
        final AtomicInteger brainCalls = new AtomicInteger();
        DeviToolOrchestrator.CancellationSignal cancel =
            new DeviToolOrchestrator.CancellationSignal();
        cancel.cancel();
        DeviToolOrchestrator.Result result =
            new DeviToolOrchestrator().run("system", "काम करो", null,
                (system, contents) -> {
                    brainCalls.incrementAndGet();
                    return "late";
                },
                (tool, action, params) ->
                    DeviToolOrchestrator.ToolOutcome.ok("ok"),
                DeviToolOrchestrator.NO_LISTENER,
                cancel, DeviToolOrchestrator.DEFAULT_DEADLINE_MS);
        assertFalse(result.ok);
        assertTrue(result.cancelled);
        assertEquals(0, brainCalls.get());
        assertEquals(0, result.toolCalls);
    }

    @Test
    public void toolMessageMappingRecognisesSuccessFailureAndConsentDenial() throws Exception {
        assertTrue(DeviToolOrchestrator.ToolOutcome
            .fromToolMessage("सफल: file सेव हुई").ok);
        DeviToolOrchestrator.ToolOutcome failed = DeviToolOrchestrator.ToolOutcome
            .fromToolMessage("असफल: path गायब");
        assertFalse(failed.ok);
        assertFalse(failed.consentDenied);
        DeviToolOrchestrator.ToolOutcome consent = DeviToolOrchestrator.ToolOutcome
            .fromToolMessage(
                "असफल: user ने shell command की अनुमति नहीं दी (या consent dialog timeout हो गया)");
        assertFalse(consent.ok);
        assertTrue(consent.consentDenied);
        assertTrue(DeviToolOrchestrator.ToolOutcome
            .fromToolMessage("CONSENT_REQUIRED: permission चाहिए").consentDenied);
    }

    static final class ArraysHelper {
        static void addTurns(List<String> out, JSONArray contents) {
            try {
                for (int i = 0; i < contents.length(); i++) {
                    out.add(contents.get(i).toString());
                }
            } catch (Exception error) {
                throw new RuntimeException(error);
            }
        }
    }
}
