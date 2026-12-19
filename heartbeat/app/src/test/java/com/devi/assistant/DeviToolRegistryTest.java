package com.devi.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Test;

import java.util.List;

public class DeviToolRegistryTest {

    @Test
    public void missingKeyKeepsGeminiToolsUnavailable() {
        List<DeviToolRegistry.Tool> tools =
            DeviToolRegistry.build(new DeviToolRegistry.Environment());

        DeviToolRegistry.Tool chat = DeviToolRegistry.find(tools, "ai.gemini_chat");
        assertNotNull(chat);
        assertFalse(chat.available);
        assertTrue(chat.status.contains("Unavailable"));

        DeviToolRegistry.Tool tts = DeviToolRegistry.find(tools, "voice.gemini_tts");
        assertNotNull(tts);
        assertFalse(tts.available);
    }

    @Test
    public void savedKeyAndInternetMakesChatAvailable() {
        DeviToolRegistry.Environment env = new DeviToolRegistry.Environment();
        env.geminiKeySaved = true;
        env.internetAvailable = true;

        DeviToolRegistry.Tool chat =
            DeviToolRegistry.find(DeviToolRegistry.build(env), "ai.gemini_chat");
        assertTrue(chat.available);
        assertTrue(chat.connectionReady);
    }

    @Test
    public void permissionGatesCameraAndLocation() {
        DeviToolRegistry.Environment env = new DeviToolRegistry.Environment();

        DeviToolRegistry.Tool scan =
            DeviToolRegistry.find(DeviToolRegistry.build(env), "camera.scan");
        assertFalse(scan.available);
        assertFalse(scan.permissionsGranted);
        assertEquals("android.permission.CAMERA", scan.permissions.get(0));

        env.cameraGranted = true;
        scan = DeviToolRegistry.find(DeviToolRegistry.build(env), "camera.scan");
        assertTrue(scan.available);
    }

    @Test
    public void manualCityMakesWeatherAvailableWithoutLocation() {
        DeviToolRegistry.Environment env = new DeviToolRegistry.Environment();
        env.internetAvailable = true;
        env.manualWeatherCity = true;

        DeviToolRegistry.Tool weather =
            DeviToolRegistry.find(DeviToolRegistry.build(env), "weather.forecast");
        assertTrue(weather.available);
        assertTrue(weather.status.contains("manual city"));
    }

    @Test
    public void unimplementedToolsAreNeverAvailable() {
        DeviToolRegistry.Environment env = new DeviToolRegistry.Environment();
        env.geminiKeySaved = true;
        env.geminiVerified = true;
        env.microphoneGranted = true;
        env.cameraGranted = true;
        env.locationGranted = true;
        env.internetAvailable = true;

        List<DeviToolRegistry.Tool> tools = DeviToolRegistry.build(env);
        for (String id : new String[]{"connector.pc", "connector.github",
                "tool.browser", "tool.website_builder", "tool.apk_builder",
                "file.attachments"}) {
            DeviToolRegistry.Tool tool = DeviToolRegistry.find(tools, id);
            assertNotNull(id, tool);
            assertFalse(id, tool.available);
        }
    }

    @Test
    public void aiContextListsAvailableAndUnavailableSeparately() {
        DeviToolRegistry.Environment env = new DeviToolRegistry.Environment();
        env.geminiKeySaved = true;
        env.internetAvailable = true;

        String context = DeviToolRegistry.aiContext(
            DeviToolRegistry.build(env));

        assertTrue(context.contains("ai.gemini_chat"));
        assertTrue(context.contains("NOT available"));
        assertTrue(context.contains("connector.pc"));
        assertTrue(context.contains(DeviToolRegistry.PROTOCOL_MARKER));
    }

    @Test
    public void jsonContainsEveryRegistryField() throws Exception {
        JSONArray json = DeviToolRegistry.toJson(
            DeviToolRegistry.build(new DeviToolRegistry.Environment()));
        assertTrue(json.length() >= 18);

        org.json.JSONObject first = json.getJSONObject(0);
        for (String key : new String[]{"id", "name", "category", "description",
                "version", "available", "status", "permissions",
                "permissionsGranted", "connection", "connectionReady",
                "actions", "params", "output", "handler", "conditions",
                "consentRequired"}) {
            assertTrue("missing " + key, first.has(key));
        }
    }

    @Test
    public void antiGemEngineToolsFollowLiveBackendState() {
        DeviToolRegistry.Environment env = new DeviToolRegistry.Environment();

        List<DeviToolRegistry.Tool> offline = DeviToolRegistry.build(env);
        for (String id : new String[]{"engine.antigem", "files.workspace",
                "projects.workspace", "terminal.shell"}) {
            DeviToolRegistry.Tool tool = DeviToolRegistry.find(offline, id);
            assertNotNull(id, tool);
            assertFalse(id, tool.available);
        }

        env.antiGemReady = true;
        env.deviceShellAvailable = true;
        List<DeviToolRegistry.Tool> online = DeviToolRegistry.build(env);

        DeviToolRegistry.Tool engine = DeviToolRegistry.find(online, "engine.antigem");
        assertTrue(engine.available);
        assertTrue(engine.actions.contains("status"));

        DeviToolRegistry.Tool files = DeviToolRegistry.find(online, "files.workspace");
        assertTrue(files.available);
        assertTrue(files.actions.contains("read"));
        assertTrue(files.actions.contains("write"));
        assertTrue(files.actions.contains("delete"));
        String fileConditions = files.conditions.toLowerCase();
        assertTrue(fileConditions.contains("confirmation"));
        assertTrue(fileConditions.contains("delete"));
        assertTrue(fileConditions.contains("overwrit"));
        assertFalse(files.consentRequired);

        DeviToolRegistry.Tool projects = DeviToolRegistry.find(online, "projects.workspace");
        assertTrue(projects.available);
        assertTrue(projects.actions.contains("create_project"));

        DeviToolRegistry.Tool shell = DeviToolRegistry.find(online, "terminal.shell");
        assertTrue(shell.available);
        assertTrue(shell.consentRequired);
        assertFalse(shell.params.contains("consent="));
        assertTrue(shell.conditions.toLowerCase().contains("dialog"));

        String context = DeviToolRegistry.aiContext(online);
        assertTrue(context.contains("engine.antigem"));
        assertTrue(context.contains("files.workspace"));
        assertTrue(context.contains("terminal.shell"));
        assertTrue(context.contains("real Android Allow/Deny dialog"));

        // Placeholder connectors stay unavailable until a real backend exists.
        assertFalse(DeviToolRegistry.find(online, "connector.github").available);
        assertFalse(DeviToolRegistry.find(online, "tool.apk_builder").available);
    }

    @Test
    public void parsesToolCallFromAnswer() {
        String answer = "ठीक है, Chat खोल रही हूँ।\n"
            + "DEVI_TOOL_CALL {\"tool\":\"ui.navigation\",\"action\":\"open_page\","
            + "\"params\":{\"page\":\"Chat\"}}";

        DeviToolRegistry.ToolCall call = DeviToolRegistry.parseToolCall(answer);
        assertNotNull(call);
        assertEquals("ui.navigation", call.toolId);
        assertEquals("open_page", call.action);
        assertEquals("Chat", call.params.optString("page"));
    }

    @Test
    public void ignoresMalformedToolCall() {
        assertNull(DeviToolRegistry.parseToolCall("कोई tool नहीं"));
        assertNull(DeviToolRegistry.parseToolCall("DEVI_TOOL_CALL {broken"));
        assertNull(DeviToolRegistry.parseToolCall(
            "DEVI_TOOL_CALL {\"tool\":\"\",\"action\":\"x\"}"));
    }

    @Test
    public void stripToolCallKeepsVisibleTextOnly() {
        String answer = "जवाब की पंक्ति।\n\n"
            + "DEVI_TOOL_CALL {\"tool\":\"ui.navigation\",\"action\":\"open_page\"}";
        String visible = DeviToolRegistry.stripToolCall(answer);
        assertEquals("जवाब की पंक्ति।", visible);
    }
}
