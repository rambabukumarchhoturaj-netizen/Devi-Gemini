package com.devi.assistant;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Central DEVI tool registry.
 *
 * Every entry describes a capability that really exists in this build. The
 * registry never marks a tool available just because it is listed: availability
 * is computed from the live environment (API key, Android permissions,
 * connection state). Tools that are not implemented stay visible as
 * "Unavailable" so the UI and the AI can both tell the truth.
 *
 * The class is deliberately free of Android imports so the availability rules
 * and the AI context text can be unit tested on the JVM.
 */
public final class DeviToolRegistry {

    private DeviToolRegistry() { }

    public static final String PROTOCOL_MARKER = "DEVI_TOOL_CALL";

    /** Live device/account state used to compute tool availability. */
    public static final class Environment {
        public boolean geminiKeySaved;
        public boolean geminiVerified;
        public boolean microphoneGranted;
        public boolean cameraGranted;
        public boolean locationGranted;
        public boolean notificationPermissionGranted;
        public boolean notificationAccess;
        public boolean batteryUnrestricted;
        public boolean wakeWordEnabled;
        public boolean androidTtsAvailable = true;
        public boolean manualWeatherCity;
        public boolean internetAvailable;
        public boolean attachmentUploadSupported;
        public boolean antiGemReady;
        public boolean deviceShellAvailable;
    }

    public static final class Tool {
        public final String id;
        public final String name;
        public final String category;
        public final String description;
        public final String version;
        public final boolean available;
        public final String status;
        public final List<String> permissions;
        public final boolean permissionsGranted;
        public final String connection;
        public final boolean connectionReady;
        public final List<String> actions;
        public final String params;
        public final String output;
        public final String handler;
        public final String conditions;
        public final boolean consentRequired;

        Tool(String id, String name, String category, String description,
             String version, boolean available, String status,
             List<String> permissions, boolean permissionsGranted,
             String connection, boolean connectionReady,
             List<String> actions, String params, String output,
             String handler, String conditions, boolean consentRequired) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.description = description;
            this.version = version;
            this.available = available;
            this.status = status;
            this.permissions = Collections.unmodifiableList(
                new ArrayList<>(permissions));
            this.permissionsGranted = permissionsGranted;
            this.connection = connection;
            this.connectionReady = connectionReady;
            this.actions = Collections.unmodifiableList(
                new ArrayList<>(actions));
            this.params = params;
            this.output = output;
            this.handler = handler;
            this.conditions = conditions;
            this.consentRequired = consentRequired;
        }

        public JSONObject toJson() throws JSONException {
            JSONArray permissionJson = new JSONArray();
            for (String permission : permissions) permissionJson.put(permission);

            JSONArray actionJson = new JSONArray();
            for (String action : actions) actionJson.put(action);

            return new JSONObject()
                .put("id", id)
                .put("name", name)
                .put("category", category)
                .put("description", description)
                .put("version", version)
                .put("available", available)
                .put("status", status)
                .put("permissions", permissionJson)
                .put("permissionsGranted", permissionsGranted)
                .put("connection", connection)
                .put("connectionReady", connectionReady)
                .put("actions", actionJson)
                .put("params", params)
                .put("output", output)
                .put("handler", handler)
                .put("conditions", conditions)
                .put("consentRequired", consentRequired);
        }
    }

    public static JSONArray toJson(List<Tool> tools) {
        JSONArray array = new JSONArray();
        for (Tool tool : tools) {
            try {
                array.put(tool.toJson());
            } catch (JSONException ignored) { }
        }
        return array;
    }

    public static Tool find(List<Tool> tools, String id) {
        if (id == null) return null;
        for (Tool tool : tools) {
            if (tool.id.equals(id)) return tool;
        }
        return null;
    }

    /** Builds the full registry for the current device state. */
    public static List<Tool> build(Environment env) {
        Environment state = env == null ? new Environment() : env;
        List<Tool> tools = new ArrayList<>();

        String geminiStatus = state.geminiKeySaved
            ? (state.geminiVerified ? "Available · verified" : "Available · key saved")
            : "Unavailable · Gemini API key missing";

        tools.add(tool(
            "ai.gemini_chat", "Gemini Chat", "AI",
            "Gemini text model से बातचीत; DEVI chat का मुख्य जवाब इंजन।",
            state.geminiKeySaved, geminiStatus,
            Collections.emptyList(), true,
            "Gemini API", state.geminiKeySaved && state.internetAvailable,
            list(), "question (text)",
            "text answer", "DeviGeminiClient.generate",
            "Gemini API key + internet", false));

        tools.add(tool(
            "ai.model_catalog", "Gemini Model Catalog", "AI",
            "API key के लिए उपलब्ध text models की सूची और चयन।",
            state.geminiKeySaved, geminiStatus,
            Collections.emptyList(), true,
            "Gemini API", state.geminiKeySaved && state.internetAvailable,
            list("list_models", "select_model"), "model (id)",
            "model list", "MainActivity#refreshGeminiModels",
            "Gemini API key + internet", false));

        tools.add(tool(
            "voice.gemini_tts", "Gemini Natural Voice", "Voice",
            "Gemini TTS से चुनी हुई आवाज़ में जवाब सुनाना।",
            state.geminiKeySaved, geminiStatus,
            Collections.emptyList(), true,
            "Gemini TTS", state.geminiKeySaved && state.internetAvailable,
            list("speak", "preview", "pause", "resume", "stop"),
            "text, voice (id)",
            "audio playback", "MainActivity#speakAnswer",
            "Gemini API key + internet", false));

        tools.add(tool(
            "voice.android_tts", "Android Text-to-Speech", "Voice",
            "डिवाइस का स्थानीय TTS; केवल explicit fallback के रूप में।",
            state.androidTtsAvailable,
            state.androidTtsAvailable
                ? "Available · fallback only"
                : "Unavailable · device TTS missing",
            Collections.emptyList(), true,
            "Device TTS engine", state.androidTtsAvailable,
            list("speak", "stop"), "text",
            "audio playback", "MainActivity#initSpeechAndTts",
            "Android TTS fallback setting ON", false));

        tools.add(tool(
            "voice.live", "Live Voice", "Voice",
            "Mic से सुनकर Gemini जवाब और voice playback का live loop।",
            state.microphoneGranted,
            state.microphoneGranted
                ? "Available · microphone granted"
                : "Unavailable · microphone permission missing",
            list("android.permission.RECORD_AUDIO"), state.microphoneGranted,
            "Device microphone + Gemini", state.microphoneGranted && state.internetAvailable,
            list("start_live", "stop_live"), "none",
            "spoken conversation", "MainActivity#toggleVoiceLive",
            "Mic permission + Gemini API key", true));

        tools.add(tool(
            "camera.scan", "Camera Scan", "Camera",
            "कैमरा preview, frame capture और scan overlay।",
            state.cameraGranted,
            state.cameraGranted
                ? "Available · camera granted"
                : "Unavailable · camera permission missing",
            list("android.permission.CAMERA"), state.cameraGranted,
            "Device camera", state.cameraGranted,
            list("open_scanner"), "none",
            "camera preview", "WebView#deviScanVideo",
            "Camera permission; capture हमेशा user tap से", false));

        tools.add(tool(
            "location.device", "Device Location", "Location",
            "अनुमानित डिवाइस लोकेशन (लगभग 100m rounding) मौसम और आसपास के जवाबों के लिए।",
            state.locationGranted,
            state.locationGranted
                ? "Available · location granted"
                : "Unavailable · location permission missing",
            list("android.permission.ACCESS_FINE_LOCATION",
                 "android.permission.ACCESS_COARSE_LOCATION"),
            state.locationGranted,
            "GPS / network provider", state.locationGranted,
            list("get_approximate_location"), "none",
            "latitude, longitude", "MainActivity#locationContextForQuestion",
            "Location permission", true));

        boolean weatherReady = state.locationGranted || state.manualWeatherCity;
        tools.add(tool(
            "weather.forecast", "Weather Forecast", "Weather",
            "Open-Meteo से current, hourly और 7-day मौसम।",
            weatherReady,
            weatherReady
                ? "Available · " + (state.manualWeatherCity
                    ? "manual city" : "device location")
                : "Unavailable · location या manual city जरूरी",
            list("android.permission.ACCESS_FINE_LOCATION"),
            state.locationGranted || state.manualWeatherCity,
            "Open-Meteo API", state.internetAvailable,
            list("open_weather"), "none",
            "current, hourly, daily forecast", "WebView#DEVI_LOAD_WEATHER",
            "Internet + (location या manual city)", false));

        tools.add(tool(
            "memory.local", "Local Memory", "Memory",
            "Mind memories और chat history इस डिवाइस पर सेव।",
            true, "Available · local storage",
            Collections.emptyList(), true,
            "On-device storage", true,
            list("save_memory", "list_memory", "clear_chat_history", "open_mind"),
            "text", "saved memory entries", "DeviMemoryDatabase",
            "Local storage space", false));

        tools.add(tool(
            "ui.navigation", "App Navigation", "UI",
            "DEVI के अंदरूनी pages खोलना।",
            true, "Available · in-app pages",
            Collections.emptyList(), true,
            "In-app WebView", true,
            list("open_page"), "page (Chat|Voice|Scan|Mind|Live|Weather|Settings)",
            "page opened", "WebView#openPage",
            "None", false));

        tools.add(tool(
            "calendar.local", "Local Calendar", "UI",
            "महीना/साल navigation वाला local calendar।",
            true, "Available · local calendar",
            Collections.emptyList(), true,
            "In-app WebView", true,
            list("open_calendar"), "none",
            "calendar view", "WebView#deviCalendarModal",
            "None", false));

        tools.add(tool(
            "notifications.access", "Notification Access", "Notifications",
            "Notification permission और listener access की स्थिति।",
            state.notificationPermissionGranted,
            state.notificationPermissionGranted
                ? (state.notificationAccess
                    ? "Available · listener access granted"
                    : "Available · permission granted, listener access pending")
                : "Unavailable · notification permission missing",
            list("android.permission.POST_NOTIFICATIONS"),
            state.notificationPermissionGranted,
            "Android notification service", state.notificationAccess,
            list("status", "open_settings"), "none",
            "permission/access status", "MainActivity#openNotificationSettings",
            "Android 13+ notification permission", false));

        tools.add(tool(
            "wakeword.hindi", "Hindi Wake Word", "Voice",
            "Offline Vosk Hindi model से wake word सुनना।",
            state.microphoneGranted && state.wakeWordEnabled,
            state.wakeWordEnabled
                ? "Available · wake word service enabled"
                : "Unavailable · wake word service बंद है",
            list("android.permission.RECORD_AUDIO"), state.microphoneGranted,
            "Vosk offline model", state.microphoneGranted,
            list("status"), "none",
            "wake word events", "DeviWakeWordService",
            "Mic permission + downloaded Hindi model + service ON", false));

        tools.add(tool(
            "battery.optimization", "Battery Optimization", "Battery",
            "Background service के लिए battery optimization exemption की स्थिति।",
            true, state.batteryUnrestricted
                ? "Available · unrestricted"
                : "Available · exemption pending",
            Collections.emptyList(), true,
            "Android power manager", true,
            list("status", "request_exemption"), "none",
            "optimization status", "MainActivity#requestBatteryExemption",
            "User system dialog", false));

        tools.add(tool(
            "engine.antigem", "AntiGem Execution Engine", "Engine",
            "ऐप के अंदर चलने वाला असली AntiGem Go bridge (workspace files, project scaffolding)।",
            state.antiGemReady,
            state.antiGemReady
                ? "Available · engine running"
                : "Unavailable · engine starting/failed",
            Collections.emptyList(), state.antiGemReady,
            "AntiGem bridge · 127.0.0.1 (token-protected)", state.antiGemReady,
            list("status"), "none",
            "engine status / workspace path", "AntiGemEngine#statusText",
            "App-private engine binary; localhost only", false));

        tools.add(tool(
            "files.workspace", "Workspace Files", "Files",
            "ऐप workspace में फाइलें पढ़ना, लिखना, बनाना, rename/delete, search और folder list करना।",
            state.antiGemReady,
            state.antiGemReady
                ? "Available · workspace sandbox ready"
                : "Unavailable · AntiGem engine not running",
            Collections.emptyList(), state.antiGemReady,
            "AntiGem bridge file API", state.antiGemReady,
            list("list", "read", "write", "create", "delete", "rename", "patch", "search"),
            "path (workspace-relative), content, newPath, startLine/endLine/replacement, query",
            "file contents / operation result", "AntiGemEngine#file*",
            "Engine running; paths restricted to app workspace; real Android Allow/Deny confirmation required for delete, rename, patch and overwriting existing files", false));

        tools.add(tool(
            "projects.workspace", "Project Scaffolding", "Tool",
            "AntiGem bridge से web/python/node/kotlin/cpp/blank project बनाना और list करना।",
            state.antiGemReady,
            state.antiGemReady
                ? "Available · project templates ready"
                : "Unavailable · AntiGem engine not running",
            Collections.emptyList(), state.antiGemReady,
            "AntiGem bridge project API", state.antiGemReady,
            list("list_projects", "create_project"),
            "name, template (web|python|node|kotlin|cpp|blank)",
            "project path and created files", "AntiGemEngine#project*",
            "Engine running; project बनता है workspace के अंदर", false));

        tools.add(tool(
            "terminal.shell", "Device Shell", "Terminal",
            "ऐप sandbox में /system/bin/sh से असली command चलाना (Toybox shell; आउटपुट + exit code)।",
            state.deviceShellAvailable,
            state.deviceShellAvailable
                ? "Available · /system/bin/sh ready"
                : "Unavailable · /system/bin/sh missing",
            Collections.emptyList(), state.deviceShellAvailable,
            "Android system shell (/system/bin/sh)", state.deviceShellAvailable,
            list("run_command"),
            "command, timeoutMs (max 60000); real user confirmation dialog",
            "exit code + stdout/stderr", "AntiGemEngine#shellRun",
            "Android Allow/Deny dialog required before each command; app sandbox permissions",
            true));

        tools.add(tool(
            "connector.pc", "PC / Computer Connection", "Connector",
            "कंप्यूटर से कनेक्ट होकर remote actions चलाना।",
            false, "Unavailable · not implemented",
            Collections.emptyList(), false,
            "None", false,
            list(), "none", "none", "None",
            "अभी कोई PC transport नहीं है", false));

        tools.add(tool(
            "connector.github", "GitHub Integration", "Connector",
            "GitHub repos/branches/issues पर काम करना।",
            false, "Unavailable · not implemented",
            Collections.emptyList(), false,
            "None", false,
            list(), "none", "none", "None",
            "कोई GitHub client integrate नहीं है", false));

        tools.add(tool(
            "tool.browser", "In-app Browser", "Tool",
            "ऐप के अंदर वेबसाइट खोलना और पढ़ना।",
            false, "Unavailable · external links blocked",
            Collections.emptyList(), false,
            "None", false,
            list(), "none", "none", "None",
            "WebView बाहरी links block करता है", false));

        tools.add(tool(
            "tool.website_builder", "Website Builder", "Tool",
            "Website project बनाना, preview और build करना।",
            false, "Unavailable · not implemented",
            Collections.emptyList(), false,
            "None", false,
            list(), "none", "none", "None",
            "अभी कोई builder engine नहीं है", false));

        tools.add(tool(
            "tool.apk_builder", "APK Builder", "Tool",
            "डिवाइस पर Android package build करना।",
            false, "Unavailable · not implemented",
            Collections.emptyList(), false,
            "None", false,
            list(), "none", "none", "None",
            "कोई on-device build toolchain नहीं है", false));

        tools.add(tool(
            "file.attachments", "Chat Attachments", "Files",
            "फोटो/फाइल चुनकर chat में भेजना।",
            state.attachmentUploadSupported,
            state.attachmentUploadSupported
                ? "Available · upload supported"
                : "Unavailable · picker only, upload pending",
            Collections.emptyList(), false,
            "Gemini file upload", false,
            list(), "none", "none", "WebView#attachments",
            "Gemini upload अभी जुड़ा नहीं है", false));

        return tools;
    }

    /**
     * Compact, honest capability block for the Gemini system prompt. Only
     * available tools are described as usable; unavailable ones are listed so
     * the model never invents them.
     */
    public static String aiContext(List<Tool> tools) {
        StringBuilder text = new StringBuilder();
        text.append("DEVI TOOL REGISTRY (this build, live device state).\n");
        text.append("Registered tools you MAY use:\n");

        int index = 1;
        for (Tool tool : tools) {
            if (!tool.available) continue;
            text.append(index++).append(". ").append(tool.id)
                .append(" — ").append(tool.name)
                .append(" [").append(tool.status).append("]\n")
                .append("   what: ").append(tool.description).append("\n")
                .append("   actions: ").append(join(tool.actions)).append("\n")
                .append("   params: ").append(tool.params).append("\n")
                .append("   output: ").append(tool.output).append("\n")
                .append("   conditions: ").append(tool.conditions).append("\n");
        }
        if (index == 1) {
            text.append("(none right now)\n");
        }

        text.append("\nTools that are NOT available in this build — never claim they work:\n");
        boolean anyUnavailable = false;
        for (Tool tool : tools) {
            if (tool.available) continue;
            anyUnavailable = true;
            text.append("- ").append(tool.id).append(" — ").append(tool.name)
                .append(" (").append(tool.status).append(")\n");
        }
        if (!anyUnavailable) text.append("(none)\n");

        text.append("\nTOOL CALL PROTOCOL:\n")
            .append("If the user explicitly asks for an action that an available tool supports, ")
            .append("you may request it by adding exactly ONE line at the very end of your reply:\n")
            .append(PROTOCOL_MARKER)
            .append(" {\"tool\":\"<tool id>\",\"action\":\"<action>\",\"params\":{}}\n")
            .append("Rules: use only available tool ids and listed actions; never invent tools, ")
            .append("actions or parameters; never send a consent flag — the app asks the user ")
            .append("with a real Android Allow/Deny dialog for sensitive actions and then ")
            .append("shows the real result. Do not claim the action already happened. If a tool is ")
            .append("unavailable, say so and offer the manual step instead.\n");

        return text.toString();
    }

    /** Parsed tool request coming from the model. */
    public static final class ToolCall {
        public final String toolId;
        public final String action;
        public final JSONObject params;
        public final String raw;

        ToolCall(String toolId, String action, JSONObject params, String raw) {
            this.toolId = toolId;
            this.action = action;
            this.params = params == null ? new JSONObject() : params;
            this.raw = raw;
        }
    }

    /**
     * Extracts the first tool call from an answer. Returns null when the answer
     * has no call or the call is malformed.
     */
    public static ToolCall parseToolCall(String answer) {
        if (answer == null) return null;
        int marker = answer.indexOf(PROTOCOL_MARKER);
        if (marker < 0) return null;

        int start = answer.indexOf('{', marker + PROTOCOL_MARKER.length());
        if (start < 0) return null;

        int end = matchingBrace(answer, start);
        if (end < 0) return null;

        String json = answer.substring(start, end + 1);
        try {
            JSONObject object = new JSONObject(json);
            String toolId = object.optString("tool", "").trim();
            String action = object.optString("action", "").trim();
            if (toolId.isEmpty() || action.isEmpty()) return null;
            JSONObject params = object.optJSONObject("params");
            return new ToolCall(toolId, action, params,
                answer.substring(marker, end + 1));
        } catch (Exception error) {
            return null;
        }
    }

    /** Removes the tool-call line so the user never sees protocol JSON. */
    public static String stripToolCall(String answer) {
        if (answer == null) return "";
        int marker = answer.indexOf(PROTOCOL_MARKER);
        if (marker < 0) return answer.trim();
        int start = answer.indexOf('{', marker + PROTOCOL_MARKER.length());
        int end = start < 0 ? -1 : matchingBrace(answer, start);
        String cut = end < 0
            ? answer.substring(0, marker)
            : answer.substring(0, marker) + answer.substring(end + 1);
        return cut.replaceAll("[ \\t]+\\n", "\n")
            .replaceAll("\\n{3,}", "\n\n")
            .trim();
    }

    private static int matchingBrace(String text, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static String join(List<String> values) {
        if (values.isEmpty()) return "(none)";
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) text.append(", ");
            text.append(values.get(i));
        }
        return text.toString();
    }

    private static List<String> list(String... values) {
        List<String> items = new ArrayList<>();
        Collections.addAll(items, values);
        return items;
    }

    private static Tool tool(String id, String name, String category,
                             String description, boolean available,
                             String status, List<String> permissions,
                             boolean permissionsGranted, String connection,
                             boolean connectionReady, List<String> actions,
                             String params, String output, String handler,
                             String conditions, boolean consentRequired) {
        return new Tool(id, name, category, description, "1.0", available,
            status, permissions, permissionsGranted, connection,
            connectionReady, actions, params, output, handler, conditions,
            consentRequired);
    }
}
