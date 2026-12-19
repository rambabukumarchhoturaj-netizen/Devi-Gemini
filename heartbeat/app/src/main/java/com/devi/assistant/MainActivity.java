package com.devi.assistant;

import android.Manifest;
import android.app.Dialog;
import android.app.AlertDialog;
import android.graphics.drawable.BitmapDrawable;
import android.content.ClipData;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.RecognitionListener;
import android.speech.tts.TextToSpeech;
import android.media.MediaPlayer;
import android.util.Base64;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;
import android.webkit.WebView;
import android.webkit.WebSettings;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.JavascriptInterface;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends ComponentActivity {
    private static final int REQ_AUDIO_PERMISSION = 103;
    private static final int REQ_WAKE_WORD_PERMISSION = 106;
    private static final int REQ_LOCATION = 109;
    private static final int REQ_APP_PERMISSION = 110;
    private EditText questionInput;
    private TextView status;
    private DeviThemePalette themePalette;
    private DeviSecretStore secretStore;
    private DeviGeminiClient providerManager;
    private final ExecutorService connectionTestExecutor =
        Executors.newCachedThreadPool();
    private final AtomicBoolean geminiTestRunning = new AtomicBoolean(false);
    private final AtomicInteger geminiTestToken = new AtomicInteger(0);
    private volatile String geminiTestPhase = "";
    private volatile boolean geminiTestFailed = false;
    private volatile long geminiTestDurationMs = 0L;

    private FrameLayout pageHost;
    private LinearLayout heartbeatPage;
    private WebView heartbeatWebView;
    private TextView voiceAssistantStatus;
    private Button voiceAssistantToggle;
    private TextView geminiChatStatus, geminiVoiceStatus;
    private final java.util.concurrent.atomic.AtomicInteger heartbeatChatRequestIds =
        new java.util.concurrent.atomic.AtomicInteger(7000);
    private volatile String pendingLocationQuestion;
    private volatile boolean geminiConnectionVerified = false;
    private final java.util.Set<AlertDialog> pendingConsentDialogs =
        java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private final java.util.concurrent.atomic.AtomicReference<
        DeviToolOrchestrator.CancellationSignal> activeRequestCancel =
        new java.util.concurrent.atomic.AtomicReference<>();
    private volatile java.util.List<GeminiModelCatalog.Model> discoveredTextModels;
    private volatile java.util.List<GeminiVoiceCatalog.Voice> discoveredVoices;
    private volatile boolean geminiTtsVerified = false;
    private volatile boolean localModelVerified = false;
    private volatile boolean localModelTestRunning = false;
    private volatile String localModelTestError = "";
    private volatile long localModelTestDurationMs = 0L;
    private volatile java.util.List<String> discoveredLocalModels =
        java.util.Collections.emptyList();
    private MediaPlayer geminiAnswerPlayer;
    private File geminiAnswerFile;
    private final java.util.ArrayList<File> geminiAnswerFiles =
        new java.util.ArrayList<>();
    private int geminiAnswerIndex = 0;
    private boolean geminiAnswerPaused = false;
    private int geminiAnswerGeneration = 0;
    private boolean geminiAnswerGenerating = false;
    private String lastGeminiSpeechText = "";
    private int lastGeminiSpeechSession = -1;

    private final java.util.HashMap<View, float[]> normalActionPositions =
        new java.util.HashMap<>();
    private ImageView photoPreview;
    private Bitmap selectedImage;
    private MediaPlayer voicePreviewPlayer;
    private File voicePreviewFile;
    private volatile int voicePreviewToken = 0;
    private SpeechRecognizer speechRecognizer;
    private boolean voiceLive = false;
    private boolean ttsReady = false;
    private TextToSpeech tts;
    private int voiceRetryCount = 0;
    private int voiceSessionId = 0;
    private int voiceAttemptId = 0;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService apiCheckExecutor = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private Button wakeWordToggleButton;
    private TextView wakeWordStatus;
    private final ExecutorService wakeWordSetupExecutor =
        Executors.newSingleThreadExecutor();
    private DeviMemoryDatabase memoryDb;
    private String currentConversationId;
    private DeviCentralMind centralMind;
    private DeviVoiceMind voiceMind;
    private DeviDailyLifeManager dailyLifeManager;
    private DeviLocalModelClient localModelClient;
    private DeviLocalMindClient localMindClient;
    private AntiGemEngine antiGemEngine;
    private final DeviToolOrchestrator toolOrchestrator = new DeviToolOrchestrator();
    private final ThreadLocal<DeviToolOrchestrator.CancellationSignal> currentToolCancel =
        new ThreadLocal<>();
    private android.widget.CheckBox localModelCheckBox;
    private int bg = Color.rgb(245, 243, 251);
    private int panel = Color.WHITE;
    private int purple = Color.rgb(111, 96, 176);
    private int blue = Color.rgb(82, 126, 190);

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // MainActivity must stay exported for the launcher, but arbitrary
        // explicit intents from other apps must not open the assistant.
        Intent launchIntent = getIntent();
        boolean fromLauncher = launchIntent != null
            && Intent.ACTION_MAIN.equals(launchIntent.getAction())
            && launchIntent.getCategories() != null
            && launchIntent.getCategories().contains(Intent.CATEGORY_LAUNCHER);
        if (!fromLauncher) {
            finish();
            return;
        }
        prefs = getSharedPreferences("devi_settings", MODE_PRIVATE);
        themePalette = new DeviThemePalette(prefs.getString("devi_theme", DeviThemePalette.MAYA));
        bg = themePalette.background(); panel = themePalette.panel();
        purple = themePalette.accent(); blue = themePalette.blue();
        secretStore = new DeviSecretStore(this);
        providerManager = new DeviGeminiClient();
        memoryDb = new DeviMemoryDatabase(this);
        currentConversationId = prefs.getString("active_conversation_id", "");
        if (currentConversationId.isEmpty()) {
            currentConversationId = memoryDb.getChatCount() > 0
                ? "legacy" : java.util.UUID.randomUUID().toString();
            prefs.edit().putString("active_conversation_id", currentConversationId).apply();
        }
        centralMind = new DeviCentralMind(this);
        voiceMind = new DeviVoiceMind(this);
        dailyLifeManager = new DeviDailyLifeManager(this);
        localModelClient = new DeviLocalModelClient(this);
        localMindClient = new DeviLocalMindClient(this);
        dailyLifeManager.restoreAll();
        antiGemEngine = AntiGemEngine.get(this);
        antiGemEngine.startAsync();
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        if (themePalette.isLight()) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (android.os.Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
        buildScreen();
        initSpeechAndTts();
    }



    private TextView label(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(themePalette == null ? color : themePalette.labelColor(color));
        return t;
    }



    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }


















    private void buildScreen() {
        pageHost = new FrameLayout(this);
        pageHost.setBackgroundColor(themePalette.background());

        // Detached helpers used by the voice/chat engine. The visible UI is the
        // single DEVI WebView; no legacy native screens are constructed.
        status = new TextView(this);
        questionInput = new EditText(this);
        photoPreview = new ImageView(this);

        buildHeartbeatPage();
        setContentView(pageHost);

        getOnBackPressedDispatcher().addCallback(
            this,
            new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    // In-app navigation owns the first back press. Only when the
                    // WebView has no inner page left do we leave the app.
                    if (heartbeatWebView == null) {
                        finish();
                        return;
                    }
                    heartbeatWebView.evaluateJavascript(
                        "(window.deviHandleBack ? window.deviHandleBack() : false)",
                        value -> {
                            boolean handled = value != null
                                && value.contains("true");
                            if (!handled) finish();
                        });
                }
            }
        );
    }



















    private void heartbeatEvaluate(String script) {
        if (heartbeatWebView == null) return;
        heartbeatWebView.post(() -> {
            if (heartbeatWebView != null) {
                heartbeatWebView.evaluateJavascript(script, null);
            }
        });
    }

    private void appendWebChatMessage(String sender, String message,
                                      boolean assistant) {
        appendWebChatMessage(sender, message, assistant, "");
    }

    private void appendWebChatMessage(String sender, String message,
                                      boolean assistant, String messageId) {
        heartbeatEvaluate("window.deviAppendMessage && window.deviAppendMessage("
            + JSONObject.quote(message == null ? "" : message)
            + "," + assistant + ")");
    }

    private void runHeartbeatChat(String text) {
        if (text == null || text.trim().isEmpty() || text.length() > 4000) {
            heartbeatEvaluate("window.deviChatError && window.deviChatError('संदेश खाली है या बहुत लंबा है।')");
            return;
        }

        String clean = text.trim();
        if (clean.equals("/operator") || clean.startsWith("/operator ")) {
            heartbeatEvaluate("window.deviChatError && window.deviChatError('Operator command chat में उपलब्ध नहीं है।')");
            return;
        }

        // Gemini is the main AI engine for chat. Termux is only needed for the
        // separate Terminal page, never for a normal chat message.
        if (questionNeedsLocation(clean) && !hasLocationPermission()) {
            pendingLocationQuestion = clean;
            runOnUiThread(() -> requestPermissions(
                new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                },
                REQ_LOCATION
            ));
            heartbeatEvaluate("window.deviChatNotice && window.deviChatNotice('Location permission माँगी जा रही है। अनुमति के बाद जवाब तैयार होगा।')");
            return;
        }

        sendHeartbeatChatToGemini(clean);
    }

    private void sendHeartbeatChatToGemini(String question) {
        final int requestId = heartbeatChatRequestIds.incrementAndGet();
        heartbeatEvaluate("window.deviChatStarted && window.deviChatStarted("
            + requestId + ")");

        DeviToolOrchestrator.CancellationSignal previous =
            activeRequestCancel.getAndSet(null);
        if (previous != null) previous.cancel();
        final DeviToolOrchestrator.CancellationSignal cancel =
            new DeviToolOrchestrator.CancellationSignal();
        activeRequestCancel.set(cancel);

        apiCheckExecutor.execute(() -> {
            try {
                DeviCentralMind.Decision decision =
                    centralMind.decide(question, false);
                if (decision.route == DeviCentralMind.Route.BLOCKED) {
                    if (decision.needsCloudConsent()
                            && ensureCloudConsentForRoute(decision, cancel)) {
                        decision = centralMind.decide(question, false);
                    }
                    if (decision.route == DeviCentralMind.Route.BLOCKED) {
                        if (!decision.needsCloudConsent()) {
                            heartbeatEvaluate("window.deviChatError && window.deviChatError("
                                + JSONObject.quote(decision.reason
                                    + "। कोई डेटा Cloud पर नहीं भेजा गया।") + ")");
                        } else {
                            heartbeatEvaluate("window.deviChatError && window.deviChatError("
                                + JSONObject.quote("Cloud consent नहीं दी गई; request नहीं भेजी गई।") + ")");
                        }
                        return;
                    }
                }

                if (decision.route == DeviCentralMind.Route.LOCAL_RULE) {
                    String local = decision.localAnswer == null
                        ? "" : decision.localAnswer.trim();
                    finishHeartbeatChat(requestId, question,
                        local.isEmpty() ? "ठीक है।" : local);
                    return;
                }

                if (decision.route == DeviCentralMind.Route.LOCAL_LLM) {
                    try {
                        String memoryContext = "";
                        try {
                            memoryContext = memoryDb.getRelevantContext(
                                question, currentConversationId);
                        } catch (Exception ignored) { }
                        String localSystem = loadDeviMasterPrompt()
                            + "\n\nस्थानीय Memory:\n" + memoryContext;
                        String localAnswer = localModelClient.generate(
                            localSystem, question, 1536, 0.35f,
                            currentConversationId);
                        if (localAnswer == null || localAnswer.trim().isEmpty()) {
                            throw new Exception("स्थानीय model ने खाली जवाब दिया");
                        }
                        finishHeartbeatChat(requestId, question,
                            localAnswer.trim());
                        return;
                    } catch (Exception localError) {
                        boolean cloudAllowed =
                            cloudApiActive() && !savedGeminiKey().isEmpty();
                        if (!cloudAllowed) {
                            heartbeatEvaluate("window.deviChatError && window.deviChatError("
                                + JSONObject.quote("स्थानीय model उपलब्ध नहीं है ("
                                    + geminiErrorMessage(localError) + ")।") + ")");
                            return;
                        }
                        // Explicit cloud consent + master ON + saved key exist:
                        // fall back to the cloud orchestrator, matching voice.
                    }
                }

                final String key = savedGeminiKey();
                if (key.isEmpty()) {
                    heartbeatEvaluate("window.deviChatError && window.deviChatError('Gemini API key सेट नहीं है। Settings → Gemini में key सेव करें।')");
                    return;
                }
                final String model = savedGeminiModel();
                String finalAnswer = runCloudChatOrchestration(
                    requestId, question, key, model, cancel);
                finishHeartbeatChat(requestId, question, finalAnswer);
            } catch (Exception e) {
                if (cancel.isCancelled()) return;
                String message = e.getMessage() == null
                    ? "Gemini request असफल" : e.getMessage();
                heartbeatEvaluate("window.deviChatError && window.deviChatError("
                    + JSONObject.quote(message) + ")");
            } finally {
                activeRequestCancel.compareAndSet(cancel, null);
            }
        });
    }

    private void finishHeartbeatChat(int requestId, String question,
                                     String finalAnswer) {
        JSONObject payload;
        try {
            payload = new JSONObject()
                .put("ok", true)
                .put("response", finalAnswer == null ? "" : finalAnswer)
                .put("executable", false)
                .put("executed", false);
        } catch (Exception error) {
            payload = new JSONObject();
        }
        heartbeatEvaluate("window.deviChatResult && window.deviChatResult("
            + requestId + "," + JSONObject.quote(payload.toString())
            + ",\"\",0,0,\"\")");
        try {
            memoryDb.saveChat("आप", question, currentConversationId);
            memoryDb.saveChat("Devi", finalAnswer, currentConversationId);
        } catch (Exception ignored) { }
        if (prefs.getBoolean("auto_voice_enabled", true)) {
            final String speech = finalAnswer;
            runOnUiThread(() -> speakAnswer(speech, requestId));
        }
    }

    /**
     * Runs the real cloud chat loop: Gemini -> tool call -> verified tool
     * result -> Gemini next step, repeating until a final answer. Progress is
     * shown in the chat bubble and the final answer includes verified results.
     */
    private String runCloudChatOrchestration(int requestId, String question,
                                             String key, String model,
                                             DeviToolOrchestrator.CancellationSignal cancel)
            throws Exception {
        if (!cloudApiActive()) {
            throw new Exception("Cloud/API OFF या consent नहीं है; कोई Gemini request नहीं भेजी गई।");
        }
        String location = locationContextForQuestion(question);
        String systemPrompt = loadDeviMasterPrompt();
        if (!location.isEmpty()) {
            systemPrompt += "\n\nUser's approximate device location: " + location
                + ". Use it only when the question needs location context.";
        }
        try {
            String memoryContext =
                memoryDb.getRelevantContext(question, currentConversationId);
            if (memoryContext != null && !memoryContext.trim().isEmpty()) {
                systemPrompt += "\n\nनीचे तुम्हारी स्थानीय बातचीत की Memory है। "
                    + "इसे संदर्भ की तरह उपयोग करो।\n" + memoryContext;
            }
        } catch (Exception ignored) { }
        systemPrompt += "\n\n"
            + DeviToolRegistry.aiContext(
                DeviToolRegistry.build(toolEnvironment()));

        DeviToolOrchestrator.Listener listener =
            new DeviToolOrchestrator.Listener() {
                @Override public void onProgress(String message) {
                    heartbeatEvaluate("window.deviChatNotice && window.deviChatNotice("
                        + JSONObject.quote(message == null ? "" : message) + ")");
                }
                @Override public void onToolResult(String toolId, String action,
                                                   DeviToolOrchestrator.ToolOutcome outcome) {
                    android.util.Log.i("DeviOrchestrator",
                        "tool=" + toolId + " action=" + action
                            + " ok=" + outcome.ok
                            + " consentDenied=" + outcome.consentDenied);
                    String note = (outcome.ok ? "✅ " : "⚠️ ")
                        + toolId + " › " + action;
                    heartbeatEvaluate("window.deviChatNotice && window.deviChatNotice("
                        + JSONObject.quote(note) + ")");
                }
            };

        DeviToolOrchestrator.Brain brain = (system, contents) -> {
            if (cancel.isCancelled()) {
                throw new Exception("अनुरोध रद्द किया गया।");
            }
            if (!cloudApiActive()) {
                throw new Exception("Cloud/API स्विच OFF हो गया; request रोक दी गई।");
            }
            return providerManager.generateConversation(
                key, model, system, contents);
        };

        DeviToolOrchestrator.ToolRunner runner = (toolId, action, params) -> {
            if (cancel.isCancelled()) {
                return DeviToolOrchestrator.ToolOutcome.cancelled(
                    "अनुरोध रद्द किया गया।");
            }
            currentToolCancel.set(cancel);
            String message;
            try {
                message = executeToolAction(toolId, action, params);
            } finally {
                currentToolCancel.remove();
            }
            if (cancel.isCancelled()) {
                return DeviToolOrchestrator.ToolOutcome.cancelled(
                    message == null || message.isEmpty()
                        ? "अनुरोध रद्द किया गया।" : message);
            }
            return DeviToolOrchestrator.ToolOutcome.fromToolMessage(message);
        };

        DeviToolOrchestrator.Result result = toolOrchestrator.run(
            systemPrompt, question, null, brain, runner, listener, cancel,
            DeviToolOrchestrator.DEFAULT_DEADLINE_MS);
        if (result.cancelled || cancel.isCancelled()) {
            throw new Exception("अनुरोध रद्द किया गया।");
        }
        if (!result.ok) {
            throw new Exception(result.error.isEmpty()
                ? "Gemini request असफल" : result.error);
        }
        geminiConnectionVerified = true;

        StringBuilder finalText = new StringBuilder(result.answer);
        if (result.toolCalls > 0) {
            finalText.append("\n\n— Verified tool results —");
            for (DeviToolOrchestrator.ToolOutcome outcome : result.outcomes) {
                finalText.append('\n').append(outcome.ok ? "✅ " : "⚠️ ")
                    .append(truncateToolText(outcome.message, 800));
            }
        }
        return finalText.toString();
    }

    private String savedGeminiKey() {
        String key = loadProviderSecret("gemini_key");
        return key == null ? "" : key.trim();
    }

    private String savedGeminiModel() {
        String model = prefs == null ? "" : prefs.getString("gemini_model", "");
        return DeviGeminiClient.normalizeModel(model);
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
            || ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean questionNeedsLocation(String question) {
        String lower = question == null ? "" : question.toLowerCase(Locale.ROOT);
        String[] hints = {
            "location", "लोकेशन", "कहाँ", "कहां", "पास में", "के पास", "आसपास",
            "near me", "weather", "मौसम", "distance", "दूरी", "रास्ता", "directions"
        };
        for (String hint : hints) {
            if (lower.contains(hint)) return true;
        }
        return false;
    }

    private String locationContextForQuestion(String question) {
        if (!questionNeedsLocation(question) || !hasLocationPermission()) return "";
        try {
            android.location.LocationManager manager =
                (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
            if (manager == null) return "";

            android.location.Location best = null;
            long now = System.currentTimeMillis();
            for (String provider : manager.getProviders(true)) {
                android.location.Location candidate =
                    manager.getLastKnownLocation(provider);
                if (candidate == null) continue;
                boolean candidateFresh =
                    now - candidate.getTime() <= 10 * 60 * 1000L;
                boolean bestFresh = best != null
                    && now - best.getTime() <= 10 * 60 * 1000L;
                if (best == null
                        || (candidateFresh && !bestFresh)
                        || (candidateFresh == bestFresh
                            && candidate.getAccuracy() < best.getAccuracy())) {
                    best = candidate;
                }
            }
            if (best == null) return "";
            // ~100 m rounding: enough for weather/directions, less precise than GPS.
            return String.format(
                Locale.US, "%.3f, %.3f (±%.0f m)",
                best.getLatitude(), best.getLongitude(), best.getAccuracy()
            );
        } catch (Exception e) {
            return "";
        }
    }

    private void invalidateGeminiTestState() {
        geminiTestToken.incrementAndGet();
        geminiTestRunning.set(false);
        geminiTestPhase = "";
        geminiTestFailed = false;
        geminiTestDurationMs = 0L;
    }

    private void updateGeminiTestPhase(int token, String phase) {
        if (!geminiTestRunning.get() || token != geminiTestToken.get()) return;
        geminiTestPhase = phase == null ? "" : phase;
        sendGeminiState("Gemini test चल रहा है · " + geminiTestPhase + "…");
    }

    /** Master cloud/API switch; OFF means zero Gemini requests from the app. */
    private boolean cloudApiEnabled() {
        return prefs.getBoolean("cloud_api_enabled", true);
    }

    private boolean cloudApiActive() {
        return cloudApiEnabled()
            && prefs.getBoolean("cloud_use_consent", false)
            && prefs.getBoolean("paid_api_consent", false);
    }

    private boolean localModelEnabled() {
        return prefs.getBoolean("local_model_enabled", false)
            && localModelClient != null;
    }

    private boolean localModelUsableForVoice() {
        return localModelEnabled()
            && (localModelVerified || localModelTestRunning
                || !localModelTestError.isEmpty());
    }

    private boolean allowGeminiNetwork() {
        if (cloudApiEnabled()) return true;
        sendGeminiMessage(
            "Cloud/API master switch OFF है; कोई Gemini request नहीं भेजी गई। "
                + "Settings में इसे ON करें (या free Local AI चुनें)।", true);
        return false;
    }

    /**
     * Runs the fast connection test off the chat executor so it never waits
     * behind a long chat/voice request. Progress states are pushed to the
     * WebView immediately, and only the newest test may update the status.
     */
    private void startGeminiTest() {
        if (!allowGeminiNetwork()) return;
        final String key = savedGeminiKey();
        if (key.isEmpty()) {
            sendGeminiMessage("पहले Gemini API key सेव करें।", true);
            return;
        }
        if (!geminiTestRunning.compareAndSet(false, true)) {
            String phase = geminiTestPhase == null || geminiTestPhase.isEmpty()
                ? "" : " · " + geminiTestPhase;
            sendGeminiState("Gemini test पहले से चल रहा है" + phase + "…");
            return;
        }
        final int token = geminiTestToken.incrementAndGet();
        final String savedModel = savedGeminiModel();
        geminiTestFailed = false;
        geminiTestDurationMs = 0L;
        geminiTestPhase = savedModel.isEmpty()
            ? "Models load + Gemini reply जाँच"
            : "Gemini reply की जाँच";
        final long startedAt = android.os.SystemClock.elapsedRealtime();
        sendGeminiState("Gemini test शुरू · " + geminiTestPhase + "…");
        connectionTestExecutor.execute(() -> {
            try {
                String resolved = savedModel;
                boolean autoSelected = false;
                if (resolved.isEmpty()) {
                    updateGeminiTestPhase(token, "Models load हो रहे हैं");
                    java.util.List<GeminiModelCatalog.Model> models =
                        providerManager.discoverTextChatModelsFast(key);
                    discoveredTextModels = models;
                    resolved = GeminiModelCatalog.pickDefaultTextModel(models);
                    if (resolved.isEmpty()) {
                        throw new Exception(
                            "इस API key पर कोई compatible text chat model नहीं मिला।");
                    }
                    autoSelected = true;
                }
                updateGeminiTestPhase(token, "Gemini reply की जाँच");
                try {
                    providerManager.testConnection(key, resolved);
                } catch (DeviGeminiClient.ApiException apiError) {
                    if (apiError.code == 404 && !autoSelected) {
                        updateGeminiTestPhase(token, "Model सूची refresh");
                        try {
                            discoveredTextModels =
                                providerManager.discoverTextChatModelsFast(key);
                        } catch (Exception ignored) { }
                    }
                    throw apiError;
                }
                if (token != geminiTestToken.get() || !key.equals(savedGeminiKey())) {
                    return;
                }
                long elapsed = android.os.SystemClock.elapsedRealtime() - startedAt;
                prefs.edit().putString("gemini_model", resolved).apply();
                geminiConnectionVerified = true;
                geminiTestFailed = false;
                geminiTestDurationMs = elapsed;
                geminiTestPhase = "";
                geminiTestRunning.set(false);
                String seconds = String.format(
                    Locale.US, "%.1fs", elapsed / 1000.0);
                String note = autoSelected
                    ? "Gemini connection सफल · model auto-select: "
                        + resolved + " · " + seconds
                    : "Gemini connection सफल · " + resolved + " · " + seconds;
                sendGeminiState(note);
            } catch (Exception error) {
                if (token != geminiTestToken.get() || !key.equals(savedGeminiKey())) {
                    return;
                }
                geminiConnectionVerified = false;
                geminiTestFailed = true;
                geminiTestPhase = "";
                geminiTestDurationMs =
                    android.os.SystemClock.elapsedRealtime() - startedAt;
                geminiTestRunning.set(false);
                sendGeminiState(null);
                sendGeminiMessage(geminiErrorMessage(error), true);
            }
        });
    }

    private final class HeartbeatJavascriptBridge {
        @android.webkit.JavascriptInterface
        public void sendMessage(String text) {
            runHeartbeatChat(text);
        }

        @android.webkit.JavascriptInterface
        public void startLiveVoice() {
            runOnUiThread(() -> toggleVoiceLive());
        }

        @android.webkit.JavascriptInterface
        public void requestGeminiState() {
            sendGeminiState(null);
        }

        @android.webkit.JavascriptInterface
        public void saveGeminiKey(String key) {
            final String clean = key == null ? "" : key.trim();
            if (clean.isEmpty() || clean.length() > 512) {
                sendGeminiMessage("API key खाली या बहुत लंबी है।", true);
                return;
            }
            connectionTestExecutor.execute(() -> {
                if (secretStore.put("gemini_key", clean)) {
                    prefs.edit().remove("gemini_key").apply();
                    invalidateGeminiTestState();
                    geminiConnectionVerified = false;
                    DeviGeminiClient.clearCachedTtsModel();
                    if (!cloudApiEnabled()) {
                        sendGeminiState("API key सुरक्षित रूप से सेव हो गई · Cloud/API OFF है, कोई test नहीं भेजा गया।");
                        return;
                    }
                    sendGeminiState("API key सुरक्षित रूप से सेव हो गई · Gemini test शुरू…");
                    startGeminiTest();
                } else {
                    sendGeminiMessage(
                        "API key सुरक्षित storage में सेव नहीं हो सकी।", true);
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void clearGeminiKey() {
            runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                .setTitle("Gemini key हटाएँ?")
                .setMessage("Key इस फोन के encrypted storage से हट जाएगी। Chat और Voice तब तक काम नहीं करेंगे जब तक नई key सेव न हो।")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (d, w) -> connectionTestExecutor.execute(() -> {
                    secretStore.remove("gemini_key");
                    prefs.edit().remove("gemini_key").apply();
                    invalidateGeminiTestState();
                    geminiConnectionVerified = false;
                    sendGeminiState("API key हटा दी गई।");
                }))
                .show());
        }

        @android.webkit.JavascriptInterface
        public void testGemini() {
            startGeminiTest();
        }

        @android.webkit.JavascriptInterface
        public void refreshGeminiModels() {
            final String key = savedGeminiKey();
            if (key.isEmpty()) {
                sendGeminiMessage("पहले Gemini API key सेव करें।", true);
                return;
            }
            if (!allowGeminiNetwork()) return;
            sendGeminiState("Models load हो रहे हैं…");
            apiCheckExecutor.execute(() -> {
                try {
                    java.util.List<GeminiModelCatalog.Model> models =
                        providerManager.discoverTextChatModels(key);
                    discoveredTextModels = models;
                    String saved = savedGeminiModel();
                    String note;
                    if (models.isEmpty()) {
                        note = "कोई compatible text chat model नहीं मिला।";
                    } else if (GeminiModelCatalog
                            .resolveSelection(saved, models).isEmpty()) {
                        note = "Saved model अब compatible नहीं है; नया model चुनें।";
                    } else {
                        note = models.size() + " compatible text models मिले।";
                    }
                    sendGeminiState(note);
                } catch (Exception e) {
                    sendGeminiMessage(geminiErrorMessage(e), true);
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void selectGeminiModel(String model) {
            String id = GeminiModelCatalog.normalizeId(model);
            if (!GeminiModelCatalog.isTextChatId(id)) {
                sendGeminiMessage(
                    "यह model text chat के लिए compatible नहीं है।", true);
                return;
            }
            java.util.List<GeminiModelCatalog.Model> models =
                discoveredTextModels;
            boolean found = false;
            if (models != null) {
                for (GeminiModelCatalog.Model item : models) {
                    if (item.id.equals(id)) { found = true; break; }
                }
            }
            if (!found) {
                sendGeminiMessage(
                    "पहले Models refresh करें, फिर उपलब्ध model चुनें।", true);
                return;
            }
            prefs.edit().putString("gemini_model", id).apply();
            invalidateGeminiTestState();
            geminiConnectionVerified = false;
            sendGeminiState("Model चुना गया: " + id + " · अब Test करें।");
        }

        @android.webkit.JavascriptInterface
        public void refreshGeminiVoices() {
            final String key = savedGeminiKey();
            if (key.isEmpty()) {
                sendGeminiMessage("पहले Gemini API key सेव करें।", true);
                return;
            }
            if (!allowGeminiNetwork()) return;
            sendGeminiState("Natural Voice list load हो रही है…");
            apiCheckExecutor.execute(() -> {
                try {
                    java.util.List<GeminiVoiceCatalog.Voice> voices =
                        providerManager.discoverVoices(key);
                    discoveredVoices = voices;
                    String saved = prefs.getString("gemini_tts_voice", "");
                    String note;
                    if (voices.isEmpty()) {
                        note = "Voices API से कोई voice नहीं मिली; documented prebuilt list दिखाई जा रही है।";
                    } else if (!saved.isEmpty()
                            && GeminiVoiceCatalog.find(voices, saved) == null) {
                        note = "Saved voice अब उपलब्ध नहीं है; नई voice चुनें।";
                    } else {
                        note = voices.size() + " voices मिलीं।";
                    }
                    sendGeminiState(note);
                } catch (Exception e) {
                    sendGeminiMessage("Voice list असफल: "
                        + geminiErrorMessage(e), true);
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void saveGeminiVoice(String voiceId) {
            String id = voiceId == null ? "" : voiceId.trim();
            if (id.isEmpty()) {
                sendGeminiMessage("पहले voice चुनें।", true);
                return;
            }
            java.util.List<GeminiVoiceCatalog.Voice> voices = discoveredVoices;
            boolean found = voices != null
                && GeminiVoiceCatalog.find(voices, id) != null;
            if (!found && !GeminiVoiceCatalog.isDocumentedPrebuilt(id)) {
                sendGeminiMessage("यह voice उपलब्ध सूची में नहीं है।", true);
                return;
            }
            prefs.edit().putString("gemini_tts_voice", id).apply();
            geminiTtsVerified = false;
            sendGeminiState("Voice सेव हुई: " + id + " · अब Preview करें।");
            // Warm the TTS model id now so the next answer skips the extra
            // /models catalog download before its first audio chunk.
            final String key = savedGeminiKey();
            if (!key.isEmpty() && cloudApiActive()) {
                connectionTestExecutor.execute(() -> {
                    try {
                        String model = providerManager.primeTtsModel(key);
                        if (!model.isEmpty()) {
                            sendGeminiState("Voice TTS model ready: " + model);
                        }
                    } catch (Exception ignored) { }
                });
            }
        }

        @android.webkit.JavascriptInterface
        public void previewGeminiVoice(String voiceId) {
            previewGeminiVoiceOnDevice(voiceId);
        }

        @android.webkit.JavascriptInterface
        public void stopGeminiVoicePreview() {
            runOnUiThread(() -> {
                stopVoicePreview();
                sendGeminiMessage("Voice preview बंद।", false);
            });
        }

        @android.webkit.JavascriptInterface
        public void controlVoicePlayback(String action) {
            final String value = action == null
                ? "" : action.trim().toLowerCase(Locale.ROOT);
            runOnUiThread(() -> {
                if (value.equals("pause")) {
                    pauseGeminiAnswerPlayback();
                } else if (value.equals("resume") || value.equals("play")) {
                    resumeGeminiAnswerPlayback();
                } else if (value.equals("stop")) {
                    stopGeminiAnswerPlayback();
                } else if (value.equals("replay")) {
                    replayGeminiSpeech();
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void setAutoVoiceEnabled(boolean enabled) {
            prefs.edit().putBoolean("auto_voice_enabled", enabled).apply();
            sendGeminiState(enabled ? "Auto Voice ON" : "Auto Voice OFF");
        }

        @android.webkit.JavascriptInterface
        public void setAndroidTtsFallbackEnabled(boolean enabled) {
            prefs.edit().putBoolean("android_tts_fallback", enabled).apply();
            sendGeminiState(enabled
                ? "Android TTS fallback ON"
                : "Android TTS fallback OFF");
        }

        @android.webkit.JavascriptInterface
        public String consentStateJson() {
            return buildConsentJson().toString();
        }

        @android.webkit.JavascriptInterface
        public void setConsentFlag(String flag, boolean enabled) {
            final String which = flag == null ? ""
                : flag.trim().toLowerCase(Locale.ROOT);
            if (!which.equals("cloud") && !which.equals("paid")) {
                sendGeminiMessage("अज्ञात consent विकल्प।", true);
                return;
            }
            if (enabled && !cloudApiEnabled()) {
                sendGeminiMessage(
                    "Cloud/API master switch OFF है; पहले उसे ON करें।", true);
                return;
            }
            final boolean isCloud = which.equals("cloud");
            apiCheckExecutor.execute(() -> {
                String prefKey = isCloud ? "cloud_use_consent" : "paid_api_consent";
                if (!enabled) {
                    prefs.edit().putBoolean(prefKey, false).apply();
                    DeviToolOrchestrator.CancellationSignal cancel =
                        activeRequestCancel.getAndSet(null);
                    if (cancel != null) cancel.cancel();
                    DeviGeminiClient.clearCachedTtsModel();
                    runOnUiThread(() -> {
                        stopGeminiAnswerPlayback();
                        try {
                            if (tts != null) tts.stop();
                        } catch (Exception ignored) { }
                    });
                    sendGeminiState(isCloud
                        ? "Cloud consent OFF कर दी गई।"
                        : "Paid API consent OFF कर दी गई।");
                    return;
                }
                if (prefs.getBoolean(prefKey, false)) {
                    sendGeminiState("Consent पहले से ON है।");
                    return;
                }
                String title = isCloud
                    ? "Cloud / Gemini API use consent ON करें?"
                    : "Paid Gemini API consent ON करें?";
                String message = isCloud
                    ? "Cloud consent ON करने पर आपके chat/voice संदेश, ज़रूरत पर "
                        + "image और tool results आपकी saved Gemini API key से "
                        + "Google Gemini API पर भेजे जा सकेंगे।\n\n"
                        + "Paid API consent अलग toggle है; दोनों ON होने पर ही "
                        + "Cloud chat/voice चलेगा। इसे Settings में कभी भी OFF करें।"
                    : "Paid API consent ON करने पर आप अपनी Gemini API key/plan के "
                        + "अनुसार Google की billing/charges स्वीकार करते हैं।\n\n"
                        + "Cloud use consent अलग toggle है; दोनों ON होने पर ही "
                        + "Cloud request भेजी जाएगी। इसे Settings में कभी भी OFF करें।";
                if (requestUserConsent(title, message, null, "Allow")) {
                    prefs.edit().putBoolean(prefKey, true).apply();
                    sendGeminiState(isCloud
                        ? "Cloud consent ON हो गई।"
                        : "Paid API consent ON हो गई।");
                } else {
                    sendGeminiState("Consent नहीं दी गई; toggle OFF रहेगा।");
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void setCloudApiEnabled(boolean enabled) {
            if (!enabled) {
                prefs.edit()
                    .putBoolean("cloud_api_enabled", false)
                    .putBoolean("cloud_use_consent", false)
                    .putBoolean("paid_api_consent", false)
                    .apply();
                DeviToolOrchestrator.CancellationSignal cancel =
                    activeRequestCancel.getAndSet(null);
                if (cancel != null) cancel.cancel();
                DeviGeminiClient.clearCachedTtsModel();
                runOnUiThread(() -> {
                    stopGeminiAnswerPlayback();
                    try {
                        if (tts != null) tts.stop();
                    } catch (Exception ignored) { }
                });
                sendGeminiState(
                    "Cloud/API OFF · अब कोई Gemini request नहीं जाएगी।");
                return;
            }
            connectionTestExecutor.execute(() -> {
                if (cloudApiActive()) {
                    sendGeminiState("Cloud/API पहले से ON है।");
                    return;
                }
                boolean allowed = requestUserConsent(
                    "Cloud / Gemini API ON करें?",
                    "ON करने पर जरूरत पड़ने पर आपके संदेश, image और tool "
                        + "results saved Gemini API key से Google Gemini API पर "
                        + "भेजे जा सकेंगे। Paid API consent भी ON होगी; आपके "
                        + "Gemini plan/quota के अनुसार charges लग सकते हैं।\n\n"
                        + "जब API की जरूरत न हो इसे OFF कर दें — OFF करते ही कोई "
                        + "Gemini request नहीं जाएगी। Weather (Open-Meteo) और "
                        + "Local AI इस switch से अलग हैं।",
                    null,
                    "Allow"
                );
                if (allowed) {
                    prefs.edit()
                        .putBoolean("cloud_api_enabled", true)
                        .putBoolean("cloud_use_consent", true)
                        .putBoolean("paid_api_consent", true)
                        .apply();
                    sendGeminiState("Cloud/API ON · consent सेव हो गई।");
                } else {
                    sendGeminiState("Cloud/API OFF ही रहेगा।");
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void setLocalModelEnabled(boolean enabled) {
            prefs.edit()
                .putBoolean("local_model_enabled", enabled)
                .apply();
            localModelVerified = false;
            localModelTestError = "";
            localModelTestDurationMs = 0L;
            sendGeminiState(enabled
                ? "Local AI ON · free loopback endpoint test करें (कोई API key नहीं)।"
                : "Local AI OFF · cloud बंद रहने पर chat जवाब नहीं बनेगा।");
        }

        @android.webkit.JavascriptInterface
        public void saveLocalModelEndpoint(String endpoint) {
            try {
                String normalized =
                    DeviLocalModelClient.normalizeEndpoint(endpoint);
                prefs.edit()
                    .putString("local_model_endpoint", normalized)
                    .apply();
                localModelVerified = false;
                localModelTestError = "";
                localModelTestDurationMs = 0L;
                discoveredLocalModels = java.util.Collections.emptyList();
                sendGeminiState("Local endpoint सेव: " + normalized);
            } catch (Exception error) {
                sendGeminiMessage("Local endpoint अस्वीकार: "
                    + geminiErrorMessage(error), true);
            }
        }

        @android.webkit.JavascriptInterface
        public void saveLocalModelName(String name) {
            String clean = name == null ? "" : name.trim();
            if (clean.length() > 120) {
                sendGeminiMessage("Local model नाम बहुत लंबा है।", true);
                return;
            }
            prefs.edit().putString("local_model_name", clean).apply();
            localModelVerified = false;
            localModelTestError = "";
            localModelTestDurationMs = 0L;
            sendGeminiState(clean.isEmpty()
                ? "Local model नाम खाली · server default model use होगा।"
                : "Local model नाम सेव: " + clean);
        }

        @android.webkit.JavascriptInterface
        public void saveLocalMindToken(String token) {
            String clean = token == null ? "" : token.trim();
            if (clean.length() > 512) {
                sendGeminiMessage("Local token बहुत लंबा है।", true);
                return;
            }
            boolean ok;
            if (clean.isEmpty()) {
                secretStore.remove("local_mind_token");
                ok = true;
            } else {
                ok = secretStore.put("local_mind_token", clean);
            }
            if (ok) {
                sendGeminiState(clean.isEmpty()
                    ? "Local bearer token हटा दिया गया।"
                    : "Local bearer token encrypted storage में सेव है।");
            } else {
                sendGeminiMessage("Local token सुरक्षित storage में सेव नहीं हो सका।", true);
            }
        }

        @android.webkit.JavascriptInterface
        public void refreshLocalModels() {
            sendGeminiState("Local models list load हो रही है…");
            apiCheckExecutor.execute(() -> {
                try {
                    java.util.List<String> models = localModelClient.listModels();
                    discoveredLocalModels = models;
                    sendGeminiState(models.isEmpty()
                        ? "Local server ने कोई model नहीं बताया; model नाम जानते हों तो सेव करें।"
                        : models.size() + " local models मिले (free, no API key)।");
                } catch (Exception error) {
                    discoveredLocalModels = java.util.Collections.emptyList();
                    sendGeminiMessage("Local models list असफल: "
                        + geminiErrorMessage(error), true);
                    sendGeminiState(null);
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void testLocalModel() {
            if (!localModelEnabled()) {
                sendGeminiMessage("पहले Local AI ON करें।", true);
                return;
            }
            if (localModelTestRunning) {
                sendGeminiState("Local AI test पहले से चल रहा है…");
                return;
            }
            localModelTestRunning = true;
            localModelVerified = false;
            localModelTestError = "";
            localModelTestDurationMs = 0L;
            sendGeminiState("Local AI test चल रहा है · " + localModelClient.endpoint() + "…");
            connectionTestExecutor.execute(() -> {
                long startedAt = android.os.SystemClock.elapsedRealtime();
                try {
                    String answer = localModelClient.testGenerate(
                        "You are a brief offline test assistant.",
                        "Reply with OK only.");
                    if (answer == null || answer.trim().isEmpty()) {
                        throw new Exception("Local model ने खाली जवाब दिया");
                    }
                    localModelTestDurationMs =
                        android.os.SystemClock.elapsedRealtime() - startedAt;
                    localModelVerified = true;
                    localModelTestError = "";
                    localModelTestRunning = false;
                    String sec = String.format(java.util.Locale.US, "%.1fs",
                        localModelTestDurationMs / 1000.0);
                    sendGeminiState("Local AI सफल · OK · " + sec
                        + " · कोई cloud API नहीं");
                    try {
                        discoveredLocalModels = localModelClient.listModels();
                    } catch (Exception ignored) { }
                } catch (Exception error) {
                    localModelTestDurationMs =
                        android.os.SystemClock.elapsedRealtime() - startedAt;
                    localModelVerified = false;
                    localModelTestError = geminiErrorMessage(error);
                    localModelTestRunning = false;
                    sendGeminiMessage("Local AI test असफल: "
                        + localModelTestError, true);
                    sendGeminiState(null);
                }
            });
        }

        @android.webkit.JavascriptInterface
        public String deviceInfoJson() {
            return buildDeviceInfoJson();
        }

        @android.webkit.JavascriptInterface
        public String toolRegistryJson() {
            try {
                DeviToolRegistry.Environment env = toolEnvironment();
                java.util.List<DeviToolRegistry.Tool> tools =
                    DeviToolRegistry.build(env);
                return new JSONObject()
                    .put("type", "tools")
                    .put("tools", DeviToolRegistry.toJson(tools))
                    .put("context", DeviToolRegistry.aiContext(tools))
                    .toString();
            } catch (Exception error) {
                return "{\"type\":\"tools\",\"tools\":[],\"error\":"
                    + JSONObject.quote(geminiErrorMessage(error)) + "}";
            }
        }

        @android.webkit.JavascriptInterface
        public String systemStatusJson() {
            return buildSystemStatusJson();
        }

        @android.webkit.JavascriptInterface
        public void runToolAction(String toolId, String action, String paramsJson) {
            apiCheckExecutor.execute(() -> {
                JSONObject params = new JSONObject();
                try {
                    if (paramsJson != null && !paramsJson.trim().isEmpty()) {
                        params = new JSONObject(paramsJson);
                    }
                } catch (Exception ignored) { }

                String result = executeToolAction(toolId, action, params);
                try {
                    JSONObject payload = new JSONObject()
                        .put("type", "toolResult")
                        .put("tool", toolId == null ? "" : toolId)
                        .put("action", action == null ? "" : action)
                        .put("result", result)
                        .put("ok", result.startsWith("सफल"));
                    heartbeatEvaluate("window.deviToolResult && window.deviToolResult("
                        + JSONObject.quote(payload.toString()) + ")");
                } catch (Exception ignored) { }
            });
        }

        @android.webkit.JavascriptInterface
        public void requestBatteryExemption() {
            runOnUiThread(MainActivity.this::requestBatteryExemptionInternal);
        }

        @android.webkit.JavascriptInterface
        public void openAppSettings(String which) {
            runOnUiThread(() -> openAppSettingsInternal(which));
        }

        @android.webkit.JavascriptInterface
        public void setManualWeatherCity(String name, String lat, String lon) {
            String city = name == null ? "" : name.trim();
            if (city.isEmpty()) {
                prefs.edit()
                    .remove("weather_manual_city")
                    .remove("weather_manual_lat")
                    .remove("weather_manual_lon")
                    .apply();
                sendGeminiState("Manual weather city हटाई गई।");
                return;
            }
            double latitude;
            double longitude;
            try {
                latitude = Double.parseDouble(lat);
                longitude = Double.parseDouble(lon);
            } catch (Exception error) {
                sendGeminiMessage("Manual city के coordinates गलत हैं।", true);
                return;
            }
            prefs.edit()
                .putString("weather_manual_city", city)
                .putString("weather_manual_lat", String.valueOf(latitude))
                .putString("weather_manual_lon", String.valueOf(longitude))
                .apply();
            sendGeminiState("Manual weather city सेव हुई: " + city);
        }

        @android.webkit.JavascriptInterface
        public void clearLocalChatHistory() {
            apiCheckExecutor.execute(() -> {
                try {
                    memoryDb.clearChatHistory();
                    sendGeminiState("Local chat history साफ हो गई।");
                } catch (Exception error) {
                    sendGeminiMessage("Chat history साफ नहीं हो पाई: "
                        + geminiErrorMessage(error), true);
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void requestAppPermission(String permission) {
            final String which = permission == null
                ? "" : permission.trim().toLowerCase(Locale.ROOT);
            runOnUiThread(() -> {
                if (which.equals("microphone")) {
                    requestPermissions(
                        new String[]{Manifest.permission.RECORD_AUDIO},
                        REQ_APP_PERMISSION);
                } else if (which.equals("camera")) {
                    requestPermissions(
                        new String[]{Manifest.permission.CAMERA},
                        REQ_APP_PERMISSION);
                } else if (which.equals("location")) {
                    requestPermissions(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    }, REQ_APP_PERMISSION);
                } else if (which.equals("notifications")) {
                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                        requestPermissions(new String[]{
                            Manifest.permission.POST_NOTIFICATIONS
                        }, REQ_APP_PERMISSION);
                    } else {
                        openNotificationSettings();
                    }
                } else if (which.equals("phone_state")) {
                    requestPermissions(new String[]{
                        Manifest.permission.READ_PHONE_STATE
                    }, REQ_APP_PERMISSION);
                } else if (which.equals("battery")) {
                    requestBatteryExemptionInternal();
                } else if (which.equals("accessibility")) {
                    openAppSettingsInternal("accessibility");
                } else if (which.equals("notification_listener")) {
                    openAppSettingsInternal("notification_listener");
                } else {
                    sendGeminiMessage("अज्ञात permission।", true);
                }
            });
        }
    }

    private String geminiErrorMessage(Exception e) {
        String message = e == null ? null : e.getMessage();
        return message == null || message.trim().isEmpty()
            ? (e == null ? "Unknown error" : e.getClass().getSimpleName())
            : message;
    }

    /* ---------- DEVI TOOL REGISTRY / DEVICE STATUS ---------- */

    private DeviToolRegistry.Environment toolEnvironment() {
        DeviToolRegistry.Environment env = new DeviToolRegistry.Environment();
        env.geminiKeySaved = !savedGeminiKey().isEmpty();
        env.geminiVerified = geminiConnectionVerified;
        env.microphoneGranted = micPermissionGranted();
        env.cameraGranted = cameraPermissionGranted();
        env.locationGranted = hasLocationPermission();
        env.notificationPermissionGranted = notificationsPermissionGranted();
        env.notificationAccess = notificationListenerAccessGranted();
        env.batteryUnrestricted = batteryUnrestricted();
        env.wakeWordEnabled = prefs.getBoolean("wake_word_enabled", false);
        env.androidTtsAvailable = true;
        env.manualWeatherCity =
            !prefs.getString("weather_manual_city", "").isEmpty();
        env.internetAvailable = internetAvailable();
        // Gemini chat attachments are still picker-only in this build.
        env.attachmentUploadSupported = false;
        env.antiGemReady = antiGemEngine != null && antiGemEngine.isReady();
        env.deviceShellAvailable = AntiGemEngine.deviceShellAvailable();
        return env;
    }

    private boolean batteryUnrestricted() {
        try {
            android.os.PowerManager manager =
                (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return manager != null
                && manager.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception error) {
            return false;
        }
    }

    private boolean notificationListenerAccessGranted() {
        try {
            String enabled = android.provider.Settings.Secure.getString(
                getContentResolver(),
                "enabled_notification_listeners");
            return enabled != null && enabled.contains(getPackageName());
        } catch (Exception error) {
            return false;
        }
    }

    private boolean internetAvailable() {
        try {
            android.net.ConnectivityManager manager =
                (android.net.ConnectivityManager) getSystemService(
                    CONNECTIVITY_SERVICE);
            if (manager == null) return false;
            android.net.Network network = manager.getActiveNetwork();
            if (network == null) return false;
            android.net.NetworkCapabilities capabilities =
                manager.getNetworkCapabilities(network);
            return capabilities != null && capabilities.hasCapability(
                android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception error) {
            return false;
        }
    }

    private void requestBatteryExemptionInternal() {
        try {
            Intent intent = new Intent(
                android.provider.Settings
                    .ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception error) {
            openAppSettingsInternal("app");
        }
    }

    private void openAppSettingsInternal(String which) {
        String target = which == null ? "" : which.trim().toLowerCase(Locale.ROOT);
        if (target.equals("notification")) {
            openNotificationSettings();
            return;
        }
        try {
            if (target.equals("notification_listener")) {
                startActivity(new Intent(
                    "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                return;
            }
            if (target.equals("accessibility")) {
                startActivity(new Intent(
                    android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
                return;
            }
            Intent intent = new Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception error) {
            Toast.makeText(this, "App settings नहीं खुलीं।",
                Toast.LENGTH_SHORT).show();
        }
    }

    private boolean accessibilityServiceEnabled() {
        try {
            String enabled = android.provider.Settings.Secure.getString(
                getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null || enabled.isEmpty()) return false;
            android.content.ComponentName component =
                new android.content.ComponentName(
                    this, DeviAccessibilityService.class);
            String lower = enabled.toLowerCase(Locale.ROOT);
            return lower.contains(component.flattenToString().toLowerCase(Locale.ROOT))
                || lower.contains(component.flattenToShortString().toLowerCase(Locale.ROOT));
        } catch (Exception error) {
            return false;
        }
    }

    private static String formattedTime(long millis) {
        if (millis <= 0) return "unknown";
        try {
            return new java.text.SimpleDateFormat(
                "yyyy-MM-dd HH:mm", Locale.US).format(new java.util.Date(millis));
        } catch (Exception error) {
            return "unknown";
        }
    }

    /**
     * Real Android device/app/security information for the Device Info page.
     * Every value is read live from Android APIs; nothing is fabricated.
     */
    private String buildDeviceInfoJson() {
        try {
            JSONObject root = new JSONObject();

            JSONArray abis = new JSONArray();
            String[] supportedAbis = android.os.Build.SUPPORTED_ABIS;
            if (supportedAbis != null) {
                for (String abi : supportedAbis) abis.put(abi == null ? "" : abi);
            }

            JSONObject device = new JSONObject()
                .put("manufacturer", String.valueOf(android.os.Build.MANUFACTURER))
                .put("brand", String.valueOf(android.os.Build.BRAND))
                .put("model", String.valueOf(android.os.Build.MODEL))
                .put("device", String.valueOf(android.os.Build.DEVICE))
                .put("product", String.valueOf(android.os.Build.PRODUCT))
                .put("board", String.valueOf(android.os.Build.BOARD))
                .put("hardware", String.valueOf(android.os.Build.HARDWARE))
                .put("displayId", String.valueOf(android.os.Build.DISPLAY))
                .put("buildId", String.valueOf(android.os.Build.ID))
                .put("buildType", String.valueOf(android.os.Build.TYPE))
                .put("buildTags", String.valueOf(android.os.Build.TAGS))
                .put("fingerprint", String.valueOf(android.os.Build.FINGERPRINT))
                .put("osRelease", String.valueOf(android.os.Build.VERSION.RELEASE))
                .put("sdkInt", android.os.Build.VERSION.SDK_INT)
                .put("securityPatch", String.valueOf(android.os.Build.VERSION.SECURITY_PATCH))
                .put("abis", abis);

            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            double diagonal = Math.sqrt(
                (double) dm.widthPixels * dm.widthPixels
                    + (double) dm.heightPixels * dm.heightPixels)
                / Math.max(1, dm.densityDpi);
            JSONObject display = new JSONObject()
                .put("widthPx", dm.widthPixels)
                .put("heightPx", dm.heightPixels)
                .put("densityDpi", dm.densityDpi)
                .put("density", dm.density)
                .put("scaledDensity", dm.scaledDensity)
                .put("diagonalInches", Math.round(diagonal * 10.0) / 10.0)
                .put("orientation", getResources().getConfiguration().orientation == 2
                    ? "landscape" : "portrait");

            JSONObject hardware = new JSONObject()
                .put("cpuCores", Runtime.getRuntime().availableProcessors())
                .put("arch", String.valueOf(System.getProperty("os.arch", "unknown")))
                .put("abis", abis)
                .put("sensorCount", sensorCount())
                .put("cameraCount", cameraCount());

            JSONObject memory = new JSONObject();
            android.app.ActivityManager am =
                (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) {
                android.app.ActivityManager.MemoryInfo info =
                    new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(info);
                memory.put("totalBytes", info.totalMem)
                    .put("availableBytes", info.availMem)
                    .put("usedBytes", Math.max(0L, info.totalMem - info.availMem))
                    .put("thresholdBytes", info.threshold)
                    .put("lowMemory", info.lowMemory)
                    .put("appMaxHeapBytes", Runtime.getRuntime().maxMemory())
                    .put("appUsedHeapBytes", Runtime.getRuntime().totalMemory()
                        - Runtime.getRuntime().freeMemory());
            }

            JSONObject storage = new JSONObject();
            try {
                android.os.StatFs data = new android.os.StatFs(getFilesDir().getPath());
                storage.put("internalTotalBytes", data.getTotalBytes())
                    .put("internalAvailableBytes", data.getAvailableBytes())
                    .put("internalUsedBytes",
                        Math.max(0L, data.getTotalBytes() - data.getAvailableBytes()));
            } catch (Exception ignored) { }
            try {
                File external = getExternalFilesDir(null);
                if (external != null) {
                    android.os.StatFs ext = new android.os.StatFs(external.getPath());
                    storage.put("externalTotalBytes", ext.getTotalBytes())
                        .put("externalAvailableBytes", ext.getAvailableBytes());
                }
            } catch (Exception ignored) { }

            JSONObject battery = new JSONObject();
            try {
                android.os.BatteryManager bm =
                    (android.os.BatteryManager) getSystemService(BATTERY_SERVICE);
                if (bm != null) {
                    battery.put("percent", bm.getIntProperty(
                        android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY));
                    if (android.os.Build.VERSION.SDK_INT >= 26) {
                        battery.put("statusCode", bm.getIntProperty(
                            android.os.BatteryManager.BATTERY_PROPERTY_STATUS));
                    }
                }
                Intent sticky = null;
                try {
                    sticky = registerReceiver(null,
                        new android.content.IntentFilter(
                            Intent.ACTION_BATTERY_CHANGED));
                } catch (Exception ignored) { }
                if (sticky != null) {
                    int level = sticky.getIntExtra(
                        android.os.BatteryManager.EXTRA_LEVEL, -1);
                    int scale = sticky.getIntExtra(
                        android.os.BatteryManager.EXTRA_SCALE, -1);
                    if (level >= 0 && scale > 0) {
                        battery.put("percent", Math.round(level * 100f / scale));
                    }
                    battery.put("statusCode", sticky.getIntExtra(
                            android.os.BatteryManager.EXTRA_STATUS, -1))
                        .put("pluggedCode", sticky.getIntExtra(
                            android.os.BatteryManager.EXTRA_PLUGGED, -1))
                        .put("healthCode", sticky.getIntExtra(
                            android.os.BatteryManager.EXTRA_HEALTH, -1))
                        .put("temperatureC", sticky.getIntExtra(
                            android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0)
                        .put("voltageMv", sticky.getIntExtra(
                            android.os.BatteryManager.EXTRA_VOLTAGE, 0))
                        .put("technology", String.valueOf(sticky.getStringExtra(
                            android.os.BatteryManager.EXTRA_TECHNOLOGY)));
                }
            } catch (Exception ignored) { }

            JSONObject network = new JSONObject();
            try {
                android.net.ConnectivityManager cm =
                    (android.net.ConnectivityManager) getSystemService(
                        CONNECTIVITY_SERVICE);
                android.net.Network active = cm == null ? null : cm.getActiveNetwork();
                android.net.NetworkCapabilities caps = active == null || cm == null
                    ? null : cm.getNetworkCapabilities(active);
                String transport = "none";
                if (caps != null) {
                    if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) {
                        transport = "WiFi";
                    } else if (caps.hasTransport(
                            android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        transport = "Cellular";
                    } else if (caps.hasTransport(
                            android.net.NetworkCapabilities.TRANSPORT_ETHERNET)) {
                        transport = "Ethernet";
                    } else if (caps.hasTransport(
                            android.net.NetworkCapabilities.TRANSPORT_VPN)) {
                        transport = "VPN";
                    } else if (caps.hasTransport(
                            android.net.NetworkCapabilities.TRANSPORT_BLUETOOTH)) {
                        transport = "Bluetooth";
                    } else {
                        transport = "Other";
                    }
                }
                network.put("type", transport)
                    .put("connected", caps != null)
                    .put("internet", caps != null && caps.hasCapability(
                        android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET))
                    .put("validated", caps != null && caps.hasCapability(
                        android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED))
                    .put("metered", cm != null && cm.isActiveNetworkMetered())
                    .put("downstreamKbps", caps == null ? 0
                        : caps.getLinkDownstreamBandwidthKbps())
                    .put("upstreamKbps", caps == null ? 0
                        : caps.getLinkUpstreamBandwidthKbps());
                JSONArray addresses = new JSONArray();
                if (cm != null && active != null) {
                    try {
                        android.net.LinkProperties lp = cm.getLinkProperties(active);
                        if (lp != null) {
                            for (android.net.LinkAddress address : lp.getLinkAddresses()) {
                                if (address != null && address.getAddress() != null) {
                                    addresses.put(address.getAddress().getHostAddress());
                                }
                            }
                        }
                    } catch (Exception ignored) { }
                }
                network.put("addresses", addresses);
            } catch (Exception ignored) { }

            JSONObject app = new JSONObject();
            try {
                android.content.pm.PackageManager pm = getPackageManager();
                android.content.pm.PackageInfo info =
                    pm.getPackageInfo(getPackageName(), 0);
                long versionCode = android.os.Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
                app.put("packageName", getPackageName())
                    .put("label", String.valueOf(info.applicationInfo.loadLabel(pm)))
                    .put("versionName", String.valueOf(info.versionName))
                    .put("versionCode", versionCode)
                    .put("targetSdk", info.applicationInfo.targetSdkVersion)
                    .put("firstInstall", formattedTime(info.firstInstallTime))
                    .put("lastUpdate", formattedTime(info.lastUpdateTime));
            } catch (Exception ignored) { }

            JSONObject permissions = new JSONObject()
                .put("microphone", micPermissionGranted() ? "granted" : "denied")
                .put("camera", cameraPermissionGranted() ? "granted" : "denied")
                .put("location", hasLocationPermission() ? "granted" : "denied")
                .put("notifications", notificationsPermissionGranted()
                    ? "granted" : "denied")
                .put("phoneState",
                    ContextCompat.checkSelfPermission(this,
                        Manifest.permission.READ_PHONE_STATE)
                        == PackageManager.PERMISSION_GRANTED
                        ? "granted" : "denied")
                .put("internet", "granted (install-time)")
                .put("batteryOptimizationExempt", batteryUnrestricted())
                .put("notificationListener", notificationListenerAccessGranted())
                .put("accessibilityService", accessibilityServiceEnabled());

            boolean deviceSecure = false;
            try {
                android.app.KeyguardManager keyguard =
                    (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
                deviceSecure = keyguard != null && keyguard.isDeviceSecure();
            } catch (Exception ignored) { }

            JSONObject security = new JSONObject()
                .put("screenLockSecure", deviceSecure)
                .put("appCleartextTraffic", "blocked (loopback-only exception)")
                .put("apiKeyStorage", "Android Keystore AES-GCM encrypted")
                .put("cloudApiEnabled", cloudApiEnabled())
                .put("cloudApiActive", cloudApiActive())
                .put("cloudUseConsent", prefs.getBoolean("cloud_use_consent", false))
                .put("paidApiConsent", prefs.getBoolean("paid_api_consent", false))
                .put("localModelEnabled", localModelEnabled())
                .put("backgroundUpload", "none");

            root.put("type", "device")
                .put("device", device)
                .put("display", display)
                .put("hardware", hardware)
                .put("memory", memory)
                .put("storage", storage)
                .put("battery", battery)
                .put("network", network)
                .put("app", app)
                .put("permissions", permissions)
                .put("security", security)
                .put("locale", Locale.getDefault().toLanguageTag())
                .put("timezone", java.util.TimeZone.getDefault().getID())
                .put("uptimeSeconds", android.os.SystemClock.elapsedRealtime() / 1000L)
                .put("generatedAt", System.currentTimeMillis());
            return root.toString();
        } catch (Exception error) {
            try {
                return new JSONObject().put("type", "device")
                    .put("error", geminiErrorMessage(error)).toString();
            } catch (Exception ignored) {
                return "{\"type\":\"device\",\"error\":\"device info failed\"}";
            }
        }
    }

    private int sensorCount() {
        try {
            android.hardware.SensorManager manager =
                (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
            return manager == null ? -1
                : manager.getSensorList(android.hardware.Sensor.TYPE_ALL).size();
        } catch (Exception error) {
            return -1;
        }
    }

    private int cameraCount() {
        try {
            android.hardware.camera2.CameraManager manager =
                (android.hardware.camera2.CameraManager) getSystemService(CAMERA_SERVICE);
            return manager == null ? -1 : manager.getCameraIdList().length;
        } catch (Exception error) {
            return -1;
        }
    }

    private String buildSystemStatusJson() {
        try {
            DeviToolRegistry.Environment env = toolEnvironment();
            java.util.List<DeviToolRegistry.Tool> tools =
                DeviToolRegistry.build(env);
            int available = 0;
            for (DeviToolRegistry.Tool tool : tools) {
                if (tool.available) available++;
            }

            int chatCount = 0;
            int memoryCount = 0;
            try { chatCount = memoryDb.getChatCount(); } catch (Exception ignored) { }
            try { memoryCount = memoryDb.getMemoryCount(); } catch (Exception ignored) { }

            JSONObject battery = new JSONObject()
                .put("unrestricted", env.batteryUnrestricted)
                .put("status", env.batteryUnrestricted
                    ? "Available · unrestricted"
                    : "Available · exemption pending");

            JSONObject notifications = new JSONObject()
                .put("permission", env.notificationPermissionGranted)
                .put("listenerAccess", env.notificationAccess);

            JSONObject memory = new JSONObject()
                .put("chatCount", chatCount)
                .put("memoryCount", memoryCount);

            JSONObject weather = new JSONObject()
                .put("provider", "Open-Meteo")
                .put("providerConfigured", true)
                .put("manualCity", prefs.getString("weather_manual_city", ""))
                .put("manualLat", prefs.getString("weather_manual_lat", ""))
                .put("manualLon", prefs.getString("weather_manual_lon", ""));

            JSONObject engine = new JSONObject()
                .put("ready", antiGemEngine != null && antiGemEngine.isReady())
                .put("status", antiGemEngine == null
                    ? "Unavailable · engine not created"
                    : antiGemEngine.statusText())
                .put("workspace", antiGemEngine == null
                    ? "" : antiGemEngine.workspacePath())
                .put("deviceShell", env.deviceShellAvailable)
                .put("restarts", antiGemEngine == null
                    ? 0 : antiGemEngine.restartCount())
                .put("healthFailures", antiGemEngine == null
                    ? 0 : antiGemEngine.healthFailures())
                .put("lastError", antiGemEngine == null
                    ? "" : antiGemEngine.lastError())
                .put("watchdog", antiGemEngine != null
                    && antiGemEngine.watchdogActive());

            return new JSONObject()
                .put("type", "system")
                .put("battery", battery)
                .put("notifications", notifications)
                .put("memory", memory)
                .put("weather", weather)
                .put("engine", engine)
                .put("consent", buildConsentJson())
                .put("toolsTotal", tools.size())
                .put("toolsAvailable", available)
                .put("internet", env.internetAvailable)
                .put("appVersion", "3.6.2-gemini (43)")
                .put("cloudApiEnabled", cloudApiEnabled())
                .put("localModelEnabled", localModelEnabled())
                .put("localAiStatus", localAiStatusText())
                .put("permissions", new JSONObject()
                    .put("microphone", env.microphoneGranted
                        ? "granted" : "denied")
                    .put("camera", env.cameraGranted ? "granted" : "denied")
                    .put("location", env.locationGranted
                        ? "granted" : "denied")
                    .put("notifications", env.notificationPermissionGranted
                        ? "granted" : "denied"))
                .toString();
        } catch (Exception error) {
            return "{\"type\":\"system\",\"error\":"
                + JSONObject.quote(geminiErrorMessage(error)) + "}";
        }
    }

    /**
     * Executes a registry tool action. Every call re-checks the registry,
     * availability and permissions; unknown or unavailable actions are
     * refused instead of being reported as success.
     */
    private String executeToolAction(String toolId, String action,
                                     JSONObject params) {
        String id = toolId == null ? "" : toolId.trim();
        String act = action == null ? "" : action.trim();
        JSONObject values = params == null ? new JSONObject() : params;

        DeviToolRegistry.Tool tool = DeviToolRegistry.find(
            DeviToolRegistry.build(toolEnvironment()), id);
        if (tool == null) {
            return "असफल: tool registry में नहीं मिला (" + id + ")";
        }
        if (!tool.available) {
            return "असफल: " + tool.name + " अभी उपलब्ध नहीं है — " + tool.status;
        }
        if (!tool.actions.contains(act)) {
            return "असफल: " + id + " के लिए '" + act
                + "' action registered नहीं है";
        }
        // Never trust a "consent" flag supplied by the model or tool payload.
        // Terminal shell handles consent with a real Android user dialog in
        // handleAntiGemTool(); any other consent-gated tool stays fail-closed.
        boolean handlesUserConsent = id.equals("terminal.shell")
            && act.equals("run_command");
        if (tool.consentRequired && !handlesUserConsent) {
            return "CONSENT_REQUIRED: " + tool.name
                + " के लिए असली user consent flow इस build में नहीं है।";
        }

        try {
            switch (id + ":" + act) {
                case "ui.navigation:open_page": {
                    String page = values.optString("page", "").trim();
                    java.util.List<String> allowed = java.util.Arrays.asList(
                        "Home", "Chat", "Voice", "Scan", "Mind", "Live",
                        "Weather", "Settings");
                    if (!allowed.contains(page)) {
                        return "असफल: page '" + page + "' registered नहीं है";
                    }
                    heartbeatEvaluate("window.openPage && window.openPage("
                        + JSONObject.quote(page) + ")");
                    return "सफल: page खोला गया — " + page;
                }
                case "camera.scan:open_scanner": {
                    heartbeatEvaluate("window.openPage && window.openPage('Scan')");
                    return "सफल: Scan page खोला गया (capture user tap से होगा)";
                }
                case "voice.live:start_live": {
                    runOnUiThread(() -> {
                        if (!voiceLive) toggleVoiceLive();
                    });
                    return "सफल: Live Voice शुरू करने का अनुरोध भेजा गया";
                }
                case "voice.live:stop_live": {
                    runOnUiThread(() -> {
                        if (voiceLive) toggleVoiceLive();
                    });
                    return "सफल: Live Voice बंद करने का अनुरोध भेजा गया";
                }
                case "calendar.local:open_calendar": {
                    heartbeatEvaluate("(function(){var c=document.getElementById('calendarCard');"
                        + "if(c){c.click();return true;}return false;})()");
                    return "सफल: calendar खोला गया";
                }
                case "weather.forecast:open_weather": {
                    heartbeatEvaluate("window.openPage && window.openPage('Weather')");
                    return "सफल: Weather page खोला गया; Open-Meteo डेटा load हो रहा है";
                }
                case "memory.local:open_mind": {
                    heartbeatEvaluate("window.openPage && window.openPage('Mind')");
                    return "सफल: Mind / Memory page खोला गया";
                }
                case "memory.local:save_memory": {
                    String text = values.optString("text", "").trim();
                    if (text.isEmpty()) return "असफल: memory text खाली है";
                    memoryDb.remember(text, "ai", 5, false);
                    return "सफल: memory सेव हो गई";
                }
                case "memory.local:list_memory": {
                    return "सफल: " + memoryDb.getMemoryCount()
                        + " native memories, " + memoryDb.getChatCount()
                        + " chat messages सेव हैं";
                }
                case "memory.local:clear_chat_history": {
                    memoryDb.clearChatHistory();
                    return "सफल: local chat history साफ हो गई";
                }
                case "voice.gemini_tts:speak": {
                    String text = values.optString("text", "").trim();
                    if (text.isEmpty()) return "असफल: speak के लिए text खाली है";
                    final String speech = text;
                    final boolean cloudVoice = cloudApiActive() && geminiVoiceReady();
                    runOnUiThread(() -> speakAnswer(
                        speech, heartbeatChatRequestIds.incrementAndGet()));
                    return cloudVoice
                        ? "सफल: Gemini Natural Voice playback शुरू किया गया"
                        : "सफल: Android Device TTS playback शुरू किया गया (कोई cloud/API नहीं)";
                }
                case "voice.gemini_tts:preview": {
                    String voice = values.optString("voice",
                        selectedGeminiVoice());
                    final String voiceId = voice;
                    runOnUiThread(() -> previewGeminiVoiceOnDevice(voiceId));
                    return "सफल: voice preview शुरू किया गया";
                }
                case "voice.gemini_tts:pause": {
                    runOnUiThread(this::pauseGeminiAnswerPlayback);
                    return "सफल: playback pause किया गया";
                }
                case "voice.gemini_tts:resume": {
                    runOnUiThread(this::resumeGeminiAnswerPlayback);
                    return "सफल: playback resume किया गया";
                }
                case "voice.gemini_tts:stop": {
                    runOnUiThread(this::stopGeminiAnswerPlayback);
                    return "सफल: playback बंद किया गया";
                }
                case "voice.android_tts:speak": {
                    String text = values.optString("text", "").trim();
                    if (text.isEmpty()) return "असफल: speak के लिए text खाली है";
                    if (!prefs.getBoolean("android_tts_fallback", false)) {
                        return "असफल: Android TTS fallback OFF है; Settings → Voice में ON करें";
                    }
                    final String speech = text;
                    runOnUiThread(() -> speakWithAndroidTts(
                        speech, heartbeatChatRequestIds.incrementAndGet()));
                    return "सफल: Android TTS playback शुरू किया गया";
                }
                case "voice.android_tts:stop": {
                    runOnUiThread(() -> {
                        if (tts != null) tts.stop();
                    });
                    return "सफल: Android TTS बंद किया गया";
                }
                case "ai.model_catalog:list_models": {
                    java.util.List<GeminiModelCatalog.Model> models =
                        discoveredTextModels;
                    if (models == null || models.isEmpty()) {
                        return "असफल: model सूची अभी load नहीं है; Models refresh करें";
                    }
                    StringBuilder names = new StringBuilder();
                    for (GeminiModelCatalog.Model model : models) {
                        if (names.length() > 0) names.append(", ");
                        names.append(model.id);
                    }
                    return "सफल: " + models.size() + " text models — " + names;
                }
                case "ai.model_catalog:select_model": {
                    String model = DeviGeminiClient.normalizeModel(
                        values.optString("model", ""));
                    java.util.List<GeminiModelCatalog.Model> models =
                        discoveredTextModels;
                    boolean found = false;
                    if (models != null) {
                        for (GeminiModelCatalog.Model item : models) {
                            if (item.id.equals(model)) found = true;
                        }
                    }
                    if (!found) {
                        return "असफल: '" + model + "' loaded model सूची में नहीं है";
                    }
                    prefs.edit().putString("gemini_model", model).apply();
                    geminiConnectionVerified = false;
                    sendGeminiState("Model चुना गया: " + model);
                    return "सफल: model चुना गया — " + model;
                }
                case "battery.optimization:status": {
                    return batteryUnrestricted()
                        ? "सफल: battery optimization unrestricted है"
                        : "सफल: battery exemption अभी नहीं है";
                }
                case "battery.optimization:request_exemption": {
                    runOnUiThread(this::requestBatteryExemptionInternal);
                    return "सफल: system battery dialog खोला गया; user approval जरूरी है";
                }
                case "notifications.access:status": {
                    return "सफल: permission "
                        + (notificationsPermissionGranted() ? "granted" : "denied")
                        + ", listener access "
                        + (notificationListenerAccessGranted()
                            ? "granted" : "denied");
                }
                case "notifications.access:open_settings": {
                    runOnUiThread(this::openNotificationSettings);
                    return "सफल: notification settings खोली गईं";
                }
                case "wakeword.hindi:status": {
                    return "सफल: wake word "
                        + (prefs.getBoolean("wake_word_enabled", false)
                            ? "enabled" : "disabled");
                }
                case "engine.antigem:status":
                case "files.workspace:list":
                case "files.workspace:read":
                case "files.workspace:write":
                case "files.workspace:create":
                case "files.workspace:delete":
                case "files.workspace:rename":
                case "files.workspace:patch":
                case "files.workspace:search":
                case "projects.workspace:list_projects":
                case "projects.workspace:create_project":
                case "terminal.shell:run_command": {
                    return handleAntiGemTool(id, act, values);
                }
                default:
                    return "असफल: इस action का executor इस build में नहीं है";
            }
        } catch (Exception error) {
            return "असफल: " + geminiErrorMessage(error);
        }
    }

    /**
     * Executes real AntiGem engine tools. Files are restricted to the app
     * workspace; the shell is the Android app sandbox shell.
     */
    private String handleAntiGemTool(String id, String act, JSONObject values) {
        if (antiGemEngine == null) {
            return "असफल: AntiGem engine initialize नहीं हुआ";
        }
        try {
            switch (id + ":" + act) {
                case "engine.antigem:status": {
                    return "सफल: " + antiGemEngine.statusText()
                        + "\nworkspace: " + antiGemEngine.workspacePath()
                        + "\ndevice shell: " + (AntiGemEngine.deviceShellAvailable()
                            ? "/system/bin/sh" : "missing");
                }
                case "files.workspace:list": {
                    String raw = antiGemEngine.fileList(
                        values.optString("path", ""));
                    return "सफल: workspace list\n" + summarizeWorkspaceTree(raw);
                }
                case "files.workspace:read": {
                    String path = values.optString("path", "").trim();
                    if (path.isEmpty()) return "असफल: path जरूरी है";
                    String content = antiGemEngine.fileRead(path);
                    return "सफल: " + path + "\n" + truncateToolText(content, 12000);
                }
                case "files.workspace:write": {
                    String path = values.optString("path", "").trim();
                    if (path.isEmpty()) return "असफल: path जरूरी है";
                    if (!values.has("content")) {
                        return "असफल: content field जरूरी है";
                    }
                    boolean overwrite = false;
                    try {
                        overwrite = antiGemEngine.resolveInWorkspace(path).isFile();
                    } catch (Exception ignored) { }
                    if (overwrite && !requestFileOperationConsent(
                            "मौजूदा फाइल overwrite",
                            path,
                            "नई content: " + values.optString("content", "").length()
                                + " chars",
                            currentToolCancel.get())) {
                        return "असफल: user ने मौजूदा फाइल overwrite की अनुमति नहीं दी";
                    }
                    return "सफल: " + antiGemEngine.fileWrite(
                        path, values.optString("content", ""));
                }
                case "files.workspace:create": {
                    String path = values.optString("path", "").trim();
                    if (path.isEmpty()) return "असफल: path जरूरी है";
                    boolean dir = values.optBoolean("directory",
                        values.optBoolean("isDir", false));
                    return "सफल: " + antiGemEngine.fileCreate(path, dir);
                }
                case "files.workspace:delete": {
                    String path = values.optString("path", "").trim();
                    if (path.isEmpty()) return "असफल: path जरूरी है";
                    if (!requestFileOperationConsent(
                            "फाइल/folder delete", path, "यह action पूर्ववत नहीं होगा",
                            currentToolCancel.get())) {
                        return "असफल: user ने delete की अनुमति नहीं दी";
                    }
                    return "सफल: " + antiGemEngine.fileDelete(path);
                }
                case "files.workspace:rename": {
                    String path = values.optString("path", "").trim();
                    String newPath = values.optString("newPath", "").trim();
                    if (path.isEmpty() || newPath.isEmpty()) {
                        return "असफल: path और newPath जरूरी हैं";
                    }
                    if (!requestFileOperationConsent(
                            "फाइल/folder rename", path,
                            "नया path: " + newPath, currentToolCancel.get())) {
                        return "असफल: user ने rename की अनुमति नहीं दी";
                    }
                    return "सफल: " + antiGemEngine.fileRename(path, newPath);
                }
                case "files.workspace:patch": {
                    String path = values.optString("path", "").trim();
                    if (path.isEmpty()) return "असफल: path जरूरी है";
                    if (!values.has("startLine") || !values.has("endLine")) {
                        return "असफल: startLine और endLine जरूरी हैं";
                    }
                    if (!requestFileOperationConsent(
                            "फाइल patch",
                            path,
                            "lines " + values.optInt("startLine", 1) + "–"
                                + values.optInt("endLine", 1) + ", replacement "
                                + values.optString("replacement", "").length()
                                + " chars",
                            currentToolCancel.get())) {
                        return "असफल: user ने patch की अनुमति नहीं दी";
                    }
                    return "सफल: " + antiGemEngine.filePatch(
                        path,
                        values.optInt("startLine", 1),
                        values.optInt("endLine", 1),
                        values.optString("replacement", ""));
                }
                case "files.workspace:search": {
                    String query = values.optString("query", "").trim();
                    if (query.isEmpty()) return "असफल: query जरूरी है";
                    String raw = antiGemEngine.fileSearch(query);
                    return "सफल: search results\n" + truncateToolText(raw, 8000);
                }
                case "projects.workspace:list_projects": {
                    String raw = antiGemEngine.projectList();
                    return "सफल: projects\n" + truncateToolText(raw, 8000);
                }
                case "projects.workspace:create_project": {
                    String name = values.optString("name", "").trim();
                    if (name.isEmpty()) return "असफल: project name जरूरी है";
                    return "सफल: " + antiGemEngine.projectCreate(
                        name, values.optString("template", "web"));
                }
                case "terminal.shell:run_command": {
                    String command = values.optString("command", "").trim();
                    if (command.isEmpty()) return "असफल: command जरूरी है";
                    long timeout = values.optLong("timeoutMs", 15000L);
                    if (timeout <= 0) timeout = 15000L;
                    if (timeout > 60000L) timeout = 60000L;
                    DeviToolOrchestrator.CancellationSignal cancel =
                        currentToolCancel.get();
                    if (!requestShellConsent(command, timeout, cancel)) {
                        return "असफल: user ने shell command की अनुमति नहीं दी (या consent dialog timeout हो गया)";
                    }
                    return "सफल: " + antiGemEngine.shellRun(
                        command, timeout,
                        () -> cancel != null && cancel.isCancelled());
                }
                default:
                    return "असफल: AntiGem action registered नहीं है";
            }
        } catch (Exception error) {
            return "असफल: " + geminiErrorMessage(error);
        }
    }

    /**
     * Shows a real Android confirmation dialog before one shell command runs.
     * Any model/payload-supplied "consent" flag is ignored: only an explicit
     * "Allow once" tap by the user grants permission for this command.
     */
    /**
     * Real user confirmation for sensitive workspace file operations
     * (delete, rename, patch, overwriting an existing file). Creation and
     * reads stay prompt-free. Model-supplied consent is never consulted.
     */
    private boolean requestFileOperationConsent(String operation, String path,
                                                String detail,
                                                DeviToolOrchestrator.CancellationSignal cancel) {
        String safePath = path == null ? "" : path.trim();
        if (safePath.length() > 600) safePath = safePath.substring(0, 600) + "…";
        String extra = detail == null ? "" : detail.trim();
        if (extra.length() > 600) extra = extra.substring(0, 600) + "…";
        return requestUserConsent(
            "फाइल operation की अनुमति?",
            "AntiGem engine workspace में यह operation करना चाहता है:\n\n"
                + operation + "\npath: " + safePath
                + (extra.isEmpty() ? "" : "\n" + extra)
                + "\n\nयह operation सिर्फ app workspace के अंदर चलेगा।",
            cancel,
            "Allow once"
        );
    }

    private boolean requestShellConsent(String command, long timeoutMs) {
        return requestShellConsent(command, timeoutMs, null);
    }

    private boolean requestShellConsent(String command, long timeoutMs,
                                        DeviToolOrchestrator.CancellationSignal cancel) {
        String raw = command == null ? "" : command.trim();
        if (raw.length() > 1200) raw = raw.substring(0, 1200) + "\n…(truncated)";
        return requestUserConsent(
            "Shell command चलाने की अनुमति?",
            "AntiGem engine इस command को app sandbox में "
                + "/system/bin/sh -c से चलाना चाहता है:\n\n"
                + raw + "\n\nTimeout: " + timeoutMs
                + " ms\n\nयह command इसी device पर app की अनुमतियों से चलेगी।",
            cancel,
            "Allow once"
        );
    }

    /**
     * Blocking wrapper around a real Android AlertDialog. Must be called from
     * a background thread. Returns true only when the user taps the positive
     * button; denial, back/cancel, timeout and request cancellation all fail
     * closed. Dismisses the dialog cleanly on cancellation or destroy.
     */
    private boolean requestUserConsent(String title, String message,
                                       DeviToolOrchestrator.CancellationSignal cancel,
                                       String positiveLabel) {
        if (isFinishing() || isDestroyed()
                || (cancel != null && cancel.isCancelled())) {
            return false;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean granted = new AtomicBoolean(false);
        final AlertDialog[] dialogRef = new AlertDialog[1];

        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()
                    || (cancel != null && cancel.isCancelled())) {
                latch.countDown();
                return;
            }
            try {
                AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton(positiveLabel == null ? "Allow" : positiveLabel,
                        (d, w) -> granted.set(true))
                    .setNegativeButton("Deny", (d, w) -> { })
                    .setOnDismissListener(d -> latch.countDown())
                    .create();
                dialog.setCanceledOnTouchOutside(false);
                dialogRef[0] = dialog;
                pendingConsentDialogs.add(dialog);
                dialog.show();
            } catch (Exception error) {
                latch.countDown();
            }
        });

        boolean allowed = false;
        long deadline = System.currentTimeMillis() + 60_000L;
        try {
            while (System.currentTimeMillis() < deadline) {
                if (latch.await(250, TimeUnit.MILLISECONDS)) {
                    allowed = granted.get();
                    break;
                }
                if ((cancel != null && cancel.isCancelled())
                        || isFinishing() || isDestroyed()) {
                    runOnUiThread(() -> {
                        AlertDialog dialog = dialogRef[0];
                        if (dialog != null) {
                            try { dialog.dismiss(); } catch (Exception ignored) { }
                        }
                    });
                    break;
                }
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } finally {
            runOnUiThread(() -> {
                AlertDialog dialog = dialogRef[0];
                if (dialog != null) {
                    pendingConsentDialogs.remove(dialog);
                    try {
                        if (dialog.isShowing()) dialog.dismiss();
                    } catch (Exception ignored) { }
                }
            });
        }
        if (cancel != null && cancel.isCancelled()) return false;
        return allowed;
    }

    private void dismissPendingShellConsent() {
        java.util.List<AlertDialog> copy;
        synchronized (pendingConsentDialogs) {
            copy = new ArrayList<>(pendingConsentDialogs);
            pendingConsentDialogs.clear();
        }
        for (AlertDialog dialog : copy) {
            if (dialog == null) continue;
            try { dialog.dismiss(); } catch (Exception ignored) { }
        }
    }

    /**
     * One-time real consent prompt shown when Cloud routing is blocked only
     * because consent flags are missing. Runs on the calling background
     * thread. On Allow both Cloud and Paid-API consent are saved so the
     * request can continue; Deny/cancel leaves the route blocked.
     */
    private boolean ensureCloudConsentForRoute(DeviCentralMind.Decision decision,
                                               DeviToolOrchestrator.CancellationSignal cancel) {
        if (decision == null || !decision.needsCloudConsent()) return true;
        boolean allowed = requestUserConsent(
            "Cloud और Gemini API की अनुमति?",
            "यह request आपकी saved Gemini API key से Google Gemini API "
                + "(generativelanguage.googleapis.com) पर भेजी जाएगी। "
                + "आपका संदेश, ज़रूरत पर image और tool results भेजे जा सकते हैं।\n\n"
                + "Paid API consent का अर्थ: आपके Gemini API plan/quota के अनुसार "
                + "Google आपसे charges ले सकता है।\n\n"
                + "Allow दबाने पर Cloud use और Paid API दोनों consent ON होंगी; "
                + "इन्हें Settings → AI & API या Privacy से कभी भी OFF कर सकते हैं।",
            cancel,
            "Allow"
        );
        if (allowed) {
            prefs.edit()
                .putBoolean("cloud_use_consent", true)
                .putBoolean("paid_api_consent", true)
                .apply();
            sendGeminiState("Cloud और Paid API consent ON हो गई।");
            return true;
        }
        sendGeminiState("Cloud consent नहीं दी गई; request रोक दी गई।");
        return false;
    }

    private JSONObject buildConsentJson() {
        try {
            return new JSONObject()
                .put("cloud", prefs.getBoolean("cloud_use_consent", false))
                .put("paid", prefs.getBoolean("paid_api_consent", false))
                .put("cloudApiEnabled", cloudApiEnabled())
                .put("cloudActive", cloudApiActive());
        } catch (Exception error) {
            return new JSONObject();
        }
    }

    private static String summarizeWorkspaceTree(String raw) {
        try {
            JSONArray array = new JSONArray(raw);
            if (array.length() == 0) return "(workspace खाली है)";
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < array.length(); i++) {
                JSONObject node = array.optJSONObject(i);
                if (node == null) continue;
                String name = node.optString("name", "?");
                boolean isDir = node.optBoolean("isDir", false);
                long size = node.optLong("size", 0L);
                text.append(isDir ? "[dir]  " : "[file] ")
                    .append(name)
                    .append(isDir ? "/" : " (" + size + " bytes)")
                    .append('\n');
                if (text.length() > 8000) {
                    text.append("…(list truncated)");
                    break;
                }
            }
            return text.length() == 0 ? "(कोई entry नहीं)" : text.toString().trim();
        } catch (Exception error) {
            return truncateToolText(raw, 8000);
        }
    }

    private static String truncateToolText(String value, int max) {
        if (value == null) return "";
        if (value.length() <= max) return value;
        return value.substring(0, max) + "\n…(truncated)";
    }

    private void openNotificationSettings() {
        try {
            Intent intent = new Intent(
                android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(
                android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Notification settings नहीं खुलीं।",
                Toast.LENGTH_SHORT).show();
        }
    }

    private void sendGeminiState(String note) {
        runOnUiThread(() -> {
            try {
                String json = buildGeminiStateJson(note);
                heartbeatEvaluate("window.deviGeminiEvent && window.deviGeminiEvent("
                    + JSONObject.quote(json) + ")");
            } catch (Exception ignored) { }
        });
    }

    private void sendGeminiMessage(String text, boolean error) {
        runOnUiThread(() -> {
            try {
                JSONObject data = new JSONObject()
                    .put("type", "message")
                    .put("text", text == null ? "" : text)
                    .put("error", error);
                heartbeatEvaluate("window.deviGeminiEvent && window.deviGeminiEvent("
                    + JSONObject.quote(data.toString()) + ")");
            } catch (Exception ignored) { }
        });
    }

    private String buildGeminiStateJson(String note) throws Exception {
        JSONObject data = new JSONObject();
        data.put("type", "state");
        data.put("keySaved", !savedGeminiKey().isEmpty());
        data.put("consent", buildConsentJson());
        data.put("cloudApiEnabled", cloudApiEnabled());
        data.put("cloudActive", cloudApiActive());
        data.put("model", savedGeminiModel());
        data.put("chatStatus", geminiApiStatusText());
        data.put("voiceStatus", liveVoiceStatusText());
        data.put("testRunning", geminiTestRunning.get());
        data.put("testPhase", geminiTestPhase);
        data.put("testFailed", geminiTestFailed);
        data.put("testDurationMs", geminiTestDurationMs);
        data.put("appVersion", "3.6.2-gemini (43)");

        // Free / no-API-key local model status (loopback only).
        data.put("localModelEnabled", localModelEnabled());
        data.put("localModelEndpoint", localModelClient == null
            ? "http://127.0.0.1:8080" : localModelClient.endpoint());
        data.put("localModelName", prefs.getString("local_model_name", ""));
        data.put("localModelVerified", localModelVerified);
        data.put("localModelTestRunning", localModelTestRunning);
        data.put("localModelTestError", localModelTestError);
        data.put("localModelTestDurationMs", localModelTestDurationMs);
        data.put("localTtsStatus", ttsReady
            ? "Available · Android device TTS (offline)"
            : "Pending · Android TTS initializing");
        JSONArray localModels = new JSONArray();
        java.util.List<String> localList = discoveredLocalModels;
        if (localList != null) {
            for (String id : localList) localModels.put(id);
        }
        data.put("localModels", localModels);
        try {
            data.put("localTokenSaved",
                !secretStore.get("local_mind_token").isEmpty());
        } catch (Exception ignored) {
            data.put("localTokenSaved", false);
        }
        data.put("localAiStatus", localAiStatusText());
        if (note != null) data.put("note", note);

        JSONArray models = new JSONArray();
        java.util.List<GeminiModelCatalog.Model> list = discoveredTextModels;
        if (list != null) {
            for (GeminiModelCatalog.Model item : list) {
                models.put(new JSONObject()
                    .put("id", item.id)
                    .put("name", item.readableName())
                    .put("capabilities", modelCapabilityLabel(item))
                    .put("access", "Listed for this API key")
                    .put("tier", "Account-dependent (API does not expose tier)"));
            }
        }
        data.put("models", models);

        JSONArray voices = new JSONArray();
        java.util.List<GeminiVoiceCatalog.Voice> voiceList = discoveredVoices;
        boolean liveVoices = voiceList != null && !voiceList.isEmpty();
        if (liveVoices) {
            for (GeminiVoiceCatalog.Voice voice : voiceList) {
                voices.put(new JSONObject()
                    .put("id", voice.id)
                    .put("name", voice.readableName())
                    .put("language", voice.languageCode)
                    .put("detail", voice.detailLabel())
                    .put("type", voice.type));
            }
        } else {
            for (String name : GeminiVoiceCatalog.DOCUMENTED_PREBUILT_VOICES) {
                voices.put(new JSONObject()
                    .put("id", name)
                    .put("name", name)
                    .put("language", "")
                    .put("detail", "Documented prebuilt voice")
                    .put("type", "prebuilt"));
            }
        }
        data.put("voices", voices);
        data.put("voiceSource", liveVoices ? "live" : "documented");
        data.put("selectedVoice", prefs.getString("gemini_tts_voice", ""));
        data.put("voiceStatus", geminiTtsStatusText());
        data.put("autoVoice", prefs.getBoolean("auto_voice_enabled", true));
        data.put("androidTtsFallback",
            prefs.getBoolean("android_tts_fallback", false));

        java.util.List<DeviToolRegistry.Tool> registryTools =
            DeviToolRegistry.build(toolEnvironment());
        int availableTools = 0;
        for (DeviToolRegistry.Tool tool : registryTools) {
            if (tool.available) availableTools++;
        }
        data.put("tools", DeviToolRegistry.toJson(registryTools));
        data.put("toolContext", DeviToolRegistry.aiContext(registryTools));
        data.put("toolsTotal", registryTools.size());
        data.put("toolsAvailable", availableTools);
        data.put("battery", new JSONObject()
            .put("unrestricted", batteryUnrestricted())
            .put("status", batteryUnrestricted()
                ? "Available · unrestricted"
                : "Available · exemption pending"));
        data.put("notifications", new JSONObject()
            .put("permission", notificationsPermissionGranted())
            .put("listenerAccess", notificationListenerAccessGranted()));
        data.put("weather", new JSONObject()
            .put("provider", "Open-Meteo")
            .put("manualCity", prefs.getString("weather_manual_city", ""))
            .put("manualLat", prefs.getString("weather_manual_lat", ""))
            .put("manualLon", prefs.getString("weather_manual_lon", "")));
        data.put("internet", internetAvailable());

        JSONArray features = new JSONArray();
        features.put(featureJson("Chat (WebView)", geminiApiStatusText(), "chat"));
        features.put(featureJson("Live Voice", liveVoiceStatusText(), "voice"));
        features.put(featureJson("Voice Assistant", liveVoiceStatusText(), "voice"));
        features.put(featureJson("Scan (camera)", cameraPermissionGranted()
            ? "Connected · Camera permission"
            : "Pending · Camera permission", "scan"));
        features.put(featureJson("Location queries", locationStatusText(),
            "permission:location"));
        features.put(featureJson("Weather card", hasLocationPermission()
            ? "Connected · Location permission"
            : "Pending · Location permission", "permission:location"));
        features.put(featureJson("Calendar", "Connected · Local calendar", "home"));
        features.put(featureJson("Persona / Mode", "Connected · Local preference", "home"));
        features.put(featureJson("Language toggle", "Connected · Hindi/English", "home"));
        features.put(featureJson("Mind / Memory", "Connected · Local memory", "mind"));
        features.put(featureJson("Wake Word", wakeWordStatusText(),
            "permission:microphone"));
        features.put(featureJson("Gemini Cloud TTS", geminiTtsStatusText(), "gemini"));
        features.put(featureJson("Chat attachments",
            "Pending · Picker only; Gemini upload बाकी", "chat"));
        features.put(featureJson("AI Girl interface",
            "Pending · नया screen नहीं है", "none"));
        features.put(featureJson("Terminal (Termux)",
            "Pending · नया integration नहीं है", "none"));
        features.put(featureJson("Local AI", localAiStatusText(), "none"));
        features.put(featureJson("Notifications", notificationsPermissionGranted()
            ? "Connected · Notification access"
            : "Pending · Notification access", "permission:notifications"));
        features.put(featureJson("Heartbeat UI", "Connected · WebView Home", "home"));
        features.put(featureJson("Settings", "Connected · Single in-app page", "settings"));
        data.put("features", features);

        data.put("permissions", new JSONObject()
            .put("microphone", micPermissionGranted() ? "granted" : "denied")
            .put("camera", cameraPermissionGranted() ? "granted" : "denied")
            .put("location", hasLocationPermission() ? "granted" : "denied")
            .put("notifications", notificationsPermissionGranted()
                ? "granted" : "denied"));

        return data.toString();
    }

    private JSONObject featureJson(String name, String statusText) throws Exception {
        return featureJson(name, statusText, "none");
    }

    private JSONObject featureJson(String name, String statusText,
                                   String action) throws Exception {
        return new JSONObject()
            .put("name", name)
            .put("status", statusText)
            .put("action", action);
    }

    private boolean notificationsPermissionGranted() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        try {
            android.app.NotificationManager manager =
                (android.app.NotificationManager)
                    getSystemService(NOTIFICATION_SERVICE);
            return manager != null && manager.areNotificationsEnabled();
        } catch (Exception e) {
            return false;
        }
    }





















    private void buildHeartbeatPage() {
        heartbeatPage = new LinearLayout(this);
        heartbeatPage.setOrientation(LinearLayout.VERTICAL);
        heartbeatPage.setBackgroundColor(Color.WHITE);

        heartbeatWebView = new WebView(this);
        WebSettings heartbeatSettings = heartbeatWebView.getSettings();
        heartbeatSettings.setJavaScriptEnabled(true);
        heartbeatSettings.setDomStorageEnabled(true);
        heartbeatSettings.setAllowFileAccess(true);
        heartbeatSettings.setAllowContentAccess(false);
        heartbeatSettings.setAllowFileAccessFromFileURLs(false);
        heartbeatSettings.setAllowUniversalAccessFromFileURLs(false);
        heartbeatSettings.setGeolocationEnabled(true);

        heartbeatWebView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(
                WebView view, WebResourceRequest request
            ) {
                android.net.Uri uri = request.getUrl();
                String path = uri.getPath();
                boolean localHeartbeat =
                    "file".equalsIgnoreCase(uri.getScheme())
                    && path != null
                    && path.startsWith("/android_asset/heartbeat/");

                return !localHeartbeat;
            }

            @Override
            public boolean shouldOverrideUrlLoading(
                WebView view, String url
            ) {
                return url == null
                    || !url.startsWith(
                        "file:///android_asset/heartbeat/"
                    );
            }
        });

        heartbeatWebView.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(
                    String origin,
                    android.webkit.GeolocationPermissions.Callback callback) {
                boolean localOrigin = origin == null
                    || origin.startsWith("file://");
                callback.invoke(origin, localOrigin, false);
            }
        });

        heartbeatWebView.addJavascriptInterface(
            new HeartbeatJavascriptBridge(), "HeartbeatChat");

        heartbeatWebView.loadUrl(
            "file:///android_asset/heartbeat/index.html"
        );

        heartbeatPage.addView(heartbeatWebView,
            new LinearLayout.LayoutParams(-1, 0, 1f));

        pageHost.addView(heartbeatPage,
            new FrameLayout.LayoutParams(-1, -1));
    }






















    // Chat-only floating shortcuts: drag using the small grip.






    private void initSpeechAndTts() {
        tts = new TextToSpeech(this, result -> {
            if (result == TextToSpeech.SUCCESS) {
                String languageTag = prefs.getString("devi_language", "hi-IN");
                int language = tts.setLanguage("en-US".equals(languageTag)
                    ? Locale.US : new Locale("hi", "IN"));
                tts.setSpeechRate(prefs.getFloat("tts_speech_rate", 1f));
                ttsReady = language != TextToSpeech.LANG_MISSING_DATA &&
                           language != TextToSpeech.LANG_NOT_SUPPORTED;
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) {
                        runOnUiThread(() -> {
                            if (isCurrentVoiceUtterance(id)) {
                                scheduleVoiceListening(voiceSessionId, 500);
                            }
                        });
                    }
                    @Override public void onError(String id) {
                        runOnUiThread(() -> {
                            if (isCurrentVoiceUtterance(id)) {
                                status.setText("आवाज चलाने में समस्या हुई। फिर सुन रही हूँ...");
                                scheduleVoiceListening(voiceSessionId, 1000);
                            }
                        });
                    }
                });
            }
        });
    }

    private boolean isCurrentVoiceUtterance(String id) {
        if (id == null || !id.startsWith("devi_answer_")) return false;
        try {
            int sessionId = Integer.parseInt(
                id.substring("devi_answer_".length())
            );
            return voiceLive && sessionId == voiceSessionId;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private String loadProviderSecret(String name) {
        String encrypted = secretStore.get(name);
        if (!encrypted.isEmpty()) return encrypted;
        String legacy = prefs.getString(name, "");
        if (!legacy.isEmpty() && secretStore.put(name, legacy)) {
            prefs.edit().remove(name).apply();
        }
        return legacy;
    }









    private String readAssetText(String name) {
        try (InputStream in = getAssets().open(name); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[2048]; int n; while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) { return "You are Devi, a helpful and truthful assistant. Never invent facts."; }
    }















    private boolean geminiKeyReady() {
        return !savedGeminiKey().isEmpty();
    }

    private String geminiApiStatusText() {
        if (!cloudApiEnabled()) {
            return "OFF · Cloud/API master switch बंद है";
        }
        if (geminiTestRunning.get()) {
            String phase = geminiTestPhase == null || geminiTestPhase.trim().isEmpty()
                ? "जाँच" : geminiTestPhase;
            return "Testing · " + phase;
        }
        if (!geminiKeyReady()) return "Pending · Gemini API key सेव नहीं है";
        if (geminiTestFailed) return "Unavailable · Test असफल, दोबारा Test करें";
        if (!geminiConnectionVerified) return "Pending · Key saved, Test बाकी";
        return "Connected · " + savedGeminiModel();
    }

    private boolean micPermissionGranted() {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean cameraPermissionGranted() {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private String liveVoiceStatusText() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            return "Not working · Speech Recognition unavailable";
        }
        if (!micPermissionGranted()) return "Pending · Microphone permission";
        if (!cloudApiEnabled()) {
            if (localModelEnabled()) return "Connected · Android STT + Local AI + Device TTS";
            return "Pending · Cloud/API OFF (Local AI या Cloud ON करें)";
        }
        if (!prefs.getBoolean("cloud_use_consent", false)) {
            return "Pending · Cloud consent";
        }
        if (!prefs.getBoolean("paid_api_consent", false)) {
            return "Pending · Paid API consent";
        }
        if (!geminiKeyReady()) return "Pending · Gemini API key";
        if (!geminiConnectionVerified) return geminiTestFailed
            ? "Unavailable · Gemini test failed, दोबारा Test करें"
            : "Pending · Gemini key saved, Test बाकी";
        String voice = prefs.getString("gemini_tts_voice", "");
        if (geminiTtsVerified && voice != null && !voice.trim().isEmpty()) {
            return "Connected · Android STT + Gemini AI + Gemini TTS";
        }
        return "Connected · Android STT + Gemini AI + Android TTS fallback";
    }

    private String locationStatusText() {
        return hasLocationPermission()
            ? "Connected · Native location permission"
            : "Pending · Location permission";
    }







    private String wakeWordStatusText() {
        if (!prefs.getBoolean("wake_word_enabled", false)) {
            return "Pending · Wake Word बंद है";
        }
        if (!micPermissionGranted()) return "Pending · Microphone permission";
        return "Connected · Wake Word सेव है";
    }

    private String geminiTtsStatusText() {
        String voice = prefs.getString("gemini_tts_voice", "");
        if (!cloudApiEnabled()) {
            return localModelEnabled()
                ? "OFF · Cloud/API बंद · Local AI + Device TTS"
                : "OFF · Cloud/API बंद · Android TTS उपलब्ध";
        }
        if (!geminiKeyReady()) return "Pending · Gemini API key";
        if (voice == null || voice.trim().isEmpty()) {
            return "Pending · Natural voice चुनें";
        }
        if (!geminiTtsVerified) return "Pending · Voice saved, Preview बाकी";
        return "Connected · Gemini TTS · " + voice;
    }

    private String modelCapabilityLabel(GeminiModelCatalog.Model model) {
        StringBuilder out = new StringBuilder();
        appendCapability(out, GeminiModelCatalog.supportsTask(
            model, GeminiModelCatalog.Task.TEXT_CHAT), "Text chat");
        appendCapability(out, GeminiModelCatalog.supportsTask(
            model, GeminiModelCatalog.Task.TEXT_TO_SPEECH), "TTS / audio");
        appendCapability(out, GeminiModelCatalog.supportsTask(
            model, GeminiModelCatalog.Task.IMAGE_GENERATION), "Image");
        appendCapability(out, GeminiModelCatalog.supportsTask(
            model, GeminiModelCatalog.Task.EMBEDDING), "Embedding");
        appendCapability(out, model.supports("countTokens"), "Token count");
        return out.length() == 0 ? "Other" : out.toString();
    }

    private void appendCapability(StringBuilder out, boolean enabled, String name) {
        if (!enabled) return;
        if (out.length() > 0) out.append(" · ");
        out.append(name);
    }

    private String localAiStatusText() {
        if (!localModelEnabled()) {
            return "Not connected · Local AI बंद है (free, no API key)";
        }
        if (localModelTestRunning) {
            return "Testing · Local endpoint " + localModelClient.endpoint();
        }
        if (localModelVerified) {
            String sec = String.format(Locale.US, "%.1fs",
                localModelTestDurationMs / 1000.0);
            return "Connected · Local AI " + localModelClient.endpoint()
                + " · reply OK " + sec + " · Device TTS";
        }
        if (!localModelTestError.isEmpty()) {
            return "Unavailable · Local endpoint fail: " + localModelTestError;
        }
        return "Pending · Local endpoint सेट है, Test बाकी";
    }









    /** Built-in choices shown without any network call. */






































    private void toggleVoiceLive() {
        if (voiceLive) {
            voiceLive = false;
            voiceSessionId++;
            refreshVoiceAssistantControls();
            voiceRetryCount = 0;
            if (speechRecognizer != null) {
                speechRecognizer.cancel();
                speechRecognizer.destroy();
                speechRecognizer = null;
            }
            if (tts != null) tts.stop();
            clearGeminiAnswerPlayback();
            status.setText("Voice Live बंद है।");
            return;
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.setText("इस फोन में Speech Recognition उपलब्ध नहीं है।");
            return;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                new String[]{Manifest.permission.RECORD_AUDIO},
                REQ_AUDIO_PERMISSION
            );
            return;
        }

        voiceRetryCount = 0;
        voiceSessionId++;
        voiceLive = true;
        refreshVoiceAssistantControls();
        status.setText("Voice Live चालू है। बोलिए...");
    }

      private void startVoiceListening() {
        if (!voiceLive) return;

        final int sessionId = voiceSessionId;
        final int attemptId = ++voiceAttemptId;

        try {
            if (speechRecognizer != null) {
                speechRecognizer.cancel();
                speechRecognizer.destroy();
                speechRecognizer = null;
            }

            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    if (voiceLive && sessionId == voiceSessionId
                            && attemptId == voiceAttemptId) {
                        runOnUiThread(() -> {
                            if (voiceLive && sessionId == voiceSessionId
                                    && attemptId == voiceAttemptId) {
                                status.setText("सुन रही हूँ... बोलिए");
                            }
                        });
                    }
                }

                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float rmsdB) { }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() { }

                @Override
                public void onError(int error) {
                    runOnUiThread(() -> {
                        if (!voiceLive || sessionId != voiceSessionId
                                || attemptId != voiceAttemptId) return;

                        voiceRetryCount++;
                        status.setText("आवाज नहीं मिली। फिर सुन रही हूँ...");

                        if (speechRecognizer != null) {
                            speechRecognizer.cancel();
                            speechRecognizer.destroy();
                            speechRecognizer = null;
                        }

                        scheduleVoiceListening(sessionId, 1000);
                    });
                }

                @Override
                public void onResults(Bundle results) {
                    if (!voiceLive || sessionId != voiceSessionId
                            || attemptId != voiceAttemptId) return;

                    ArrayList<String> matches = results.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    );

                    if (matches != null && !matches.isEmpty()
                            && !matches.get(0).trim().isEmpty()) {
                        voiceRetryCount = 0;
                        String spoken = matches.get(0).trim();
                        questionInput.setText(spoken);

                        // पुराने या duplicate result callbacks रोकें।
                        voiceAttemptId++;
                        sendQuestion(spoken);
                    } else {
                        voiceRetryCount++;
                        status.setText("आवाज समझ नहीं आई। फिर सुन रही हूँ...");
                        scheduleVoiceListening(sessionId, 900);
                    }
                }

                @Override public void onPartialResults(Bundle partialResults) { }
                @Override public void onEvent(int eventType, Bundle params) { }
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            );
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,
                prefs.getString("devi_language", "hi-IN"));
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);

            speechRecognizer.startListening(intent);

        } catch (Exception e) {
            if (voiceLive && sessionId == voiceSessionId
                    && attemptId == voiceAttemptId) {
                status.setText("Voice में समस्या। दोबारा कोशिश कर रही हूँ...");
                scheduleVoiceListening(sessionId, 1500);
            }
        }
    }

    private void scheduleVoiceListening(int sessionId, long delay) {
        final int scheduledAttemptId = voiceAttemptId;

        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (voiceLive && sessionId == voiceSessionId
                    && scheduledAttemptId == voiceAttemptId) {
                startVoiceListening();
            }
        }, delay);
    }

    private void sendQuestion(String question) {
        if (question == null || question.trim().isEmpty()) {
            status.setText("पहले सवाल लिखें या बोलें।");
            return;
        }
        DeviToolOrchestrator.CancellationSignal previous =
            activeRequestCancel.getAndSet(null);
        if (previous != null) previous.cancel();
        final DeviToolOrchestrator.CancellationSignal cancel =
            new DeviToolOrchestrator.CancellationSignal();
        activeRequestCancel.set(cancel);

        final String key = savedGeminiKey();
        final String selectedModel = savedGeminiModel();
        appendWebChatMessage("आप", question, false);
        questionInput.setText("");
        status.setText("Devi जवाब तैयार कर रही है...");
        final int requestVoiceSessionId = voiceSessionId;
        final boolean requestWasVoiceLive = voiceLive;
        final Bitmap imageToSend = selectedImage;
        selectedImage = null;
        photoPreview.setImageDrawable(null);
        photoPreview.setVisibility(View.GONE);

        executor.execute(() -> {
            try {
                DeviCentralMind.Decision mindDecision =
                    centralMind.decide(question, imageToSend != null);
                if (mindDecision.route == DeviCentralMind.Route.BLOCKED) {
                    if (mindDecision.needsCloudConsent()
                            && ensureCloudConsentForRoute(mindDecision, cancel)) {
                        mindDecision = centralMind.decide(
                            question, imageToSend != null);
                    }
                    if (mindDecision.route == DeviCentralMind.Route.BLOCKED) {
                        final String blocked = mindDecision.needsCloudConsent()
                            ? "Cloud consent नहीं दी गई; request नहीं भेजी गई।"
                            : mindDecision.reason
                                + "। अभी कोई डेटा Cloud पर नहीं भेजा गया। "
                                + "यदि यह सामान्य सवाल है तो Settings → AI & API में "
                                + "Cloud और Paid API consent ON करें।";
                        runOnUiThread(() -> status.setText(blocked));
                        appendWebChatMessage("Devi", blocked, true);
                        return;
                    }
                }

                if (mindDecision.route == DeviCentralMind.Route.LOCAL_RULE) {
                    final String localAnswer = mindDecision.localAnswer == null
                        ? "ठीक है।" : mindDecision.localAnswer;
                    try {
                        memoryDb.saveChat("आप", question, currentConversationId);
                        long answerId = memoryDb.saveChat(
                            "Devi", localAnswer, currentConversationId);
                        appendWebChatMessage("Devi", localAnswer, true,
                            String.valueOf(answerId));
                    } catch (Exception ignored) {
                        appendWebChatMessage("Devi", localAnswer, true);
                    }
                    runOnUiThread(() -> status.setText("स्थानीय उत्तर तैयार।"));
                    return;
                }

                String explicitMemoryFact = extractExplicitMemoryFact(question);
                String memorySaveNotice = "";

                if (explicitMemoryFact != null) {
                    if (containsSensitiveMemoryData(explicitMemoryFact)) {
                        memorySaveNotice =
                            "SECURITY NOTE: This memory request contained sensitive credentials. "
                            + "It was NOT saved. Do not claim it was remembered.";
                    } else {
                        try {
                            boolean pinnedMemory = isPinnedMemoryRequest(question);
                            memoryDb.remember(
                                explicitMemoryFact,
                                "explicit",
                                pinnedMemory ? 10 : 8,
                                pinnedMemory
                            );
                            memorySaveNotice = pinnedMemory
                                ? "SYSTEM NOTE: The user's explicit pinned memory request was saved."
                                : "SYSTEM NOTE: The user's explicit memory request was saved.";
                        } catch (Exception memoryWriteError) {
                            android.util.Log.e("DeviMemory",
                                "Explicit memory could not be saved",
                                memoryWriteError);
                            memorySaveNotice =
                                "SYSTEM NOTE: Memory saving failed. Do not claim it was saved.";
                        }
                    }
                }

                String memoryContext = "";
                try {
                    memoryContext = memoryDb.getRelevantContext(question, currentConversationId);
                } catch (Exception memoryReadError) {
                    android.util.Log.e("DeviMemory",
                        "Memory retrieval failed; continuing without memory",
                        memoryReadError);
                }

                if (!memorySaveNotice.isEmpty()) {
                    memoryContext += "\n\n" + memorySaveNotice;
                }

                try {
                    memoryDb.saveChat("आप", question, currentConversationId);
                } catch (Exception memorySaveError) {
                    android.util.Log.e("DeviMemory",
                        "User message could not be saved",
                        memorySaveError);
                }

                String answer = null;
                if (mindDecision.route == DeviCentralMind.Route.LOCAL_LLM) {
                    try {
                        String systemPrompt = readAssetText("devi_personality_master_prompt.txt")
                            + languageInstruction() + personalizationPrompt();
                        boolean pythonMemorySync = localMindClient.isPythonMindEndpoint()
                            && prefs.getBoolean("python_mind_memory_sync", false);
                        String localContext = memoryContext;
                        if (pythonMemorySync) {
                            int recentMarker = memoryContext.lastIndexOf("\nRECENT CONVERSATION:\n");
                            if (recentMarker >= 0) localContext = "Recent conversation from Devi SQLite:\n"
                                + memoryContext.substring(recentMarker + "\nRECENT CONVERSATION:\n".length());
                            int memoryCount = memoryDb.getMemoryCount();
                            for (int offset = 0; offset < memoryCount; offset += 64) {
                                localMindClient.syncAndroidMemories(memoryDb.exportMemoriesForMind(offset, 64));
                            }
                        }
                        answer = localModelClient.generate(systemPrompt + "\n\nLocal context: " + localContext,
                                question, 1536, 0.35f, currentConversationId);
                        if (answer == null || answer.trim().isEmpty()) {
                            throw new Exception("स्थानीय model ने खाली जवाब दिया");
                        }
                    } catch (Exception localError) {
                        boolean cloudAllowed =
                            cloudApiActive() && !key.isEmpty();
                        if (!cloudAllowed) {
                            throw localError;
                        }
                        // Explicit cloud consent + master ON + key exist:
                        // fall back to the tool-aware cloud orchestrator.
                        answer = null;
                    }
                }

                if (mindDecision.route == DeviCentralMind.Route.CLOUD
                        || mindDecision.route == DeviCentralMind.Route.LOCAL_LLM) {
                    if (answer == null) {
                        if (key.isEmpty()) {
                            final String message = "पहले Settings में Gemini API Key सेव करें।";
                            runOnUiThread(() -> status.setText(message));
                            appendWebChatMessage("Devi", message, true);
                            if (requestWasVoiceLive && voiceLive
                                    && requestVoiceSessionId == voiceSessionId) {
                                runOnUiThread(() -> scheduleVoiceListening(
                                    requestVoiceSessionId, 1200));
                            }
                            return;
                        }
                        String basePrompt = loadDeviMasterPrompt() + "\n\n"
                            + "नीचे तुम्हारी स्थानीय बातचीत की Memory है। इसे संदर्भ की तरह उपयोग करो; "
                            + "गलत या विरोधाभासी जानकारी को तथ्य मत मानो।\n" + memoryContext;
                        String imageData = imageToSend == null ? null : bitmapToBase64(imageToSend);
                        answer = runCloudVoiceOrchestration(
                            basePrompt, question, imageData, key, selectedModel,
                            cancel, requestVoiceSessionId);
                    }
                }

                if (answer == null || answer.trim().isEmpty()) {
                    throw new Exception("जवाब खाली रहा");
                }
                final String finalAnswer = answer.trim();
                final String finalSpokenAnswer = voiceMind.prepareForSpeechWithLocalModel(localModelClient, finalAnswer);

                long finalAnswerId = -1;
                try {
                    finalAnswerId = memoryDb.saveChat("Devi", finalAnswer, currentConversationId);
                } catch (Exception memorySaveError) {
                    android.util.Log.e("DeviMemory",
                        "Assistant response could not be saved",
                        memorySaveError);
                }

                final long savedAnswerId = finalAnswerId;
                runOnUiThread(() -> {
                    appendWebChatMessage("Devi", finalAnswer, true,
                        savedAnswerId > 0 ? String.valueOf(savedAnswerId)
                            : java.util.UUID.randomUUID().toString());
                    status.setText("जवाब मिल गया।");
                    boolean requestSessionStillCurrent =
                        !requestWasVoiceLive ||
                        (voiceLive && requestVoiceSessionId == voiceSessionId);

                    boolean autoRead = prefs.getBoolean("auto_voice_enabled", true);
                    if (requestSessionStillCurrent && (requestWasVoiceLive || autoRead)) {
                        String spokenAnswer = finalSpokenAnswer;
                        voiceMind.saveVoiceContext("last_delivery_at",
                            String.valueOf(System.currentTimeMillis()));
                        speakAnswer(spokenAnswer, requestVoiceSessionId);
                    } else if (requestWasVoiceLive && voiceLive
                            && requestVoiceSessionId == voiceSessionId) {
                        scheduleVoiceListening(requestVoiceSessionId, 500);
                    }
                });
            } catch (Exception e) {
                if (cancel.isCancelled()) return;
                String error = e.getMessage() == null ? "अज्ञात त्रुटि" : e.getMessage();
                runOnUiThread(() -> {
                    status.setText("त्रुटि: " + error);
                    appendWebChatMessage("Devi", "अभी जवाब नहीं मिल पाया: " + error, true);
                    if (requestWasVoiceLive && voiceLive
                            && requestVoiceSessionId == voiceSessionId) {
                        status.setText("जवाब नहीं मिला। Voice Live फिर से सुन रही हूँ...");
                        scheduleVoiceListening(requestVoiceSessionId, 1200);
                    }
                });
            } finally {
                activeRequestCancel.compareAndSet(cancel, null);
            }
        });
    }

    /**
     * Tool-aware native/voice cloud path. Uses the same orchestrator as
     * WebView chat so real AntiGem results are returned to Gemini and the
     * final answer reflects actual execution.
     */
    private String runCloudVoiceOrchestration(String baseSystemPrompt,
                                              String question, String imageData,
                                              String key, String model,
                                              DeviToolOrchestrator.CancellationSignal cancel,
                                              int requestVoiceSessionId)
            throws Exception {
        if (cancel != null && cancel.isCancelled()) {
            throw new Exception("अनुरोध रद्द किया गया।");
        }
        if (!cloudApiActive()) {
            throw new Exception("Cloud/API OFF या consent नहीं है; कोई Gemini request नहीं भेजी गई।");
        }
        String systemPrompt = baseSystemPrompt + "\n\n"
            + DeviToolRegistry.aiContext(
                DeviToolRegistry.build(toolEnvironment()));
        DeviToolOrchestrator.Listener listener =
            new DeviToolOrchestrator.Listener() {
                @Override public void onProgress(String message) {
                    runOnUiThread(() -> status.setText(message == null
                        ? "Tool चल रहा है..." : message));
                }
                @Override public void onToolResult(String toolId, String action,
                                                   DeviToolOrchestrator.ToolOutcome outcome) {
                    android.util.Log.i("DeviOrchestrator",
                        "voice tool=" + toolId + " action=" + action
                            + " ok=" + outcome.ok
                            + " consentDenied=" + outcome.consentDenied);
                    String note = (outcome.ok ? "✅ " : "⚠️ ")
                        + toolId + " › " + action;
                    runOnUiThread(() -> status.setText(note));
                }
            };
        DeviToolOrchestrator.Brain brain = (system, contents) -> {
            if (cancel != null && cancel.isCancelled()) {
                throw new Exception("अनुरोध रद्द किया गया।");
            }
            if (!cloudApiActive()) {
                throw new Exception("Cloud/API स्विच OFF हो गया; request रोक दी गई।");
            }
            return providerManager.generateConversation(key, model, system, contents);
        };
        DeviToolOrchestrator.ToolRunner runner = (toolId, action, params) -> {
            if (cancel != null && cancel.isCancelled()) {
                return DeviToolOrchestrator.ToolOutcome.cancelled("अनुरोध रद्द किया गया।");
            }
            currentToolCancel.set(cancel);
            String message;
            try {
                message = executeToolAction(toolId, action, params);
            } finally {
                currentToolCancel.remove();
            }
            if (cancel != null && cancel.isCancelled()) {
                return DeviToolOrchestrator.ToolOutcome.cancelled(
                    message == null || message.isEmpty()
                        ? "अनुरोध रद्द किया गया।" : message);
            }
            return DeviToolOrchestrator.ToolOutcome.fromToolMessage(message);
        };
        DeviToolOrchestrator.Result result = toolOrchestrator.run(
            systemPrompt, question, imageData, brain, runner, listener, cancel,
            DeviToolOrchestrator.DEFAULT_DEADLINE_MS);
        if (result.cancelled || (cancel != null && cancel.isCancelled())) {
            throw new Exception("अनुरोध रद्द किया गया।");
        }
        if (!result.ok) {
            throw new Exception(result.error.isEmpty()
                ? "Gemini request असफल" : result.error);
        }
        geminiConnectionVerified = true;
        StringBuilder finalText = new StringBuilder(result.answer);
        if (result.toolCalls > 0) {
            finalText.append("\n\n— Verified tool results —");
            for (DeviToolOrchestrator.ToolOutcome outcome : result.outcomes) {
                finalText.append('\n').append(outcome.ok ? "✅ " : "⚠️ ")
                    .append(truncateToolText(outcome.message, 800));
            }
        }
        return finalText.toString();
    }

    private String extractExplicitMemoryFact(String question) {
        if (question == null) return null;

        String trimmed = question.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);

        String[] prefixes = {
            "devi, इसे हमेशा याद रखना:",
            "देवी, इसे हमेशा याद रखना:",
            "इसे हमेशा याद रखना:",
            "हमेशा याद रखना:",
            "devi, याद रखना:",
            "देवी, याद रखना:",
            "याद रखना:",
            "इसे याद रखना:",
            "devi remember that:",
            "remember that:",
            "remember:"
        };

        for (String prefix : prefixes) {
            if (lower.startsWith(prefix)) {
                String fact = trimmed.substring(prefix.length()).trim();
                return fact.isEmpty() ? null : fact;
            }
        }
        return null;
    }

    private boolean isPinnedMemoryRequest(String question) {
        if (question == null) return false;

        String lower = question.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("devi, इसे हमेशा याद रखना:")
            || lower.startsWith("देवी, इसे हमेशा याद रखना:")
            || lower.startsWith("इसे हमेशा याद रखना:")
            || lower.startsWith("हमेशा याद रखना:");
    }

    private boolean containsSensitiveMemoryData(String fact) {
        String lower = fact.toLowerCase(Locale.ROOT);

        String[] sensitiveTerms = {
            "password", "पासवर्ड", "api key", "apikey",
            "secret", "token", "otp", "private key",
            "access key", "cvv", "credit card",
            "क्रेडिट कार्ड", "ओटीपी"
        };

        for (String term : sensitiveTerms) {
            if (lower.contains(term)) return true;
        }
        return false;
    }

    private String loadDeviMasterPrompt() {
        StringBuilder prompt = new StringBuilder();

        try (
            InputStream input = getAssets().open("devi_personality_master_prompt.txt");
            BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, "UTF-8")
            )
        ) {
            String line;
            while ((line = reader.readLine()) != null) {
                prompt.append(line).append("\n");
            }

            String result = prompt.toString().trim();
            if (!result.isEmpty()) {
                return result + languageInstruction() + personalizationPrompt();
            }
        } catch (Exception e) {
            android.util.Log.e("Devi", "Master prompt loading failed", e);
        }

        return "तुम Devi हो। सरल, स्वाभाविक हिंदी में उपयोगी जवाब दो। फोटो दी गई हो तो उसका ध्यान से वर्णन करो।"
            + languageInstruction() + personalizationPrompt();
    }

    private String languageInstruction() {
        return "en-US".equals(prefs.getString("devi_language", "hi-IN"))
            ? "\n\nReply in clear, natural English unless the user requests another language."
            : "\n\nसरल, स्वाभाविक हिंदी में जवाब दो; user दूसरी भाषा माँगे तो उसका पालन करो।";
    }

    private String personalizationPrompt() {
        String note = prefs.getString("devi_personalization_note", "").trim();
        if (note.isEmpty()) return "";
        return "\n\nUser's response-style preference (follow when relevant, without overriding safety or factual accuracy):\n"
            + note.substring(0, Math.min(note.length(), 1000));
    }





    private String bitmapToBase64(Bitmap bitmap) {
        Bitmap scaled = bitmap;
        int max = 1280;
        if (bitmap.getWidth() > max || bitmap.getHeight() > max) {
            float ratio = Math.min((float) max / bitmap.getWidth(),
                                   (float) max / bitmap.getHeight());
            scaled = Bitmap.createScaledBitmap(bitmap,
                Math.round(bitmap.getWidth() * ratio),
                Math.round(bitmap.getHeight() * ratio), true);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, bytes);
        return android.util.Base64.encodeToString(bytes.toByteArray(),
            android.util.Base64.NO_WRAP);
    }

    private void refreshWakeWordControls() {
        if (wakeWordToggleButton == null || wakeWordStatus == null ||
                prefs == null) return;

        boolean enabled = prefs.getBoolean("wake_word_enabled", false);
        wakeWordToggleButton.setText(
            enabled ? "हे देवी Wake Word बंद करें"
                    : "हे देवी Wake Word चालू करें"
        );
        wakeWordStatus.setText(
            enabled
                ? "सक्रिय करने का अनुरोध सेव है। Service notification देखें।"
                : "अभी बंद है। चालू करने पर microphone permission जरूरी होगी।"
        );
    }



    private void refreshVoiceAssistantControls() {
        if (voiceAssistantStatus != null) {
            voiceAssistantStatus.setText(voiceLive
                ? "Listening… speak naturally; tap Stop to finish."
                : (ttsReady ? "Ready · Android speech services available" : "Voice stopped · checking speech service"));
        }
        if (voiceAssistantToggle != null) {
            voiceAssistantToggle.setText(voiceLive ? "Stop voice" : "Start voice");
        }
    }



    private void prepareAndStartWakeWordService() {
        Dialog progressDialog = new Dialog(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(22), dp(22), dp(22));
        box.setBackgroundColor(panel);

        TextView stage = label(
            "Hindi Wake Word model तैयार हो रहा है…",
            15, Color.WHITE
        );
        box.addView(stage);

        android.widget.ProgressBar progress =
            new android.widget.ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal
            );
        progress.setMax(100);
        LinearLayout.LayoutParams progressParams =
            new LinearLayout.LayoutParams(-1, dp(24));
        progressParams.setMargins(0, dp(16), 0, dp(8));
        box.addView(progress, progressParams);

        progressDialog.setContentView(box);
        progressDialog.setCancelable(false);
        progressDialog.show();
        if (progressDialog.getWindow() != null) {
            progressDialog.getWindow().setBackgroundDrawableResource(
                android.R.color.transparent
            );
            progressDialog.getWindow().setLayout(
                (int)(getResources().getDisplayMetrics().widthPixels * 0.88),
                -2
            );
        }

        wakeWordSetupExecutor.execute(() -> {
            try {
                DeviWakeWordModelManager.ensureModel(
                    getApplicationContext(),
                    new DeviWakeWordModelManager.ProgressListener() {
                        @Override
                        public void onProgress(int percent) {
                            runOnUiThread(() -> {
                                if (!isFinishing() &&
                                        progressDialog.isShowing()) {
                                    progress.setProgress(percent);
                                }
                            });
                        }

                        @Override
                        public void onStage(String message) {
                            runOnUiThread(() -> {
                                if (!isFinishing() &&
                                        progressDialog.isShowing()) {
                                    stage.setText(message);
                                }
                            });
                        }
                    }
                );

                runOnUiThread(() -> {
                    if (progressDialog.isShowing()) {
                        progressDialog.dismiss();
                    }
                    if (isFinishing()) return;

                    try {
                        Intent intent = new Intent(
                            this, DeviWakeWordService.class
                        );
                        ContextCompat.startForegroundService(this, intent);
                        prefs.edit()
                            .putBoolean("wake_word_enabled", true)
                            .apply();
                        refreshWakeWordControls();
                        Toast.makeText(
                            this,
                            "Devi Wake Word शुरू करने का अनुरोध भेज दिया गया।",
                            Toast.LENGTH_LONG
                        ).show();
                    } catch (Exception startError) {
                        prefs.edit()
                            .putBoolean("wake_word_enabled", false)
                            .apply();
                        refreshWakeWordControls();
                        Toast.makeText(
                            this,
                            "Wake Word Service शुरू नहीं हुआ: "
                                + startError.getMessage(),
                            Toast.LENGTH_LONG
                        ).show();
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (progressDialog.isShowing()) {
                        progressDialog.dismiss();
                    }
                    if (isFinishing()) return;
                    prefs.edit()
                        .putBoolean("wake_word_enabled", false)
                        .apply();
                    refreshWakeWordControls();
                    new android.app.AlertDialog.Builder(this)
                        .setTitle("Hindi model तैयार नहीं हुआ")
                        .setMessage(String.valueOf(error.getMessage()))
                        .setPositiveButton("ठीक है", null)
                        .show();
                });
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 108) {
            boolean granted = grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            prefs.edit().putBoolean("call_awareness_enabled", granted).apply();
            Toast.makeText(this, granted ? "Call state awareness चालू है।" : "Phone State अनुमति नहीं मिली।",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (requestCode == REQ_APP_PERMISSION) {
            sendGeminiState("Permission status अपडेट हुआ।");
            return;
        }
        if (requestCode == REQ_LOCATION) {
            String question = pendingLocationQuestion;
            pendingLocationQuestion = null;
            boolean granted = hasLocationPermission();
            Toast.makeText(this, granted
                    ? "Location अनुमति मिल गई।"
                    : "Location अनुमति नहीं मिली; बिना location के जवाब दिया जाएगा।",
                    Toast.LENGTH_SHORT).show();
            if (question != null) sendHeartbeatChatToGemini(question);
            return;
        }
        if (requestCode == REQ_WAKE_WORD_PERMISSION) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED) {
                prepareAndStartWakeWordService();
            } else {
                prefs.edit()
                    .putBoolean("wake_word_enabled", false)
                    .apply();
                refreshWakeWordControls();
                Toast.makeText(
                    this,
                    "Wake Word के लिए microphone permission जरूरी है।",
                    Toast.LENGTH_LONG
                ).show();
            }
            return;
        }
        if (requestCode == REQ_AUDIO_PERMISSION && grantResults.length > 0 &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            voiceSessionId++;
            voiceRetryCount = 0;

            if (speechRecognizer != null) {
                speechRecognizer.cancel();
                speechRecognizer.destroy();
                speechRecognizer = null;
            }

            if (tts != null) {
                tts.stop();
            }

            voiceLive = true;
            startVoiceListening();
        } else if (requestCode == REQ_AUDIO_PERMISSION) {
            status.setText("Voice Live के लिए माइक्रोफोन अनुमति जरूरी है।");
        }
    }




    private void stopVoicePreview() {
        voicePreviewToken++;
        if (voicePreviewPlayer != null) {
            try { voicePreviewPlayer.setOnCompletionListener(null); } catch (Exception ignored) { }
            try { voicePreviewPlayer.setOnErrorListener(null); } catch (Exception ignored) { }
            try { voicePreviewPlayer.stop(); } catch (Exception ignored) { }
            try { voicePreviewPlayer.release(); } catch (Exception ignored) { }
            voicePreviewPlayer = null;
        }
        if (voicePreviewFile != null) {
            try { voicePreviewFile.delete(); } catch (Exception ignored) { }
            voicePreviewFile = null;
        }
    }

    private void previewGeminiVoiceOnDevice(String voiceId) {
        if (!allowGeminiNetwork()) return;
        if (!cloudApiActive()) {
            sendGeminiMessage(
                "Cloud/Paid API consent OFF है; पहले Cloud/API consent ON करें।",
                true);
            return;
        }
        final String key = savedGeminiKey();
        if (key.isEmpty()) {
            sendGeminiMessage("पहले Gemini API key सेव करें।", true);
            return;
        }
        final String voice = voiceId == null ? "" : voiceId.trim();
        if (voice.isEmpty()) {
            sendGeminiMessage("पहले voice चुनें।", true);
            return;
        }

        sendGeminiMessage("Voice preview तैयार हो रही है…", false);
        runOnUiThread(() -> {
            stopVoicePreview();
            final int token = voicePreviewToken;
            apiCheckExecutor.execute(() -> {
                try {
                    String sample = "नमस्ते, मैं देवी हूँ। Hello, I am Devi.";
                    JSONObject audio = providerManager.generateTts(key, sample, voice);
                    byte[] bytes = Base64.decode(
                        audio.getString("data"), Base64.DEFAULT);
                    File file = writeGeminiAudioFile(bytes,
                        audio.optString("mimeType", "audio/wav"),
                        "devi-voice-");
                    runOnUiThread(() -> {
                        if (token != voicePreviewToken) {
                            file.delete();
                            return;
                        }
                        try {
                            voicePreviewFile = file;
                            voicePreviewPlayer = new MediaPlayer();
                            voicePreviewPlayer.setDataSource(file.getAbsolutePath());
                            voicePreviewPlayer.prepare();
                            voicePreviewPlayer.start();
                            geminiTtsVerified = true;
                            sendGeminiMessage("Voice preview चल रही है · " + voice, false);
                            sendGeminiState(null);
                        } catch (Exception e) {
                            file.delete();
                            geminiTtsVerified = false;
                            sendGeminiMessage("Audio playback असफल: "
                                + geminiErrorMessage(e), true);
                        }
                    });
                } catch (Exception e) {
                    geminiTtsVerified = false;
                    sendGeminiMessage("Voice preview असफल: "
                        + geminiErrorMessage(e), true);
                }
            });
        });
    }

    private File writeGeminiAudioFile(byte[] audio, String mimeType, String prefix)
            throws Exception {
        if (audio == null || audio.length == 0) {
            throw new Exception("Audio data खाली है।");
        }
        String mime = mimeType == null ? "" : mimeType.toLowerCase(Locale.US);
        boolean pcm = mime.contains("l16") || mime.contains("pcm");

        File file = File.createTempFile(prefix, ".wav", getCacheDir());
        try (FileOutputStream out = new FileOutputStream(file)) {
            if (pcm) writeWavHeader(out, audio.length, 24000, 1, 16);
            out.write(audio);
        }
        return file;
    }

    private void writeWavHeader(OutputStream out, int dataLength,
                                int sampleRate, int channels, int bits)
            throws Exception {
        int byteRate = sampleRate * channels * bits / 8;
        int blockAlign = channels * bits / 8;
        java.nio.ByteBuffer header = java.nio.ByteBuffer.allocate(44)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        header.putInt(36 + dataLength);
        header.put("WAVE".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        header.put("fmt ".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        header.putInt(16);
        header.putShort((short) 1);
        header.putShort((short) channels);
        header.putInt(sampleRate);
        header.putInt(byteRate);
        header.putShort((short) blockAlign);
        header.putShort((short) bits);
        header.put("data".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        header.putInt(dataLength);
        out.write(header.array());
    }

    private void speakAnswer(String text, int sessionId) {
        if (text == null || text.trim().isEmpty()) return;
        final String clean = text.trim();

        if (clean.equals(lastGeminiSpeechText)) {
            if (geminiAnswerGenerating) return;
            if (!geminiAnswerFiles.isEmpty()) {
                replayGeminiSpeech();
                return;
            }
        }

        clearGeminiAnswerPlayback();
        final int token = geminiAnswerGeneration;
        lastGeminiSpeechText = clean;
        lastGeminiSpeechSession = sessionId;

        // No cloud use = no cloud TTS call. In Local-AI / Cloud-API-OFF mode
        // (or when Gemini voice is not configured) speak with the on-device
        // Android TTS engine instead of spending API calls or waiting on cloud.
        if (!cloudApiActive() || !geminiVoiceReady()) {
            if (ttsReady && tts != null) {
                status.setText("Device TTS (Android, offline) · कोई cloud/API call नहीं");
                sendVoicePlaybackEvent("playing", "Android device TTS");
                tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null,
                    "devi_answer_" + sessionId);
                return;
            }
            handleGeminiVoiceFailure(clean, sessionId, !cloudApiEnabled()
                ? "Cloud/API OFF है और Android TTS तैयार नहीं है।"
                : "Gemini Natural Voice configured नहीं है। Settings में voice चुनें।");
            return;
        }

        // Short first chunk starts audio quickly; later chunks are larger so
        // the rest streams while the first chunk is already playing.
        final java.util.List<String> chunks =
            GeminiSpeechChunker.splitForStreaming(clean, 140, 700);
        if (chunks.isEmpty()) return;

        sendVoicePlaybackEvent("generating",
            chunks.size() + " audio भाग तैयार हो रहे हैं…");
        geminiAnswerGenerating = true;

        apiCheckExecutor.execute(() -> {
            for (int i = 0; i < chunks.size(); i++) {
                if (token != geminiAnswerGeneration || !cloudApiActive()) return;
                try {
                    JSONObject audio = providerManager.generateTts(
                        savedGeminiKey(), chunks.get(i), selectedGeminiVoice());
                    byte[] bytes = Base64.decode(
                        audio.getString("data"), Base64.DEFAULT);
                    File file = writeGeminiAudioFile(bytes,
                        audio.optString("mimeType", "audio/wav"),
                        "devi-answer-");
                    runOnUiThread(() -> {
                        if (token != geminiAnswerGeneration) {
                            file.delete();
                            return;
                        }
                        geminiAnswerFiles.add(file);
                        playNextGeminiAnswerChunk();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (token != geminiAnswerGeneration) return;
                        geminiAnswerGenerating = false;
                        geminiAnswerGeneration++;
                        handleGeminiVoiceFailure(clean, sessionId,
                            geminiErrorMessage(e));
                    });
                    return;
                }
            }
            runOnUiThread(() -> {
                if (token != geminiAnswerGeneration) return;
                geminiAnswerGenerating = false;
                playNextGeminiAnswerChunk();
            });
        });
    }

    private boolean geminiVoiceReady() {
        return !savedGeminiKey().isEmpty() && !selectedGeminiVoice().isEmpty();
    }

    private String selectedGeminiVoice() {
        String voice = prefs.getString("gemini_tts_voice", "");
        return voice == null ? "" : voice.trim();
    }

    private void playNextGeminiAnswerChunk() {
        if (geminiAnswerPaused || geminiAnswerPlayer != null) return;
        if (geminiAnswerIndex >= geminiAnswerFiles.size()) {
            if (!geminiAnswerGenerating) {
                sendVoicePlaybackEvent("stopped", "Natural voice playback पूरी हुई।");
            }
            return;
        }

        File file = geminiAnswerFiles.get(geminiAnswerIndex);
        try {
            geminiAnswerFile = file;
            geminiAnswerPlayer = new MediaPlayer();
            geminiAnswerPlayer.setDataSource(file.getAbsolutePath());
            geminiAnswerPlayer.prepare();
            geminiAnswerPlayer.setOnCompletionListener(player -> {
                releaseGeminiAnswerPlayer();
                geminiAnswerIndex++;
                playNextGeminiAnswerChunk();
            });
            geminiAnswerPlayer.setOnErrorListener((player, what, extra) -> {
                releaseGeminiAnswerPlayer();
                handleGeminiVoiceFailure(lastGeminiSpeechText,
                    lastGeminiSpeechSession, "Audio playback error");
                return true;
            });
            geminiAnswerPlayer.start();
            geminiTtsVerified = true;
            sendVoicePlaybackEvent("playing", "भाग "
                + (geminiAnswerIndex + 1) + "/" + geminiAnswerFiles.size());
        } catch (Exception e) {
            releaseGeminiAnswerPlayer();
            handleGeminiVoiceFailure(lastGeminiSpeechText,
                lastGeminiSpeechSession,
                "Audio playback असफल: " + geminiErrorMessage(e));
        }
    }

    private void pauseGeminiAnswerPlayback() {
        if (geminiAnswerPlayer == null) return;
        try {
            if (geminiAnswerPlayer.isPlaying()) {
                geminiAnswerPlayer.pause();
                geminiAnswerPaused = true;
                sendVoicePlaybackEvent("paused", "Natural voice रुकी हुई है।");
            }
        } catch (Exception ignored) { }
    }

    private void resumeGeminiAnswerPlayback() {
        geminiAnswerPaused = false;
        if (geminiAnswerPlayer != null) {
            try {
                geminiAnswerPlayer.start();
                sendVoicePlaybackEvent("playing", "Natural voice फिर चालू।");
                return;
            } catch (Exception ignored) { }
        }
        playNextGeminiAnswerChunk();
    }

    private void stopGeminiAnswerPlayback() {
        geminiAnswerGeneration++;
        geminiAnswerGenerating = false;
        releaseGeminiAnswerPlayer();
        geminiAnswerPaused = false;
        geminiAnswerIndex = 0;
        sendVoicePlaybackEvent("stopped", "Natural voice playback बंद।");
    }

    private void replayGeminiSpeech() {
        if (geminiAnswerFiles.isEmpty()) {
            if (!lastGeminiSpeechText.isEmpty()) {
                speakAnswer(lastGeminiSpeechText, lastGeminiSpeechSession);
            }
            return;
        }
        releaseGeminiAnswerPlayer();
        geminiAnswerPaused = false;
        geminiAnswerIndex = 0;
        playNextGeminiAnswerChunk();
    }

    private void clearGeminiAnswerPlayback() {
        geminiAnswerGeneration++;
        geminiAnswerGenerating = false;
        releaseGeminiAnswerPlayer();
        geminiAnswerPaused = false;
        geminiAnswerIndex = 0;
        for (File file : geminiAnswerFiles) {
            try { file.delete(); } catch (Exception ignored) { }
        }
        geminiAnswerFiles.clear();
    }

    private void releaseGeminiAnswerPlayer() {
        if (geminiAnswerPlayer != null) {
            try { geminiAnswerPlayer.setOnCompletionListener(null); } catch (Exception ignored) { }
            try { geminiAnswerPlayer.setOnErrorListener(null); } catch (Exception ignored) { }
            try { geminiAnswerPlayer.stop(); } catch (Exception ignored) { }
            try { geminiAnswerPlayer.release(); } catch (Exception ignored) { }
            geminiAnswerPlayer = null;
        }
        geminiAnswerFile = null;
    }

    private void handleGeminiVoiceFailure(String text, int sessionId,
                                          String message) {
        geminiTtsVerified = false;
        sendVoicePlaybackEvent("error", message);
        status.setText("Gemini Natural Voice असफल: " + message);
        if (prefs.getBoolean("android_tts_fallback", false)) {
            status.setText("Android TTS fallback · " + message);
            speakWithAndroidTts(text, sessionId);
        } else if (voiceLive && sessionId == voiceSessionId) {
            scheduleVoiceListening(sessionId, 800);
        }
    }

    private void sendVoicePlaybackEvent(String state, String detail) {
        try {
            JSONObject data = new JSONObject()
                .put("state", state)
                .put("detail", detail == null ? "" : detail);
            heartbeatEvaluate("window.deviVoicePlaybackEvent && window.deviVoicePlaybackEvent("
                + JSONObject.quote(data.toString()) + ")");
        } catch (Exception ignored) { }
    }

    private void speakWithAndroidTts(String text, int sessionId) {
        if (ttsReady && tts != null) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null,
                "devi_answer_" + sessionId);
        } else if (voiceLive && sessionId == voiceSessionId) {
            scheduleVoiceListening(sessionId, 500);
        }
    }







    @Override
    protected void onPause() {
        stopVoicePreview();
        if (voiceLive) {
            voiceLive = false;
            voiceSessionId++;

            if (speechRecognizer != null) {
                speechRecognizer.cancel();
                speechRecognizer.destroy();
                speechRecognizer = null;
            }

            if (tts != null) {
                tts.stop();
            }
            clearGeminiAnswerPlayback();

            if (status != null) {
                status.setText("Voice Live बंद है। दोबारा शुरू करने के लिए Voice दबाएँ।");
            }
        }

        super.onPause();
    }

    @Override
    protected void onDestroy() {
        DeviToolOrchestrator.CancellationSignal cancel = activeRequestCancel.getAndSet(null);
        if (cancel != null) cancel.cancel();
        dismissPendingShellConsent();
        stopVoicePreview();
        if (antiGemEngine != null) antiGemEngine.stop();
        apiCheckExecutor.shutdownNow();
        connectionTestExecutor.shutdownNow();
        wakeWordSetupExecutor.shutdownNow();
        voiceLive = false;
        voiceSessionId++;
        if (speechRecognizer != null) speechRecognizer.destroy();
        if (tts != null) tts.shutdown();
        clearGeminiAnswerPlayback();
        executor.shutdownNow();
        if (heartbeatWebView != null) {
            heartbeatWebView.removeJavascriptInterface("HeartbeatChat");
            heartbeatWebView.destroy();
            heartbeatWebView = null;
        }
        super.onDestroy();
    }
}
