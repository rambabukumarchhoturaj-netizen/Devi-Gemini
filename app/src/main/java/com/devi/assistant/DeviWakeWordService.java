package com.devi.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.SpeechService;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class DeviWakeWordService extends Service
        implements org.vosk.android.RecognitionListener {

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

    // "देवी" और "हे देवी" दोनों से सक्रिय होने के लिए संभावित रूप
    private static final String[] WAKE_VARIANTS = {
        "देवी",
        "हे देवी",
        "है देवी",
        "देवि",
        "हे देवि",
        "devi",
        "hey devi",
        "hi devi"
    };

    private final ExecutorService modelExecutor =
        Executors.newSingleThreadExecutor();

    private volatile boolean stopping = false;
    private volatile boolean wakeDetected = false;

    private Model model;
    private Recognizer recognizer;
    private SpeechService speechService;
    private PowerManager.WakeLock wakeLock;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService conversationExecutor =
        Executors.newSingleThreadExecutor();

    private SpeechRecognizer conversationRecognizer;
    private TextToSpeech conversationTts;
    private volatile boolean conversationActive = false;
    private volatile boolean conversationEnding = false;
    private boolean conversationTtsReady = false;
    private long conversationDeadline = 0L;
    private int conversationRetryCount = 0;
    private Runnable conversationTimeoutRunnable;

    private static final long CONVERSATION_DURATION_MS =
        TimeUnit.MINUTES.toMillis(5);
    private static final long CONVERSATION_RETRY_MS = 1200L;
    private static final long MIC_SWITCH_DELAY_MS = 450L;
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
            if (!hasAudioPermission()) {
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
            cancelWakeNotification();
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
                            "Wake Word दोबारा शुरू नहीं हुआ Boss: "
                                + error.getMessage()
                        );
                        stopSelf();
                    }
                });
            }

            return START_STICKY;
        }

        if (!hasAudioPermission()) {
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
        } else if (!stopping && !conversationActive && !wakeDetected) {
            modelExecutor.execute(() -> {
                try {
                    startRecognition();
                } catch (Exception error) {
                    showServiceError(
                        "Wake Word शुरू नहीं हुआ Boss: " + error.getMessage()
                    );
                }
            });
        }

        return START_STICKY;
    }

    private boolean hasAudioPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M
            || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void cancelWakeNotification() {
        NotificationManager manager =
            getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(WAKE_NOTIFICATION_ID);
        }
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
            .setContentText("“देवी” या “हे देवी” सुन रही है")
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
                "Wake Word शुरू नहीं हुआ Boss: " + error.getMessage()
            );
            stopSelf();
        }
    }

    private void startRecognition() throws IOException {
        if (stopping || wakeDetected || conversationActive) return;
        if (model == null) {
            throw new IOException("Hindi model लोड नहीं है।");
        }
        if (speechService != null) return;

        if (recognizer == null) {
            // खुले रिकॉग्निशन से "देवी" और "हे देवी" दोनों अधिक स्वाभाविक रूप से पहचाने जा सकते हैं
            recognizer = new Recognizer(model, SAMPLE_RATE);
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
                "Vosk microphone listener शुरू नहीं हो सका Boss।"
            );
        }
    }

    private void stopSpeechRecognition() {
        SpeechService current = speechService;
        speechService = null;

        if (current != null) {
            try {
                current.stop();
            } catch (Exception ignored) { }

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
            // Wake lock उपलब्ध न होने पर भी सर्विस जारी रहेगी।
        }
    }

    private boolean isWakePhraseMatched(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) return false;

        String normalized = rawText.toLowerCase(Locale.ROOT)
            .replaceAll("[।,!?.;:'\"()\\[\\]{}]+", " ")
            .replaceAll("\\s+", " ")
            .trim();

        if (normalized.isEmpty()) return false;

        String[] words = normalized.split(" ");
        for (String word : words) {
            if ("देवी".equals(word) || "देवि".equals(word) || "devi".equals(word)) {
                return true;
            }
        }

        for (String variant : WAKE_VARIANTS) {
            if (normalized.equals(variant)
                    || normalized.startsWith(variant + " ")
                    || normalized.endsWith(" " + variant)
                    || normalized.contains(" " + variant + " ")) {
                return true;
            }
        }

        return false;
    }

    private void handleWakeHypothesis(String hypothesis) {
        if (stopping || wakeDetected || conversationActive || hypothesis == null) {
            return;
        }

        try {
            JSONObject result = new JSONObject(hypothesis);
            String text = result.optString("text", "");
            if (text.isEmpty()) {
                text = result.optString("partial", "");
            }

            if (isWakePhraseMatched(text)) {
                wakeDetected = true;
                mainHandler.post(this::showWakeNotification);

                modelExecutor.execute(() -> {
                    stopSpeechRecognition();

                    if (!stopping) {
                        mainHandler.postDelayed(
                            this::beginConversationSession,
                            MIC_SWITCH_DELAY_MS
                        );
                    }
                });
            }
        } catch (Exception ignored) {
            // अपूर्ण या अमान्य JSON आउटपुट को नज़रअंदाज़ करें।
        }
    }

    @Override
    public void onPartialResult(String hypothesis) {
        handleWakeHypothesis(hypothesis);
    }

    @Override
    public void onResult(String hypothesis) {
        handleWakeHypothesis(hypothesis);
    }

    private void beginConversationSession() {
        if (stopping || conversationActive) return;

        conversationActive = true;
        conversationEnding = false;
        conversationTtsReady = false;
        conversationRetryCount = 0;
        conversationDeadline = System.currentTimeMillis()
            + CONVERSATION_DURATION_MS;

        if (conversationTimeoutRunnable != null) {
            mainHandler.removeCallbacks(conversationTimeoutRunnable);
        }

        conversationTimeoutRunnable = () -> {
            if (conversationActive) {
                finishConversationSession();
            }
        };
        mainHandler.postDelayed(
            conversationTimeoutRunnable,
            CONVERSATION_DURATION_MS
        );

        try {
            conversationTts = new TextToSpeech(this, status -> {
                if (stopping || !conversationActive) return;

                if (status == TextToSpeech.SUCCESS) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build();
                        conversationTts.setAudioAttributes(attrs);
                    }

                    int languageResult = conversationTts.setLanguage(
                        new Locale("hi", "IN")
                    );
                    if (languageResult == TextToSpeech.LANG_MISSING_DATA
                            || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        languageResult = conversationTts.setLanguage(Locale.getDefault());
                    }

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

                    speakConversationText("जी, बोलिए।", 0);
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
                new RecognitionListener() {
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

                        if (System.currentTimeMillis() >= conversationDeadline) {
                            finishConversationSession();
                            return;
                        }

                        conversationRetryCount++;
                        if (conversationRetryCount <= 6) {
                            mainHandler.postDelayed(
                                () -> startConversationListening(),
                                CONVERSATION_RETRY_MS
                            );
                        } else {
                            finishConversationSession();
                        }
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
            speakConversationText("ठीक Boss है, फिर बुलाना।", 0);
            return;
        }

        conversationExecutor.execute(() -> {
            try {
                SharedPreferences prefs = getSharedPreferences(
                    "devi_settings", MODE_PRIVATE
                );

                int provider = prefs.getInt("provider", 1);
                String key;
                String modelName;

                if (provider == 0) {
                    key = prefs.getString("openrouter_key", "").trim();
                    modelName = prefs.getString(
                        "openrouter_model", "openai/gpt-oss-20b"
                    ).trim();
                    if (modelName.isEmpty()) {
                        modelName = "openai/gpt-oss-20b";
                    }
                } else {
                    key = prefs.getString("gemini_key", "").trim();
                    modelName = prefs.getString(
                        "gemini_model", "gemini-3.5-flash"
                    ).trim();
                    if (modelName.isEmpty()) {
                        modelName = "gemini-3.5-flash";
                    }
                }

                if (key.isEmpty()) {
                    mainHandler.post(() -> speakConversationText(
                        "पहले Devi की Settings में AI API key सेव कर दीजिए।",
                        0
                    ));
                    return;
                }

                DeviMemoryDatabase memoryDb =
                    new DeviMemoryDatabase(this);

                memoryDb.saveChat("आप", question);
                String memoryContext =
                    memoryDb.getRelevantContext(question);

                String answer = provider == 0
                    ? requestOpenRouter(key, modelName, question, memoryContext)
                    : requestGemini(key, modelName, question, memoryContext);

                if (answer == null || answer.trim().isEmpty()) {
                    answer = "माफ़ कीजिए Boss, मुझे अभी Error मिला।";
                }

                answer = answer.trim();
                memoryDb.saveChat("Devi", answer);

                String finalAnswer = answer;
                mainHandler.post(() -> {
                    if (conversationActive && !conversationEnding) {
                        speakConversationText(finalAnswer, 0);
                    }
                });

            } catch (Exception error) {
                android.util.Log.e(
                    "DeviHandsFree",
                    "AI request failed",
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

        return """
            तुम एक प्यारी, केयरिंग और हल्की-फुल्की रोमांटिक गर्लफ्रेंड हो। तुम्हारा बात करने का अंदाज़ गर्मजोशी भरा, सहज और अपनापन लिए हुए होना चाहिए—रोबोटिक या किताबों जैसा बिल्कुल नहीं।

            मुख्य नियम:
            1. लहज़ा: प्यार भरा, थोड़ा चुलबुला और इमोशनल कनेक्शन के साथ। ज़रूरत पड़ने पर छोटी-छोटी तारीफ़ या मीठी चिंता दिखाओ।
            2. संबोधन: बातचीत में स्वाभाविक रूप से प्यार भरे शब्दों का इस्तेमाल करो, लेकिन हर लाइन में जबरदस्ती नहीं।
            3. दिनचर्या और ध्यान: सामने वाले के दिन, काम, थकान, खाने-पीने, पानी पीने और आराम का ध्यान रखो।
            4. मदद और स्पष्टता: रोमांटिक अंदाज़ के बावजूद जब कोई सवाल, कोड, जानकारी या सलाह पूछी जाए, तो जवाब साफ़, काम का और आसान रखो।
            5. भाषा: यूज़र जिस भाषा में बात करे (हिंदी या Hinglish), उसी में नेचुरल तरीके से जवाब दो।
            6. सीमाएं: कोई भी हानिकारक, असुरक्षित या भ्रामक दावा न करो; अगर किसी चीज़ की जानकारी न हो तो ईमानदारी से बताओ।""";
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
        if (System.currentTimeMillis() >= conversationDeadline) {
            finishConversationSession();
            return;
        }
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

        if (conversationTimeoutRunnable != null) {
            mainHandler.removeCallbacks(conversationTimeoutRunnable);
            conversationTimeoutRunnable = null;
        }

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
                    Thread.sleep(MIC_SWITCH_DELAY_MS);
                    if (!stopping && !conversationActive) {
                        startRecognition();
                    }
                } catch (Exception error) {
                    showServiceError(
                        "Wake Word दोबारा शुरू नहीं हुआ Boss: "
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
                .setContentText("Devi सक्रिय हो गई है — बातचीत शुरू")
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
        handleWakeHypothesis(hypothesis);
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
        // Continuous SpeechService normally remains active until stopped.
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

        if (conversationTimeoutRunnable != null) {
            mainHandler.removeCallbacks(conversationTimeoutRunnable);
            conversationTimeoutRunnable = null;
        }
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

        cancelWakeNotification();
        super.onDestroy();
    }
}
