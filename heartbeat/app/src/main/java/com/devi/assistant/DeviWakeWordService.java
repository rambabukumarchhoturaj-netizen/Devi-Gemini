package com.devi.assistant;

import android.net.Uri;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.content.SharedPreferences;

import java.net.URL;
import java.net.HttpURLConnection;
import java.io.InputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import org.json.JSONArray;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DeviWakeWordService extends Service
        implements RecognitionListener {

    public static final String ACTION_STOP =
        "com.devi.assistant.WAKE_WORD_STOP";

    public static final String ACTION_RESUME =
        "com.devi.assistant.WAKE_WORD_RESUME";

    private static final String SERVICE_CHANNEL =
        "devi_wake_word_service";

    private static final String WAKE_CHANNEL =
        "devi_wake_word_alert";

    private static final int SERVICE_NOTIFICATION_ID = 8101;
    private static final int WAKE_NOTIFICATION_ID = 8102;

    private static final float SAMPLE_RATE = 16000.0f;
    private static final String WAKE_PHRASE = "हे देवी";

    private final ExecutorService modelExecutor =
        Executors.newSingleThreadExecutor();

    private volatile boolean stopping = false;
    private volatile boolean wakeDetected = false;

    private Model model;
    private Recognizer recognizer;
    private SpeechService speechService;
    private PowerManager.WakeLock wakeLock;

    // Hands-free conversation: independent from the existing Activity Voice Live.
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService conversationExecutor =
        Executors.newSingleThreadExecutor();

    private SpeechRecognizer conversationRecognizer;
    private TextToSpeech conversationTts;
    private volatile boolean conversationActive = false;
    private volatile boolean conversationEnding = false;
    private String voiceConversationId = "legacy";
    private boolean conversationTtsReady = false;
    private int conversationTurnId = 0;
    private int conversationRetryCount = 0;

    private static final long CONVERSATION_RETRY_MS = 1200L;
    private static final String CONVERSATION_TTS_ID =
        "devi_handsfree_answer";

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {

        String action = intent == null ? null : intent.getAction();

        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        if (ACTION_RESUME.equals(action)) {
            if (checkSelfPermission(
                    android.Manifest.permission.RECORD_AUDIO)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                stopSelf();
                return START_NOT_STICKY;
            }

            try {
                startAsForegroundService();
            } catch (SecurityException | IllegalStateException error) {
                stopSelf();
                return START_NOT_STICKY;
            }

            wakeDetected = false;

            NotificationManager manager =
                getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.cancel(WAKE_NOTIFICATION_ID);
            }

            acquireWakeLock();

            if (!stopping) {
                modelExecutor.execute(() -> {
                    if (stopping) return;
                    if (model == null) {
                        loadModelAndStart();
                        return;
                    }
                    try {
                        startRecognition();
                    } catch (Exception error) {
                        showServiceError(
                            "Wake Word दोबारा शुरू नहीं हुआ: "
                                + error.getMessage()
                        );
                        stopSelf();
                    }
                });
            }

            return START_STICKY;
        }

        if (checkSelfPermission(
                android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            startAsForegroundService();
        } catch (SecurityException | IllegalStateException error) {
            stopSelf();
            return START_NOT_STICKY;
        }

        acquireWakeLock();

        if (model == null && !stopping) {
            modelExecutor.execute(this::loadModelAndStart);
        }

        return START_NOT_STICKY;
    }

    private void startAsForegroundService() {
        Notification notification = buildServiceNotification();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                SERVICE_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            );
        } else {
            startForeground(SERVICE_NOTIFICATION_ID, notification);
        }
    }

    private void createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;

        NotificationManager manager =
            getSystemService(NotificationManager.class);

        if (manager == null) return;

        NotificationChannel serviceChannel =
            new NotificationChannel(
                SERVICE_CHANNEL,
                "Devi Wake Word Service",
                NotificationManager.IMPORTANCE_LOW
            );

        serviceChannel.setDescription(
            "जब Devi का wake word सक्रिय हो तब चलने वाली notification"
        );
        serviceChannel.setShowBadge(false);

        NotificationChannel wakeChannel =
            new NotificationChannel(
                WAKE_CHANNEL,
                "Devi Wake Word Alerts",
                NotificationManager.IMPORTANCE_HIGH
            );

        wakeChannel.setDescription(
            "जब Devi आपका wake word पहचाने तब alert"
        );
        wakeChannel.enableVibration(true);

        manager.createNotificationChannel(serviceChannel);
        manager.createNotificationChannel(wakeChannel);
    }

    private Notification.Builder createNotificationBuilder(String channel) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return new Notification.Builder(this, channel);
        }
        return new Notification.Builder(this);
    }

    private Notification buildServiceNotification() {
        Intent stopIntent = new Intent(this, DeviWakeWordService.class);
        stopIntent.setAction(ACTION_STOP);

        PendingIntent stopPendingIntent =
            PendingIntent.getService(
                this,
                8103,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT
                    | PendingIntent.FLAG_IMMUTABLE
            );

        return createNotificationBuilder(SERVICE_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Devi Wake Word सक्रिय")
            .setContentText("स्थानीय रूप से “हे देवी” सुन रही है")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(
                android.R.drawable.ic_media_pause,
                "बंद करें",
                stopPendingIntent
            )
            .build();
    }

    private void loadModelAndStart() {
        try {
            if (stopping) return;

            File modelDirectory =
                DeviWakeWordModelManager.getModelDirectory(this);

            if (!DeviWakeWordModelManager.isModelReady(this)) {
                showServiceError("Hindi model उपलब्ध नहीं है।");
                stopSelf();
                return;
            }

            Model loadedModel =
                new Model(modelDirectory.getAbsolutePath());

            if (stopping) {
                loadedModel.close();
                return;
            }

            model = loadedModel;
            startRecognition();

        } catch (Exception error) {
            showServiceError(
                "Wake Word शुरू नहीं हुआ: " + error.getMessage()
            );
            stopSelf();
        }
    }

    private void startRecognition() throws IOException {
        if (stopping || wakeDetected) return;
        if (model == null) {
            throw new IOException("Hindi model लोड नहीं है।");
        }
        if (speechService != null) return;

        if (recognizer == null) {
            recognizer = new Recognizer(
                model,
                SAMPLE_RATE,
                "[\"" + WAKE_PHRASE + "\"]"
            );
        }

        SpeechService newSpeechService =
            new SpeechService(recognizer, SAMPLE_RATE);

        speechService = newSpeechService;

        if (!newSpeechService.startListening(this)) {
            speechService = null;
            try {
                newSpeechService.shutdown();
            } catch (Exception ignored) { }

            throw new IOException(
                "Vosk microphone listener शुरू नहीं हो सका।"
            );
        }
    }

    private void stopSpeechRecognition() {
        SpeechService current = speechService;
        speechService = null;

        if (current != null) {
            try {
                current.cancel();
            } catch (Exception ignored) { }

            try {
                current.shutdown();
            } catch (Exception ignored) { }
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null) {
            try {
                if (wakeLock.isHeld()) {
                    wakeLock.release();
                }
            } catch (Exception ignored) { }

            wakeLock = null;
        }
    }

    private void acquireWakeLock() {

        try {
            PowerManager powerManager =
                (PowerManager) getSystemService(Context.POWER_SERVICE);

            if (powerManager != null && wakeLock == null) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "Devi:WakeWord"
                );

                wakeLock.acquire();
            }
        } catch (Exception ignored) {
            // Service continues without an acquired wake lock.
        }
    }

    @Override
    public void onPartialResult(String hypothesis) {
        // Partial speech is intentionally ignored.
    }

    @Override
    public void onResult(String hypothesis) {
        if (stopping || wakeDetected || hypothesis == null) return;

        try {
            JSONObject result = new JSONObject(hypothesis);
            String recognized = result.optString("text", "")
                .trim()
                .replaceAll("\\s+", " ")
                .replaceAll("[।,!?]+$", "")
                .trim();

            if (WAKE_PHRASE.equals(recognized)) {
                wakeDetected = true;

                modelExecutor.execute(() -> {
                    stopSpeechRecognition();

                    if (!stopping && wakeDetected) {
                        mainHandler.post(this::beginConversationSession);
                    }
                });
            }
        } catch (Exception ignored) {
            // Ignore malformed recognition output.
        }
    }


    private void beginConversationSession() {
        if (stopping || conversationActive) return;

        conversationActive = true;
        conversationEnding = false;
        voiceConversationId = java.util.UUID.randomUUID().toString();
        conversationTtsReady = false;
        conversationRetryCount = 0;
        try {
            conversationTts = new TextToSpeech(this, status -> {
                if (stopping || !conversationActive) return;

                if (status == TextToSpeech.SUCCESS) {
                    int languageResult = conversationTts.setLanguage(
                        new Locale("hi", "IN")
                    );
                    conversationTtsReady =
                        languageResult != TextToSpeech.LANG_MISSING_DATA
                        && languageResult != TextToSpeech.LANG_NOT_SUPPORTED;

                    conversationTts.setOnUtteranceProgressListener(
                        new UtteranceProgressListener() {
                            @Override
                            public void onStart(String utteranceId) { }

                            @Override
                            public void onDone(String utteranceId) {
                                mainHandler.post(() -> {
                                    if (!conversationActive) return;

                                    if (conversationEnding) {
                                        finishConversationSession();
                                    } else {
                                        startConversationListening();
                                    }
                                });
                            }

                            @Override
                            public void onError(String utteranceId) {
                                mainHandler.post(() -> {
                                    if (conversationEnding) {
                                        finishConversationSession();
                                    } else if (conversationActive) {
                                        startConversationListening();
                                    }
                                });
                            }
                        }
                    );
                }
            });
        } catch (Exception error) {
            conversationTtsReady = false;
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showServiceError("इस फोन में Speech Recognition उपलब्ध नहीं है।");
            finishConversationSession();
            return;
        }

        try {
            conversationRecognizer =
                SpeechRecognizer.createSpeechRecognizer(this);

            conversationRecognizer.setRecognitionListener(
                new android.speech.RecognitionListener() {
                    @Override
                    public void onReadyForSpeech(Bundle params) { }

                    @Override
                    public void onBeginningOfSpeech() { }

                    @Override
                    public void onRmsChanged(float rmsdB) { }

                    @Override
                    public void onBufferReceived(byte[] buffer) { }

                    @Override
                    public void onEndOfSpeech() { }

                    @Override
                    public void onError(int error) {
                        if (!conversationActive || conversationEnding) return;

                        conversationRetryCount =
                            Math.min(conversationRetryCount + 1, 15);

                        long retryDelay = Math.min(
                            1000L * conversationRetryCount,
                            15000L
                        );

                        mainHandler.postDelayed(
                            () -> {
                                if (conversationActive && !conversationEnding) {
                                    startConversationListening();
                                }
                            },
                            retryDelay
                        );
                    }

                    @Override
                    public void onResults(Bundle results) {
                        if (!conversationActive || conversationEnding) return;

                        ArrayList<String> matches =
                            results == null ? null :
                            results.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            );

                        if (matches == null || matches.isEmpty()) {
                            startConversationListening();
                            return;
                        }

                        String spoken = matches.get(0).trim();
                        if (!spoken.isEmpty()) {
                            conversationRetryCount = 0;
                            handleConversationSpeech(spoken);
                        } else {
                            startConversationListening();
                        }
                    }

                    @Override
                    public void onPartialResults(Bundle partialResults) { }

                    @Override
                    public void onEvent(int eventType, Bundle params) { }
                }
            );

            startConversationListening();
        } catch (Exception error) {
            showServiceError(
                "बातचीत शुरू नहीं हुई: " + error.getMessage()
            );
            finishConversationSession();
        }
    }


    private void handleConversationSpeech(String spoken) {
        if (spoken == null || spoken.trim().isEmpty()) {
            startConversationListening();
            return;
        }

        String question = spoken.trim();

        if (isConversationClosingPhrase(question)) {
            conversationEnding = true;
            speakConversationText("ठीक है, फिर बुलाना।", 0);
            return;
        }

        conversationExecutor.execute(() -> {
            try {
                SharedPreferences prefs = getSharedPreferences(
                    "devi_settings", MODE_PRIVATE
                );

                DeviMemoryDatabase memoryDb = new DeviMemoryDatabase(this);
                memoryDb.saveChat("आप", question, voiceConversationId);

                // स्थानीय conversation memory पहले प्राप्त करें।
                String memoryContext =
                    memoryDb.getRelevantContext(question, voiceConversationId);

                DeviCentralMind centralMind = new DeviCentralMind(this);
                int provider = Math.max(0, Math.min(2, prefs.getInt("provider", 1)));
                DeviCentralMind.Decision decision =
                    centralMind.decide(question, false, provider);

                String systemPrompt = loadServiceMasterPrompt()
                    + "\n\nस्थानीय Memory:\n"
                    + (memoryContext == null ? "" : memoryContext);

                String answer = null;

                if (decision.route == DeviCentralMind.Route.LOCAL_RULE) {
                    answer = decision.localAnswer;

                } else if (decision.route == DeviCentralMind.Route.BLOCKED) {
                    answer = "इस अनुरोध के लिए सुरक्षित स्थानीय जानकारी उपलब्ध नहीं है "
                        + "या Cloud अनुमति सक्रिय नहीं है।";

                } else if (decision.route == DeviCentralMind.Route.LOCAL_LLM) {
                    try {
                        DeviLocalModelClient localClient =
                            new DeviLocalModelClient(this);

                        answer = localClient.generate(
                            systemPrompt,
                            question,
                            700,
                            0.35f,
                            voiceConversationId
                        );
                    } catch (Exception localError) {
                        android.util.Log.w(
                            "DeviVoiceRouting",
                            "Local model unavailable; checking explicit Cloud consent."
                        );

                        boolean cloudAllowed =
                            prefs.getBoolean("cloud_use_consent", false)
                            && prefs.getBoolean("paid_api_consent", false);

                        if (cloudAllowed) {
                            answer = generateVoiceCloudResponse(
                                prefs, provider, systemPrompt, question
                            );
                        } else {
                            answer = "स्थानीय मॉडल अभी उपलब्ध नहीं है। "
                                + "आपकी Cloud अनुमति सक्रिय नहीं है, इसलिए "
                                + "मैंने कोई बाहरी API अनुरोध नहीं भेजा।";
                        }
                    }

                } else if (decision.route == DeviCentralMind.Route.CLOUD) {
                    boolean cloudAllowed =
                        prefs.getBoolean("cloud_use_consent", false)
                        && prefs.getBoolean("paid_api_consent", false);

                    if (cloudAllowed) {
                        answer = generateVoiceCloudResponse(
                            prefs, provider, systemPrompt, question
                        );
                    } else {
                        answer = "Cloud उपयोग की आवश्यक अनुमति उपलब्ध नहीं है।";
                    }
                }

                if (answer == null || answer.trim().isEmpty()) {
                    answer = "माफ़ कीजिए, मुझे अभी जवाब नहीं मिला।";
                }

                answer = answer.trim();
                memoryDb.saveChat("Devi", answer, voiceConversationId);

                String finalAnswer = answer;
                mainHandler.post(() -> {
                    if (conversationActive && !conversationEnding) {
                        speakConversationText(finalAnswer, 0);
                    }
                });

            } catch (Exception error) {
                android.util.Log.e(
                    "DeviVoiceRouting",
                    "Voice response failed",
                    error
                );

                mainHandler.post(() -> {
                    if (conversationActive && !conversationEnding) {
                        speakConversationText(
                            "माफ़ कीजिए, अभी जवाब देने में समस्या आ रही है।",
                            0
                        );
                    }
                });
            }
        });
    }

    private String generateVoiceCloudResponse(
            SharedPreferences prefs,
            int provider,
            String systemPrompt,
            String question
    ) throws Exception {
        boolean cloudAllowed =
            prefs.getBoolean("cloud_use_consent", false)
            && prefs.getBoolean("paid_api_consent", false);

        if (!cloudAllowed) {
            throw new IllegalStateException("Cloud consent is not enabled");
        }

        String keyName = provider == DeviApiProviderManager.OPENROUTER
            ? "openrouter_key"
            : provider == DeviApiProviderManager.GEMINI
                ? "gemini_key" : "groq_key";

        String modelName = provider == DeviApiProviderManager.OPENROUTER
            ? prefs.getString("openrouter_model", "")
            : provider == DeviApiProviderManager.GEMINI
                ? prefs.getString("gemini_model", "")
                : prefs.getString("groq_model", "");

        String key = new DeviSecretStore(this).get(keyName);
        if (key == null || key.trim().isEmpty()) {
            throw new IllegalStateException(
                "चुने हुए Provider की सुरक्षित API key उपलब्ध नहीं है।"
            );
        }

        DeviApiProviderManager manager = new DeviApiProviderManager();

        if (modelName == null || modelName.trim().isEmpty()) {
            String[] models = manager.fetchModels(provider, key.trim());
            if (models == null || models.length == 0) {
                throw new IllegalStateException("Provider पर कोई model उपलब्ध नहीं है।");
            }

            modelName = provider == DeviApiProviderManager.OPENROUTER
                    && java.util.Arrays.asList(models).contains("openrouter/free")
                ? "openrouter/free" : models[0];

            String modelPreference = provider == DeviApiProviderManager.OPENROUTER
                ? "openrouter_model"
                : provider == DeviApiProviderManager.GEMINI
                    ? "gemini_model" : "groq_model";

            prefs.edit().putString(modelPreference, modelName).apply();
        }

        return manager.generate(
            provider,
            key.trim(),
            modelName.trim(),
            systemPrompt,
            question,
            null
        );
    }

    private boolean isConversationClosingPhrase(String spoken) {
        String normalized = spoken.toLowerCase(Locale.ROOT)
            .replaceAll("[,!?।.!]+", " ")
            .replaceAll("\\s+", " ")
            .trim();

        String[] endings = {
            "ओके देवी थैंक यू",
            "ओके थैंक यू देवी",
            "थैंक यू वेरी मच",
            "थैंक यू देवी",
            "बस देवी",
            "अभी के लिए इतना ही",
            "गुडबाय देवी",
            "देवी बंद हो जाओ",
            "देवी अब बंद हो जाओ",
            "अलविदा देवी",
            "thank you very much",
            "okay devi thank you",
            "ok devi thank you",
            "okay thank you devi",
            "that's all devi",
            "that's enough devi",
            "goodbye devi",
            "bye devi",
            "devi stop",
            "stop devi",
            "you can stop now"
        };

        for (String ending : endings) {
            if (normalized.equals(ending)
                    || normalized.endsWith(" " + ending)) {
                return true;
            }
        }
        return false;
    }

    private void speakConversationText(String message, int retry) {
        if (!conversationActive || stopping) return;

        if (conversationTts == null || !conversationTtsReady) {
            if (retry < 10) {
                mainHandler.postDelayed(
                    () -> speakConversationText(message, retry + 1),
                    300
                );
            } else if (conversationEnding) {
                finishConversationSession();
            } else {
                startConversationListening();
            }
            return;
        }

        int result = conversationTts.speak(
            message,
            TextToSpeech.QUEUE_FLUSH,
            null,
            CONVERSATION_TTS_ID
        );

        if (result == TextToSpeech.ERROR) {
            if (conversationEnding) {
                finishConversationSession();
            } else {
                startConversationListening();
            }
        }
    }

    private String loadServiceMasterPrompt() {
        StringBuilder prompt = new StringBuilder();

        try (
            InputStream input = getAssets().open(
                "devi_personality_master_prompt.txt"
            );
            BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, "UTF-8")
            )
        ) {
            String line;
            while ((line = reader.readLine()) != null) {
                prompt.append(line).append("\n");
            }

            if (prompt.length() > 0) {
                return prompt.toString().trim();
            }
        } catch (Exception error) {
            android.util.Log.e(
                "DeviHandsFree",
                "Master prompt load failed",
                error
            );
        }

        return "तुम Devi हो। सरल, स्वाभाविक हिंदी में उपयोगी जवाब दो।";
    }

    private String requestOpenRouter(
        String key,
        String modelName,
        String question,
        String memoryContext
    ) throws Exception {
        URL url = new URL(
            "https://openrouter.ai/api/v1/chat/completions"
        );
        HttpURLConnection connection =
            (HttpURLConnection) url.openConnection();

        connection.setRequestMethod("POST");
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(90000);
        connection.setDoOutput(true);
        connection.setRequestProperty(
            "Authorization", "Bearer " + key
        );
        connection.setRequestProperty(
            "Content-Type", "application/json"
        );

        JSONObject body = new JSONObject();
        body.put("model", modelName);

        JSONArray messages = new JSONArray();

        JSONObject system = new JSONObject();
        system.put("role", "system");
        system.put(
            "content",
            loadServiceMasterPrompt()
                + "\n\nस्थानीय Memory:\n" + memoryContext
        );
        messages.put(system);

        JSONObject user = new JSONObject();
        user.put("role", "user");
        user.put("content", question);
        messages.put(user);

        body.put("messages", messages);
        body.put("max_tokens", 700);

        try (OutputStream output = connection.getOutputStream()) {
            output.write(body.toString().getBytes("UTF-8"));
        }

        String response = readServiceResponse(connection);
        int code = connection.getResponseCode();
        connection.disconnect();

        if (code < 200 || code >= 300) {
            throw new IOException("OpenRouter HTTP " + code);
        }

        return new JSONObject(response)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content");
    }

    private String requestGemini(
        String key,
        String modelName,
        String question,
        String memoryContext
    ) throws Exception {
        String cleanModel = modelName.startsWith("models/")
            ? modelName.substring("models/".length())
            : modelName;

        URL url = new URL(
            "https://generativelanguage.googleapis.com/v1beta/models/"
                + Uri.encode(cleanModel) + ":generateContent"
        );

        HttpURLConnection connection =
            (HttpURLConnection) url.openConnection();

        connection.setRequestMethod("POST");
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(90000);
        connection.setDoOutput(true);
        connection.setRequestProperty(
            "Content-Type", "application/json"
        );
        connection.setRequestProperty("x-goog-api-key", key);

        JSONObject questionPart = new JSONObject();
        questionPart.put("text", question);

        JSONArray parts = new JSONArray();
        parts.put(questionPart);

        JSONObject content = new JSONObject();
        content.put("parts", parts);

        JSONArray contents = new JSONArray();
        contents.put(content);

        JSONObject systemPart = new JSONObject();
        systemPart.put(
            "text",
            loadServiceMasterPrompt()
                + "\n\nस्थानीय Memory:\n" + memoryContext
        );

        JSONArray systemParts = new JSONArray();
        systemParts.put(systemPart);

        JSONObject systemInstruction = new JSONObject();
        systemInstruction.put("parts", systemParts);

        JSONObject body = new JSONObject();
        body.put("systemInstruction", systemInstruction);
        body.put("contents", contents);

        try (OutputStream output = connection.getOutputStream()) {
            output.write(body.toString().getBytes("UTF-8"));
        }

        String response = readServiceResponse(connection);
        int code = connection.getResponseCode();
        connection.disconnect();

        if (code < 200 || code >= 300) {
            throw new IOException("Gemini HTTP " + code);
        }

        return new JSONObject(response)
            .getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text");
    }

    private String readServiceResponse(
        HttpURLConnection connection
    ) throws Exception {
        int code = connection.getResponseCode();

        InputStream stream = (code >= 200 && code < 300)
            ? connection.getInputStream()
            : connection.getErrorStream();

        if (stream == null) {
            throw new IOException("Server ने खाली response दिया।");
        }

        StringBuilder result = new StringBuilder();

        try (
            BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, "UTF-8")
            )
        ) {
            String line;
            while ((line = reader.readLine()) != null) {
                result.append(line);
            }
        }

        return result.toString();
    }

    private void startConversationListening() {
        if (stopping || !conversationActive || conversationEnding) return;
        if (conversationRecognizer == null) return;

        try {
            Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            );
            intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            );
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN");
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);

            conversationRecognizer.startListening(intent);
        } catch (Exception error) {
            finishConversationSession();
        }
    }

    private void finishConversationSession() {
        if (!conversationActive && !conversationEnding) return;

        conversationActive = false;
        conversationEnding = false;
        conversationTtsReady = false;

        if (conversationRecognizer != null) {
            try {
                conversationRecognizer.cancel();
                conversationRecognizer.destroy();
            } catch (Exception ignored) { }
            conversationRecognizer = null;
        }

        if (conversationTts != null) {
            try {
                conversationTts.stop();
                conversationTts.shutdown();
            } catch (Exception ignored) { }
            conversationTts = null;
        }

        wakeDetected = false;
        if (!stopping) acquireWakeLock();

        if (!stopping && model != null) {
            modelExecutor.execute(() -> {
                try {
                    startRecognition();
                } catch (Exception error) {
                    showServiceError(
                        "Wake Word दोबारा शुरू नहीं हुआ: "
                            + error.getMessage()
                    );
                }
            });
        }
    }

    private void showWakeNotification() {

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.putExtra("devi_wake_detected", true);
        openIntent.addFlags(
            Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
        );

        PendingIntent openPendingIntent =
            PendingIntent.getActivity(
                this,
                8104,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT
                    | PendingIntent.FLAG_IMMUTABLE
            );

        Notification notification =
            createNotificationBuilder(WAKE_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("हे देवी!")
                .setContentText("Devi से बात करने के लिए टैप करें")
                .setContentIntent(openPendingIntent)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_CALL)
                .setPriority(Notification.PRIORITY_HIGH)
                .build();

        NotificationManager manager =
            getSystemService(NotificationManager.class);

        if (manager != null) {
            manager.notify(WAKE_NOTIFICATION_ID, notification);
        }
    }

    private void showServiceError(String message) {
        Notification notification =
            createNotificationBuilder(SERVICE_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Devi Wake Word समस्या")
                .setContentText(message)
                .setAutoCancel(true)
                .build();

        NotificationManager manager =
            getSystemService(NotificationManager.class);

        if (manager != null) {
            manager.notify(SERVICE_NOTIFICATION_ID + 1, notification);
        }
    }

    @Override
    public void onFinalResult(String hypothesis) {
        // Continuous SpeechService normally remains active until stopped.
    }

    @Override
    public void onError(Exception exception) {
        showServiceError(
            "Microphone recognition error: " + exception.getMessage()
        );
        stopSelf();
    }

    @Override
    public void onTimeout() {
        // No timeout is configured for continuous wake-word listening.
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        stopping = true;
        conversationActive = false;
        conversationEnding = false;
        conversationTtsReady = false;

        mainHandler.removeCallbacksAndMessages(null);

        if (conversationRecognizer != null) {
            try {
                conversationRecognizer.cancel();
                conversationRecognizer.destroy();
            } catch (Exception ignored) { }
            conversationRecognizer = null;
        }

        if (conversationTts != null) {
            try {
                conversationTts.stop();
                conversationTts.shutdown();
            } catch (Exception ignored) { }
            conversationTts = null;
        }

        conversationExecutor.shutdownNow();
        stopSpeechRecognition();

        if (recognizer != null) {
            try {
                recognizer.close();
            } catch (Exception ignored) { }
            recognizer = null;
        }

        if (model != null) {
            try {
                model.close();
            } catch (Exception ignored) { }
            model = null;
        }

        releaseWakeLock();
        modelExecutor.shutdownNow();

        NotificationManager manager =
            getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(WAKE_NOTIFICATION_ID);
        }

        super.onDestroy();
    }
}
