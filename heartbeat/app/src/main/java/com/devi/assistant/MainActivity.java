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

import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import android.graphics.Canvas;
import android.graphics.Paint;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.framework.image.MediaImageBuilder;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.common.util.concurrent.ListenableFuture;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends ComponentActivity {
    private static final int REQ_CAMERA = 101;
    private static final int REQ_CAMERA_CAPTURE = 104;
    private static final int REQ_LIVE_VISION_CAMERA = 105;
    private static final int REQ_GALLERY = 102;
    private static final int REQ_AUDIO_PERMISSION = 103;
    private static final int REQ_WAKE_WORD_PERMISSION = 106;
    private static final int REQ_HOME_PHOTOS = 107;
    private static final int REQ_LOCATION = 109;
    private static final int REQ_APP_PERMISSION = 110;
    private static final int MAX_UPLOADED_HOME_PHOTOS = 20;

    private EditText openRouterKey, geminiKey, groqKey, questionInput;
    private EditText openRouterModelInput, geminiModelInput, groqModelInput;
    private LinearLayout openRouterSettingsSection, geminiSettingsSection, groqSettingsSection;
    private android.widget.CheckBox fallbackEnabledCheckBox, ttsAutoReadCheckBox;
    private DeviThemePalette themePalette;
    private DeviSecretStore secretStore;
    private DeviApiProviderManager providerManager;

    private Spinner providerSpinner;
    private LinearLayout chatContainer;
    private FrameLayout pageHost;
    private LinearLayout heartbeatPage;
    private WebView heartbeatWebView;
    private LinearLayout launcherScreenTabs;
    private GridLayout launcherAppGrid;
    private int launcherScreenCount = 1;
    private int activeLauncherScreen = 0;
    private TextView voiceAssistantStatus;
    private Button voiceAssistantToggle;
    private WebView workspaceWebView;
    private DeviTermuxBridge termuxBridge;
    private final java.util.Set<Integer> heartbeatExecutionIds =
        java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private TextView geminiChatStatus, geminiVoiceStatus;
    private final java.util.concurrent.atomic.AtomicInteger heartbeatChatRequestIds =
        new java.util.concurrent.atomic.AtomicInteger(7000);
    private volatile String pendingLocationQuestion;
    private volatile boolean geminiConnectionVerified = false;
    private volatile java.util.List<GeminiModelCatalog.Model> discoveredTextModels;

    private final java.util.HashMap<View, float[]> normalActionPositions =
        new java.util.HashMap<>();
    private ScrollView chatScroll;
    private TextView status;
    private ImageView photoPreview;
    private Bitmap selectedImage;
    private Dialog cameraDialog;
    private ImageCapture imageCapture;
    private PreviewView liveVisionPreviewView;
    private TextView liveVisionStatus;
    private TextView liveVisionGesture;
    private ImageAnalysis liveVisionAnalysis;
    private volatile HandLandmarker handLandmarker;
    private final Object liveVisionLock = new Object();
    private volatile boolean liveVisionDestroyed = false;
    private final ExecutorService liveVisionExecutor =
        Executors.newSingleThreadExecutor();
    private volatile boolean liveVisionRunning = false;
    private volatile boolean liveVisionStarting = false;
    private boolean liveVisionCameraBound = false;
    private long liveVisionLastTimestamp = 0;
    private ProcessCameraProvider cameraProvider;
    private TextToSpeech tts;
    private MediaPlayer voicePreviewPlayer;
    private File voicePreviewFile;
    private int voicePreviewToken = 0;
    private SpeechRecognizer speechRecognizer;
    private boolean voiceLive = false;
    private boolean ttsReady = false;
    private int voiceRetryCount = 0;
    private int voiceSessionId = 0;
    private int voiceAttemptId = 0;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService apiCheckExecutor = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private final ArrayList<String> builtInHomePhotos = new ArrayList<>();
    private final ArrayList<File> uploadedHomePhotos = new ArrayList<>();
    private boolean hasHomeResumed = false;
    private boolean homeBackgrounded = false;
    private boolean suppressHomeRotationOnResume = false;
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
    private volatile String workspacePtySessionId = "";
    private volatile String workspacePtyWorkingDirectory = "";
    private android.widget.CheckBox localModelCheckBox;
    private int bg = Color.rgb(245, 243, 251);
    private int panel = Color.WHITE;
    private int purple = Color.rgb(111, 96, 176);
    private int blue = Color.rgb(82, 126, 190);

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("devi_settings", MODE_PRIVATE);
        themePalette = new DeviThemePalette(prefs.getString("devi_theme", DeviThemePalette.MAYA));
        bg = themePalette.background(); panel = themePalette.panel();
        purple = themePalette.accent(); blue = themePalette.blue();
        secretStore = new DeviSecretStore(this);
        providerManager = new DeviApiProviderManager();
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
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        if (themePalette.isLight()) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (android.os.Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
        buildScreen();
        initSpeechAndTts();
        loadSettings();
        loadHomePhotoCollections();
        applySavedHomePhoto();
    }

    private GradientDrawable rounded(int color, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(themePalette == null ? color : themePalette.surfaceColor(color));
        d.setCornerRadius(dp(18));
        d.setStroke(dp(1), themePalette == null ? stroke : themePalette.surfaceColor(stroke));
        return d;
    }

    private TextView label(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(themePalette == null ? color : themePalette.labelColor(color));
        return t;
    }

    private Button makeButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        int resolved = themePalette == null ? color : themePalette.buttonColor(color);
        b.setTextColor(themePalette == null ? Color.WHITE : themePalette.buttonTextColor(resolved));
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(rounded(resolved, themePalette == null ? color : themePalette.border()));
        b.setElevation(dp(themePalette != null && themePalette.name().equals(DeviThemePalette.MAYA) ? 4 : 1));
        return b;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }














    private void addChatMessage(String sender, String message, boolean assistant) {
        addChatMessage(sender, message, assistant,
            java.util.UUID.randomUUID().toString());
    }

    private void addChatMessage(String sender, String message, boolean assistant,
                                String messageId) {
        if (chatContainer == null) return;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(assistant ? Gravity.START : Gravity.END);
        row.setPadding(0, dp(7), 0, dp(7));

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(14), dp(10), dp(14), dp(9));
        int bubbleColor = themePalette != null && themePalette.isLight()
            ? (assistant ? themePalette.panel() : 0xFFE9E7F6)
            : (assistant ? 0xFF0B0C0F : 0xFF25262B);
        bubble.setBackground(rounded(bubbleColor,
            themePalette != null && themePalette.isLight() ? themePalette.border()
                : (assistant ? 0xFF0B0C0F : 0xFF34363D)));
        TextView heading = label(assistant ? "Devi" : "आप", 12,
            assistant ? 0xFFB5B7C0 : 0xFFD7D9E0);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        bubble.addView(heading);
        TextView body = label(message, 16, themePalette != null && themePalette.isLight()
            ? themePalette.text() : 0xFFF2F3F5);
        body.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.82f));
        body.setTextIsSelectable(true);
        body.setPadding(0, dp(4), 0, dp(2));
        bubble.addView(body);

        if (assistant) {
            row.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        } else {
            row.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        }

        if (assistant) {
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            actions.setPadding(0, dp(3), 0, 0);
            String[] symbols = {"⧉", "♡", "👎", "💬", "🔊", "↗"};
            TextView[] controls = new TextView[symbols.length];
            for (int i = 0; i < symbols.length; i++) {
                TextView action = label(symbols[i], 16, 0xFF9A9DA7);
                action.setGravity(Gravity.CENTER);
                action.setPadding(dp(6), dp(3), dp(6), dp(3));
                action.setContentDescription(new String[] {
                    "कॉपी", "पसंद", "नापसंद", "फीडबैक लिखें",
                    "जवाब सुनें", "शेयर"
                }[i]);
                actions.addView(action, new LinearLayout.LayoutParams(-2, dp(34)));
                controls[i] = action;
            }
            android.content.SharedPreferences feedback =
                getSharedPreferences("devi_chat_feedback", MODE_PRIVATE);
            String key = "message_" + messageId;
            int saved = feedback.getInt(key, 0);
            if (saved == 1) controls[1].setText("♥");
            if (saved == -1) controls[2].setText("👎✓");
            if (feedback.contains(key + "_comment")) controls[3].setText("💬✓");

            controls[0].setOnClickListener(v -> {
                android.content.ClipboardManager cb =
                    (android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                if (cb != null) {
                    cb.setPrimaryClip(ClipData.newPlainText("Devi जवाब", message));
                    Toast.makeText(this, "जवाब कॉपी हो गया", Toast.LENGTH_SHORT).show();
                }
            });
            controls[1].setOnClickListener(v -> {
                int n = feedback.getInt(key, 0) == 1 ? 0 : 1;
                feedback.edit().putInt(key, n).apply();
                controls[1].setText(n == 1 ? "♥" : "♡");
                controls[2].setText("👎");
                controls[1].setTextColor(n == 1 ? 0xFFFF80C8 : 0xFF9A9DA7);
                controls[2].setTextColor(0xFF9A9DA7);
            });
            controls[2].setOnClickListener(v -> {
                int n = feedback.getInt(key, 0) == -1 ? 0 : -1;
                feedback.edit().putInt(key, n).apply();
                controls[2].setText(n == -1 ? "👎✓" : "👎");
                controls[1].setText("♡");
                controls[2].setTextColor(n == -1 ? 0xFFFFA080 : 0xFF9A9DA7);
                controls[1].setTextColor(0xFF9A9DA7);
            });
            controls[3].setOnClickListener(v -> {
                EditText comment = new EditText(this);
                comment.setHint("इस जवाब में क्या सुधार होना चाहिए?");
                comment.setMinLines(3);
                comment.setGravity(Gravity.TOP | Gravity.START);
                comment.setText(feedback.getString(key + "_comment", ""));
                new AlertDialog.Builder(this).setTitle("Devi के जवाब पर Feedback")
                    .setView(comment).setNegativeButton("रद्द", null)
                    .setPositiveButton("सेव करें", (d, w) -> {
                        String value = comment.getText().toString().trim();
                        if (!value.isEmpty()) {
                            feedback.edit().putString(key + "_comment", value)
                                .putString(key + "_answer", message).apply();
                            controls[3].setText("💬✓");
                        }
                    }).show();
            });
            controls[4].setOnClickListener(v -> {
                if (tts != null && tts.isSpeaking()) {
                    tts.stop(); controls[4].setText("🔊");
                } else if (ttsReady && tts != null) {
                    tts.speak(voiceMind == null ? message : voiceMind.prepareForSpeech(message),
                        TextToSpeech.QUEUE_FLUSH, null, "devi_message_" + messageId);
                    controls[4].setText("⏹");
                } else Toast.makeText(this, "आवाज़ उपलब्ध नहीं है", Toast.LENGTH_SHORT).show();
            });
            controls[5].setOnClickListener(v -> {
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType("text/plain");
                intent.putExtra(Intent.EXTRA_TEXT, message);
                startActivity(Intent.createChooser(intent, "Devi का जवाब शेयर करें"));
            });
            bubble.addView(actions);
        }

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, dp(2), 0, dp(2));
        chatContainer.addView(row, params);
        if (chatScroll != null) chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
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
                    finish();
                }
            }
        );
    }









    private File getUploadedHomePhotoDirectory() {
        File dir = new File(getFilesDir(), "devi_uploaded_photos");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private void loadHomePhotoCollections() {
        builtInHomePhotos.clear();
        uploadedHomePhotos.clear();

        try {
            String[] names = getAssets().list("devi_photos");
            if (names != null) {
                for (String name : names) {
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                            || lower.endsWith(".png") || lower.endsWith(".webp")) {
                        builtInHomePhotos.add(name);
                    }
                }
            }
            Collections.sort(builtInHomePhotos,
                String.CASE_INSENSITIVE_ORDER);
        } catch (Exception e) {
            android.util.Log.e("DeviPhotos", "Built-in photo listing failed", e);
        }

        File[] files = getUploadedHomePhotoDirectory().listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile() && file.getName().endsWith(".photo")) {
                    uploadedHomePhotos.add(file);
                }
            }
        }
        Collections.sort(uploadedHomePhotos,
            (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
    }

    private ArrayList<String> getHomePhotoSequence() {
        ArrayList<String> sequence = new ArrayList<>();
        String mode = prefs.getString("home_photo_mode", "combined");

        if ("builtin".equals(mode) || "combined".equals(mode)) {
            for (String name : builtInHomePhotos) {
                sequence.add("builtin:" + name);
            }
        }
        if ("uploaded".equals(mode) || "combined".equals(mode)) {
            for (File file : uploadedHomePhotos) {
                sequence.add("uploaded:" + file.getName());
            }
        }

        if (sequence.isEmpty()) {
            for (String name : builtInHomePhotos) {
                sequence.add("builtin:" + name);
            }
        }
        if (sequence.isEmpty()) {
            for (File file : uploadedHomePhotos) {
                sequence.add("uploaded:" + file.getName());
            }
        }
        return sequence;
    }

    private void applySavedHomePhoto() {
        int index = prefs.getInt("home_photo_index", -1);
        ArrayList<String> sequence = getHomePhotoSequence();
        if (index >= 0 && index < sequence.size()) {
            displayHomePhoto(sequence.get(index));
        }
    }

    private void advanceHomePhoto() {
        ArrayList<String> sequence = getHomePhotoSequence();
        if (sequence.isEmpty()) {
            Toast.makeText(this, "कोई Home फोटो उपलब्ध नहीं है।",
                Toast.LENGTH_SHORT).show();
            return;
        }

        int oldIndex = prefs.getInt("home_photo_index", -1);
        int nextIndex = (oldIndex + 1) % sequence.size();

        prefs.edit()
            .putInt("home_photo_index", nextIndex)
            .putString("home_photo_current", sequence.get(nextIndex))
            .apply();

        displayHomePhoto(sequence.get(nextIndex));
    }

    private final class HomePhotoFrame extends FrameLayout {
        private final ImageView photoView;
        private final Matrix photoMatrix = new Matrix();
        private final ScaleGestureDetector scaleDetector;
        private Bitmap photoBitmap;
        private float zoom = 1f;
        private float panX = 0f;
        private float panY = 0f;
        private float lastX;
        private float lastY;
        private float downX;
        private float downY;
        private long downTime;
        private boolean dragging;
        private final int touchSlop;

        HomePhotoFrame(android.content.Context context) {
            super(context);
            setClipChildren(true);
            setClipToPadding(true);

            photoView = new ImageView(context);
            photoView.setScaleType(ImageView.ScaleType.MATRIX);
            photoView.setAlpha(1.0f);
            addView(photoView, new FrameLayout.LayoutParams(-1, -1));

            touchSlop = android.view.ViewConfiguration
                .get(context).getScaledTouchSlop();

            scaleDetector = new ScaleGestureDetector(
                context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        zoom = Math.max(1f, Math.min(4f,
                            zoom * detector.getScaleFactor()));
                        updatePhotoMatrix();
                        return true;
                    }
                }
            );
        }

        void setPhoto(Bitmap bitmap) {
            photoBitmap = bitmap;
            photoView.setImageBitmap(bitmap);
            zoom = 1f;
            panX = 0f;
            panY = 0f;
            post(this::updatePhotoMatrix);
        }

        private void updatePhotoMatrix() {
            if (photoBitmap == null || getWidth() <= 0 || getHeight() <= 0) {
                return;
            }

            float base = Math.max(
                (float) getWidth() / photoBitmap.getWidth(),
                (float) getHeight() / photoBitmap.getHeight()
            );
            float scale = base * zoom;
            float imageWidth = photoBitmap.getWidth() * scale;
            float imageHeight = photoBitmap.getHeight() * scale;

            float minX = getWidth() - imageWidth;
            float minY = getHeight() - imageHeight;
            float x = Math.max(minX, Math.min(0f,
                (getWidth() - imageWidth) / 2f + panX));
            float y = Math.max(minY, Math.min(0f,
                (getHeight() - imageHeight) / 2f + panY));

            panX = x - (getWidth() - imageWidth) / 2f;
            panY = y - (getHeight() - imageHeight) / 2f;

            photoMatrix.reset();
            photoMatrix.setScale(scale, scale);
            photoMatrix.postTranslate(x, y);
            photoView.setImageMatrix(photoMatrix);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            updatePhotoMatrix();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();

            if (action == MotionEvent.ACTION_DOWN) {
                downX = lastX = event.getX();
                downY = lastY = event.getY();
                downTime = event.getEventTime();
                dragging = false;
                return false;
            }

            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                return true;
            }

            if (action == MotionEvent.ACTION_MOVE
                    && event.getPointerCount() == 1
                    && event.getEventTime() - downTime >= 500
                    && Math.hypot(event.getX() - downX,
                                  event.getY() - downY) > touchSlop) {
                dragging = true;
                lastX = event.getX();
                lastY = event.getY();
                return true;
            }

            return dragging;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            scaleDetector.onTouchEvent(event);
            int action = event.getActionMasked();

            if (action == MotionEvent.ACTION_DOWN) {
                lastX = event.getX();
                lastY = event.getY();
                return true;
            }

            if (action == MotionEvent.ACTION_MOVE) {
                if (!scaleDetector.isInProgress()
                        && event.getPointerCount() == 1) {
                    float dx = event.getX() - lastX;
                    float dy = event.getY() - lastY;
                    panX += dx;
                    panY += dy;
                    updatePhotoMatrix();
                }
                lastX = event.getX();
                lastY = event.getY();
                return true;
            }

            if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                return true;
            }
            return true;
        }
    }

    private void displayHomePhoto(String token) {
        if (homePhotoFrame == null || token == null) return;

        Bitmap bitmap = null;
        try {
            if (token.startsWith("builtin:")) {
                String name = token.substring("builtin:".length());
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 2;
                try (InputStream in =
                        getAssets().open("devi_photos/" + name)) {
                    bitmap = BitmapFactory.decodeStream(in, null, options);
                }
            } else if (token.startsWith("uploaded:")) {
                String name = token.substring("uploaded:".length());
                File file = new File(getUploadedHomePhotoDirectory(), name);
                if (file.isFile()) {
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inSampleSize = 2;
                    bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
                }
            }

            if (bitmap != null) {
                homePhotoFrame.setPhoto(bitmap);
            }
        } catch (Exception e) {
            android.util.Log.e("DeviPhotos", "Could not display " + token, e);
        }
    }





    private int importHomePhotos(Intent data) {
        int imported = 0;
        int remaining = MAX_UPLOADED_HOME_PHOTOS - uploadedHomePhotos.size();
        if (remaining <= 0) {
            Toast.makeText(this, "Uploaded Photo Library में 20 फोटो पहले से हैं।",
                Toast.LENGTH_LONG).show();
            return 0;
        }

        ArrayList<Uri> selected = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) selected.add(uri);
            }
        } else if (data.getData() != null) {
            selected.add(data.getData());
        }

        for (Uri uri : selected) {
            if (imported >= remaining) break;
            File destination = new File(
                getUploadedHomePhotoDirectory(),
                "home_" + System.currentTimeMillis() + "_"
                    + imported + ".photo"
            );

            try (InputStream in = getContentResolver().openInputStream(uri);
                 OutputStream out = new java.io.FileOutputStream(destination)) {
                if (in == null) continue;
                byte[] buffer = new byte[16384];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                }
                if (destination.length() > 0) {
                    imported++;
                } else {
                    destination.delete();
                }
            } catch (Exception e) {
                destination.delete();
                android.util.Log.e("DeviPhotos", "Photo import failed", e);
            }
        }

        loadHomePhotoCollections();
        if (imported > 0) {
            prefs.edit().putString("home_photo_mode", "combined").apply();
            advanceHomePhoto();
        }
        Toast.makeText(this,
            imported + " फोटो Devi Library में जोड़ी गईं।",
            Toast.LENGTH_LONG).show();
        return imported;
    }








    private final class WorkspaceJavascriptBridge {
        @JavascriptInterface
        public void requestCommandInDirectory(String command, String workingDirectory) {
            runOnUiThread(() -> requestWorkspaceCommand(command, workingDirectory));
        }
        @JavascriptInterface
        public void connectPersistentTerminal(String workingDirectory) {
            apiCheckExecutor.execute(() -> {
                try {
                    JSONObject session = localMindClient.createTerminal(
                        workingDirectory, 100, 30);
                    String sessionId = session.optString("id", "");
                    runOnUiThread(() -> {
                        workspacePtySessionId = sessionId;
                        workspacePtyWorkingDirectory = session.optString("cwd", workingDirectory);
                        workspaceEvaluate("window.deviPtySessionConnected && window.deviPtySessionConnected("
                            + JSONObject.quote(session.toString()) + ")");
                    });
                } catch (Exception e) {
                    String message = e.getMessage() == null ? "PTY service unavailable" : e.getMessage();
                    runOnUiThread(() -> workspaceEvaluate("window.deviPtyError && window.deviPtyError("
                        + JSONObject.quote(message) + ")"));
                }
            });
        }

        @JavascriptInterface
        public void reconnectPersistentTerminal(String sessionId) {
            apiCheckExecutor.execute(() -> {
                try {
                    JSONObject listing = localMindClient.listTerminals();
                    org.json.JSONArray sessions = listing.optJSONArray("sessions");
                    JSONObject found = null;
                    if (sessions != null) for (int i = 0; i < sessions.length(); i++) {
                        JSONObject candidate = sessions.optJSONObject(i);
                        if (candidate != null && sessionId.equals(candidate.optString("id"))) {
                            found = candidate; break;
                        }
                    }
                    if (found == null) throw new IllegalStateException("Saved terminal session is no longer running");
                    JSONObject restored = found;
                    runOnUiThread(() -> {
                        workspacePtySessionId = sessionId;
                        workspacePtyWorkingDirectory = restored.optString("cwd", "");
                        workspaceEvaluate("window.deviPtySessionConnected && window.deviPtySessionConnected("
                            + JSONObject.quote(restored.toString()) + ")");
                    });
                } catch (Exception e) {
                    String message = e.getMessage() == null ? "Unable to reconnect PTY" : e.getMessage();
                    runOnUiThread(() -> workspaceEvaluate("window.deviPtyError && window.deviPtyError("
                        + JSONObject.quote(message) + ")"));
                }
            });
        }

        @JavascriptInterface
        public void pollPersistentTerminal(String sessionId, long offset) {
            apiCheckExecutor.execute(() -> {
                try {
                    JSONObject result = localMindClient.pollTerminal(sessionId, offset);
                    workspaceEvaluate("window.deviPtyOutput && window.deviPtyOutput("
                        + JSONObject.quote(result.toString()) + ")");
                } catch (Exception e) {
                    String message = e.getMessage() == null ? "PTY poll failed" : e.getMessage();
                    workspaceEvaluate("window.deviPtyError && window.deviPtyError("
                        + JSONObject.quote(message) + ")");
                }
            });
        }

        @JavascriptInterface
        public void closePersistentTerminal() {
            runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                .setTitle("Close persistent terminal?")
                .setMessage("This closes the shell and interrupts any command still running in it.")
                .setNegativeButton("Keep open", null)
                .setPositiveButton("Close terminal", (dialog, which) -> {
                    String sessionId = workspacePtySessionId;
                    apiCheckExecutor.execute(() -> {
                        try {
                            localMindClient.closeTerminal(sessionId);
                            workspacePtySessionId = "";
                            workspacePtyWorkingDirectory = "";
                            workspaceEvaluate("window.deviPtyDisconnected && window.deviPtyDisconnected()");
                        } catch (Exception e) {
                            String message = e.getMessage() == null ? "Unable to close terminal" : e.getMessage();
                            workspaceEvaluate("window.deviPtyError && window.deviPtyError("
                                + JSONObject.quote(message) + ")");
                        }
                    });
                }).show());
        }

        @JavascriptInterface
        public String getConnectionStatus() {
            if (termuxBridge == null || !termuxBridge.isTermuxInstalled()) return "Termux is not installed";
            if (!termuxBridge.hasRunPermission()) return "Termux RUN_COMMAND permission is not granted";
            return "Termux installed · RUN_COMMAND permission granted";
        }
    }


    private void heartbeatEvaluate(String script) {
        if (heartbeatWebView == null) return;
        heartbeatWebView.post(() -> {
            if (heartbeatWebView != null) {
                heartbeatWebView.evaluateJavascript(script, null);
            }
        });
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

        final String key = savedGeminiKey();
        if (key.isEmpty()) {
            heartbeatEvaluate("window.deviChatError && window.deviChatError('Gemini API key सेट नहीं है। Settings → Gemini में key सेव करें।')");
            return;
        }

        final String model = savedGeminiModel();

        apiCheckExecutor.execute(() -> {
            try {
                String location = locationContextForQuestion(question);
                String systemPrompt = loadDeviMasterPrompt();
                if (!location.isEmpty()) {
                    systemPrompt += "\n\nUser's approximate device location: " + location
                        + ". Use it only when the question needs location context.";
                }

                String answer = providerManager.generate(
                    DeviApiProviderManager.GEMINI, key, model,
                    systemPrompt, question, null
                );
                geminiConnectionVerified = true;

                JSONObject payload = new JSONObject()
                    .put("ok", true)
                    .put("response", answer)
                    .put("executable", false)
                    .put("executed", false);

                heartbeatEvaluate("window.deviChatResult && window.deviChatResult("
                    + requestId + "," + JSONObject.quote(payload.toString())
                    + ",\"\",0,0,\"\")");

                try {
                    memoryDb.saveChat("आप", question, currentConversationId);
                    memoryDb.saveChat("Devi", answer, currentConversationId);
                } catch (Exception ignored) { }
            } catch (Exception e) {
                String message = e.getMessage() == null
                    ? "Gemini request असफल" : e.getMessage();
                heartbeatEvaluate("window.deviChatError && window.deviChatError("
                    + JSONObject.quote(message) + ")");
            }
        });
    }

    private String savedGeminiKey() {
        String key = loadProviderSecret("gemini_key");
        return key == null ? "" : key.trim();
    }

    private String savedGeminiModel() {
        String model = prefs == null ? "" : prefs.getString("gemini_model", "");
        return DeviApiProviderManager.normalizeModel(
            model, DeviApiProviderManager.GEMINI);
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
            apiCheckExecutor.execute(() -> {
                if (secretStore.put("gemini_key", clean)) {
                    prefs.edit().remove("gemini_key").apply();
                    geminiConnectionVerified = false;
                    sendGeminiState("API key सुरक्षित रूप से सेव हो गई। अब Test करें।");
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
                .setPositiveButton("Remove", (d, w) -> apiCheckExecutor.execute(() -> {
                    secretStore.remove("gemini_key");
                    prefs.edit().remove("gemini_key").apply();
                    geminiConnectionVerified = false;
                    sendGeminiState("API key हटा दी गई।");
                }))
                .show());
        }

        @android.webkit.JavascriptInterface
        public void testGemini() {
            final String key = savedGeminiKey();
            if (key.isEmpty()) {
                sendGeminiMessage("पहले Gemini API key सेव करें।", true);
                return;
            }
            final String model = savedGeminiModel();
            sendGeminiState("Gemini connection test चल रहा है…");
            apiCheckExecutor.execute(() -> {
                try {
                    java.util.List<GeminiModelCatalog.Model> models =
                        providerManager.discoverTextChatModels(key);
                    discoveredTextModels = models;
                    String resolved =
                        GeminiModelCatalog.resolveSelection(model, models);
                    if (resolved.isEmpty()) {
                        geminiConnectionVerified = false;
                        sendGeminiState("चुना हुआ model अब text chat के लिए उपलब्ध नहीं है। Models में से नया model चुनें।");
                        return;
                    }
                    providerManager.testConnection(
                        DeviApiProviderManager.GEMINI, key, resolved);
                    geminiConnectionVerified = true;
                    prefs.edit().putString("gemini_model", resolved).apply();
                    sendGeminiState("Gemini connection सफल · " + resolved);
                } catch (Exception e) {
                    geminiConnectionVerified = false;
                    sendGeminiMessage(geminiErrorMessage(e), true);
                }
            });
        }

        @android.webkit.JavascriptInterface
        public void refreshGeminiModels() {
            final String key = savedGeminiKey();
            if (key.isEmpty()) {
                sendGeminiMessage("पहले Gemini API key सेव करें।", true);
                return;
            }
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
            geminiConnectionVerified = false;
            sendGeminiState("Model चुना गया: " + id + " · अब Test करें।");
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
        data.put("model", savedGeminiModel());
        data.put("chatStatus", geminiApiStatusText());
        data.put("voiceStatus", liveVoiceStatusText());
        if (note != null) data.put("note", note);

        JSONArray models = new JSONArray();
        java.util.List<GeminiModelCatalog.Model> list = discoveredTextModels;
        if (list != null) {
            for (GeminiModelCatalog.Model item : list) {
                models.put(new JSONObject()
                    .put("id", item.id)
                    .put("name", item.readableName()));
            }
        }
        data.put("models", models);

        JSONArray features = new JSONArray();
        features.put(featureJson("Chat (WebView)", geminiApiStatusText()));
        features.put(featureJson("Live Voice", liveVoiceStatusText()));
        features.put(featureJson("Location queries", locationStatusText()));
        features.put(featureJson("Mind / Memory", "Connected · Local memory"));
        features.put(featureJson("Wake Word", wakeWordStatusText()));
        features.put(featureJson("Gemini Cloud TTS", geminiTtsStatusText()));
        features.put(featureJson("Local AI", localAiStatusText()));
        features.put(featureJson("Heartbeat UI", "Connected · WebView Home"));
        features.put(featureJson("Settings", "Connected · Single in-app page"));
        data.put("features", features);

        data.put("permissions", new JSONObject()
            .put("microphone", micPermissionGranted() ? "granted" : "denied")
            .put("location", hasLocationPermission() ? "granted" : "denied")
            .put("notifications", notificationsPermissionGranted()
                ? "granted" : "denied"));

        return data.toString();
    }

    private JSONObject featureJson(String name, String statusText) throws Exception {
        return new JSONObject().put("name", name).put("status", statusText);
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

    private void workspaceEvaluate(String script) {
        if (workspaceWebView == null) return;
        workspaceWebView.post(() -> {
            if (workspaceWebView != null) {
                workspaceWebView.evaluateJavascript(script, null);
            }
        });
    }

    private void requestWorkspaceCommand(String command, String workingDirectory) {
        if (command == null || command.trim().isEmpty()) return;
        final String exactCommand = command.trim();
        final String exactWorkingDirectory = !workspacePtySessionId.isEmpty()
                && !workspacePtyWorkingDirectory.isEmpty()
            ? workspacePtyWorkingDirectory
            : (workingDirectory == null || workingDirectory.trim().isEmpty()
                ? "/data/data/com.termux/files/home" : workingDirectory.trim());
        new AlertDialog.Builder(this)
            .setTitle("Confirm Termux command")
            .setMessage("यह command आपके Termux environment में चलेगी।\n\n"
                + "Directory: " + exactWorkingDirectory + "\n\n"
                + exactCommand + "\n\nक्या इसे चलाना है?")
            .setNegativeButton("Cancel", (d, w) ->
                workspaceEvaluate("window.deviCommandCancelled && window.deviCommandCancelled()"))
            .setPositiveButton("Run command", (d, w) -> {
                if (!workspacePtySessionId.isEmpty() && localMindClient != null) {
                    String sessionId = workspacePtySessionId;
                    apiCheckExecutor.execute(() -> {
                        try {
                            localMindClient.writeTerminal(sessionId, exactCommand);
                            workspaceEvaluate("window.deviPtyCommandSent && window.deviPtyCommandSent()");
                        } catch (Exception e) {
                            String message = e.getMessage() == null ? "PTY command send failed" : e.getMessage();
                            workspaceEvaluate("window.deviCommandError && window.deviCommandError("
                                + JSONObject.quote(message) + ")");
                        }
                    });
                    return;
                }
                if (termuxBridge == null) {
                    workspaceEvaluate("window.deviCommandError && window.deviCommandError('Termux bridge unavailable')");
                    return;
                }
                termuxBridge.runCommand(exactCommand, exactWorkingDirectory,
                    new DeviTermuxBridge.Callback() {
                        @Override
                        public void onStarted(int id) {
                            workspaceEvaluate("window.deviCommandStarted && window.deviCommandStarted("
                                + id + ")");
                        }
                        @Override
                        public void onError(String message) {
                            workspaceEvaluate("window.deviCommandError && window.deviCommandError("
                                + JSONObject.quote(message) + ")");
                        }
                    });
            })
            .show();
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

    private void saveLauncherScreenCount() {
        prefs.edit()
            .putInt("devi_launcher_screen_count", launcherScreenCount)
            .putInt("devi_launcher_active_screen", activeLauncherScreen)
            .apply();
    }

    private String launcherScreenKey(int screen) {
        return "devi_launcher_apps_" + screen;
    }

    private JSONArray getLauncherPackages(int screen) {
        try {
            return new JSONArray(prefs.getString(
                launcherScreenKey(screen), "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void saveLauncherPackages(int screen, JSONArray packages) {
        prefs.edit().putString(
            launcherScreenKey(screen), packages.toString()).apply();
    }

    private void reorderLauncherApps(String draggedPackage, String targetPackage) {
        JSONArray old = getLauncherPackages(activeLauncherScreen);
        ArrayList<String> items = new ArrayList<>();
        for (int i = 0; i < old.length(); i++) {
            String value = old.optString(i, "");
            if (!value.isEmpty()) items.add(value);
        }

        int from = items.indexOf(draggedPackage);
        int to = items.indexOf(targetPackage);
        if (from < 0 || to < 0 || from == to) return;

        String moved = items.remove(from);
        items.add(Math.min(to, items.size()), moved);

        JSONArray updated = new JSONArray();
        for (String item : items) updated.put(item);
        saveLauncherPackages(activeLauncherScreen, updated);
        refreshLauncherPage();
    }

    private void moveLauncherPackageToScreen(
        String packageName, int sourceScreen, int targetScreen
    ) {
        if (targetScreen < 0 || targetScreen >= launcherScreenCount
                || sourceScreen == targetScreen) return;

        JSONArray target = getLauncherPackages(targetScreen);
        for (int i = 0; i < target.length(); i++) {
            if (packageName.equals(target.optString(i))) {
                Toast.makeText(this, "यह ऐप उस स्क्रीन पर पहले से है।",
                    Toast.LENGTH_SHORT).show();
                return;
            }
        }

        JSONArray source = getLauncherPackages(sourceScreen);
        JSONArray updatedSource = new JSONArray();
        boolean found = false;
        for (int i = 0; i < source.length(); i++) {
            String value = source.optString(i, "");
            if (packageName.equals(value)) found = true;
            else updatedSource.put(value);
        }
        if (!found) return;

        target.put(packageName);
        saveLauncherPackages(sourceScreen, updatedSource);
        saveLauncherPackages(targetScreen, target);
        activeLauncherScreen = targetScreen;
        saveLauncherScreenCount();
        refreshLauncherPage();

        Toast.makeText(this, "ऐप Screen " + (targetScreen + 1)
            + " में भेज दिया गया।", Toast.LENGTH_SHORT).show();
    }

    private void attachLauncherDragHandlers(
        View tile, View dragHandle, String packageName
    ) {
        dragHandle.setOnLongClickListener(v -> {
            ClipData data = ClipData.newPlainText(
                "devi_launcher_package", packageName);
            View.DragShadowBuilder shadow =
                new View.DragShadowBuilder(tile);
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                dragHandle.startDragAndDrop(data, shadow, null, 0);
            } else {
                dragHandle.startDrag(data, shadow, null, 0);
            }
            return true;
        });

        tile.setOnDragListener((view, event) -> {
            switch (event.getAction()) {
                case android.view.DragEvent.ACTION_DRAG_STARTED:
                    return event.getClipDescription() != null
                        && event.getClipDescription().hasMimeType(
                            android.content.ClipDescription.MIMETYPE_TEXT_PLAIN);
                case android.view.DragEvent.ACTION_DRAG_ENTERED:
                    tile.setAlpha(0.65f);
                    return true;
                case android.view.DragEvent.ACTION_DRAG_EXITED:
                    tile.setAlpha(1f);
                    return true;
                case android.view.DragEvent.ACTION_DROP:
                    if (event.getClipData() != null
                            && event.getClipData().getItemCount() > 0) {
                        CharSequence value = event.getClipData()
                            .getItemAt(0).getText();
                        if (value != null) {
                            reorderLauncherApps(value.toString(), packageName);
                        }
                    }
                    tile.setAlpha(1f);
                    return true;
                case android.view.DragEvent.ACTION_DRAG_ENDED:
                    tile.setAlpha(1f);
                    return true;
                default:
                    return true;
            }
        });
    }

    private void refreshLauncherPage() {
        if (launcherPage == null || launcherScreenTabs == null
                || launcherAppGrid == null) return;

        launcherScreenTabs.removeAllViews();
        for (int i = 0; i < launcherScreenCount; i++) {
            final int screen = i;
            Button tab = makeButton(
                "Screen " + (i + 1),
                i == activeLauncherScreen
                    ? themePalette.accent() : themePalette.surface()
            );
            LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(dp(105), dp(40));
            params.setMargins(dp(3), 0, dp(3), 0);
            launcherScreenTabs.addView(tab, params);
            tab.setOnClickListener(v -> {
                activeLauncherScreen = screen;
                saveLauncherScreenCount();
                refreshLauncherPage();
            });
        }

        launcherAppGrid.removeAllViews();
        JSONArray packages = getLauncherPackages(activeLauncherScreen);
        PackageManager pm = getPackageManager();

        for (int i = 0; i < packages.length(); i++) {
            String packageName = packages.optString(i, "");
            if (packageName.isEmpty()) continue;

            Intent launch = pm.getLaunchIntentForPackage(packageName);
            if (launch == null) continue;

            try {
                android.content.pm.ApplicationInfo info =
                    pm.getApplicationInfo(packageName, 0);
                CharSequence appLabel = pm.getApplicationLabel(info);

                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                tile.setPadding(dp(3), dp(7), dp(3), dp(5));

                ImageView icon = new ImageView(this);
                icon.setImageDrawable(pm.getApplicationIcon(info));
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                tile.addView(icon,
                    new LinearLayout.LayoutParams(dp(48), dp(48)));

                TextView dragHandle = label("⠿", 18, themePalette.accent());
                dragHandle.setGravity(Gravity.CENTER);
                dragHandle.setContentDescription("ऐप को खींचकर जगह बदलें");
                tile.addView(dragHandle,
                    new LinearLayout.LayoutParams(-1, dp(24)));

                TextView name = label(appLabel.toString(), 11,
                    themePalette.text());
                name.setGravity(Gravity.CENTER);
                name.setMaxLines(2);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tile.addView(name,
                    new LinearLayout.LayoutParams(-1, dp(34)));

                GridLayout.LayoutParams cell =
                    new GridLayout.LayoutParams();
                cell.width = 0;
                cell.height = dp(104);
                cell.columnSpec = GridLayout.spec(
                    GridLayout.UNDEFINED, 1f);
                cell.setMargins(dp(2), dp(3), dp(2), dp(3));
                launcherAppGrid.addView(tile, cell);
                attachLauncherDragHandlers(tile, dragHandle, packageName);

                tile.setOnClickListener(v -> {
                    Intent open = pm.getLaunchIntentForPackage(packageName);
                    if (open != null) {
                        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        try {
                            startActivity(open);
                        } catch (Exception e) {
                            Toast.makeText(this,
                                "ऐप नहीं खुल सका।", Toast.LENGTH_SHORT).show();
                        }
                    }
                });

                tile.setOnLongClickListener(v -> {
                    final int sourceScreen = activeLauncherScreen;
                    ArrayList<String> actions = new ArrayList<>();
                    if (launcherScreenCount > 1) {
                        actions.add("दूसरी स्क्रीन में भेजें");
                    }
                    actions.add("इस स्क्रीन से हटाएँ");
                    actions.add("रद्द करें");

                    new AlertDialog.Builder(this)
                        .setTitle(appLabel.toString())
                        .setItems(actions.toArray(new String[0]),
                            (dialog, which) -> {
                                String selected = actions.get(which);
                                if (selected.equals("दूसरी स्क्रीन में भेजें")) {
                                    String[] screens =
                                        new String[launcherScreenCount - 1];
                                    int[] screenIds =
                                        new int[launcherScreenCount - 1];
                                    int n = 0;
                                    for (int screen = 0;
                                            screen < launcherScreenCount;
                                            screen++) {
                                        if (screen == sourceScreen) continue;
                                        screenIds[n] = screen;
                                        screens[n] = "Screen " + (screen + 1);
                                        n++;
                                    }
                                    new AlertDialog.Builder(this)
                                        .setTitle("किस स्क्रीन पर भेजें?")
                                        .setItems(screens, (d, selectedScreen) ->
                                            moveLauncherPackageToScreen(
                                                packageName, sourceScreen,
                                                screenIds[selectedScreen]))
                                        .setNegativeButton("Cancel", null)
                                        .show();
                                } else if (selected.equals("इस स्क्रीन से हटाएँ")) {
                                    JSONArray old = getLauncherPackages(sourceScreen);
                                    JSONArray updated = new JSONArray();
                                    for (int j = 0; j < old.length(); j++) {
                                        String value = old.optString(j, "");
                                        if (!packageName.equals(value)) {
                                            updated.put(value);
                                        }
                                    }
                                    saveLauncherPackages(sourceScreen, updated);
                                    refreshLauncherPage();
                                }
                            })
                        .show();
                    return true;
                });
            } catch (Exception ignored) {
            }
        }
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

    private String providerKey(int provider) {
        if (provider == DeviApiProviderManager.OPENROUTER && openRouterKey != null)
            return openRouterKey.getText().toString().trim();
        if (provider == DeviApiProviderManager.GEMINI && geminiKey != null)
            return geminiKey.getText().toString().trim();
        if (provider == DeviApiProviderManager.GROQ && groqKey != null)
            return groqKey.getText().toString().trim();
        return "";
    }

    private String providerModel(int provider) {
        if (provider == DeviApiProviderManager.OPENROUTER && openRouterModelInput != null)
            return openRouterModelInput.getText().toString().trim();
        if (provider == DeviApiProviderManager.GEMINI && geminiModelInput != null)
            return geminiModelInput.getText().toString().trim();
        if (provider == DeviApiProviderManager.GROQ && groqModelInput != null)
            return groqModelInput.getText().toString().trim();
        return "";
    }

    private String savedProviderModel(int provider) {
        String saved = provider == 0 ? prefs.getString("openrouter_model", "")
            : provider == 1 ? prefs.getString("gemini_model", "")
            : prefs.getString("groq_model", "");
        return DeviApiProviderManager.normalizeModel(saved, provider);
    }

    private void loadSettings() {
        if (openRouterKey != null) {
            openRouterKey.setText(loadProviderSecret("openrouter_key"));
        }
        if (geminiKey != null) {
            geminiKey.setText(loadProviderSecret("gemini_key"));
        }
        if (groqKey != null) {
            groqKey.setText(loadProviderSecret("groq_key"));
        }

        int savedProvider = Math.max(0, Math.min(2, prefs.getInt("provider", 1)));
        if (providerSpinner != null) providerSpinner.setSelection(savedProvider);

        String oldModel = prefs.getString("model", "");

        if (openRouterModelInput != null) {
            openRouterModelInput.setText(prefs.getString("openrouter_model",
                savedProvider == 0 ? oldModel : "openrouter/free"));
        }

        if (geminiModelInput != null) {
            geminiModelInput.setText(
                prefs.getString("gemini_model", savedProvider == 1 ? oldModel : DeviApiProviderManager.GEMINI_DEFAULT_MODEL)
            );
        }
        if (groqModelInput != null) groqModelInput.setText(prefs.getString("groq_model", ""));
        updateProviderSettingsVisibility();
    }

    private void updateProviderSettingsVisibility() {
        if (openRouterSettingsSection == null ||
            geminiSettingsSection == null) {
            return;
        }

        boolean openRouter =
            providerSpinner.getSelectedItemPosition() == 0;

        openRouterSettingsSection.setVisibility(
            openRouter ? View.VISIBLE : View.GONE
        );
        geminiSettingsSection.setVisibility(
            providerSpinner.getSelectedItemPosition() == DeviApiProviderManager.GEMINI
                ? View.VISIBLE : View.GONE
        );
        if (groqSettingsSection != null) groqSettingsSection.setVisibility(
            providerSpinner.getSelectedItemPosition() == DeviApiProviderManager.GROQ
                ? View.VISIBLE : View.GONE
        );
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

    private int preferredAiProvider() {
        // Gemini is the main AI engine whenever a Gemini key is configured.
        if (geminiKeyReady()) return DeviApiProviderManager.GEMINI;
        return providerSpinner == null
            ? DeviApiProviderManager.GEMINI
            : providerSpinner.getSelectedItemPosition();
    }

    private String geminiApiStatusText() {
        if (!geminiKeyReady()) return "Pending · Gemini API key सेव नहीं है";
        if (!geminiConnectionVerified) return "Pending · Key saved, Test बाकी";
        return "Connected · " + savedGeminiModel();
    }

    private boolean micPermissionGranted() {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private String liveVoiceStatusText() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            return "Not working · Speech Recognition unavailable";
        }
        if (!micPermissionGranted()) return "Pending · Microphone permission";
        if (!prefs.getBoolean("cloud_use_consent", false)) {
            return "Pending · Cloud consent";
        }
        if (!prefs.getBoolean("paid_api_consent", false)) {
            return "Pending · Paid API consent";
        }
        if (!geminiKeyReady()) return "Pending · Gemini API key";
        if (!geminiConnectionVerified) return "Pending · Gemini key saved, Test बाकी";
        return "Connected · Android STT + Gemini AI";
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
        if (!geminiKeyReady()) return "Pending · Gemini API key";
        if (voice == null || voice.trim().isEmpty()) return "Pending · Voice चुनें";
        return "Connected · Gemini TTS · " + voice;
    }

    private String localAiStatusText() {
        if (localModelCheckBox == null || !localModelCheckBox.isChecked()) {
            return "Not connected · Local AI बंद है";
        }
        return "Pending · Endpoint सेट है, Test बाकी";
    }









    /** Built-in choices shown without any network call. */


















    private void startLiveVision() {
        if (liveVisionRunning || liveVisionStarting || liveVisionDestroyed) return;

        if (checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                new String[]{Manifest.permission.CAMERA},
                REQ_LIVE_VISION_CAMERA
            );
            return;
        }

        closeCameraPreview();
        liveVisionRunning = true;
        liveVisionStarting = true;
        liveVisionLastTimestamp = 0;

        if (liveVisionStatus != null) {
            liveVisionStatus.setText("स्थिति: Hand model तैयार हो रहा है...");
        }
        if (liveVisionGesture != null) {
            liveVisionGesture.setText("Gesture: प्रतीक्षा करें");
        }

        liveVisionExecutor.execute(() -> {
            try {
                BaseOptions baseOptions = BaseOptions.builder()
                    .setModelAssetPath("hand_landmarker.task")
                    .build();

                HandLandmarker.HandLandmarkerOptions options =
                    HandLandmarker.HandLandmarkerOptions.builder()
                        .setBaseOptions(baseOptions)
                        .setRunningMode(RunningMode.VIDEO)
                        .setNumHands(1)
                        .setMinHandDetectionConfidence(0.5f)
                        .setMinHandPresenceConfidence(0.5f)
                        .setMinTrackingConfidence(0.5f)
                        .build();

                HandLandmarker model =
                    HandLandmarker.createFromOptions(this, options);

                synchronized (liveVisionLock) {
                    if (!liveVisionRunning || liveVisionDestroyed) {
                        model.close();
                        return;
                    }
                    handLandmarker = model;
                }

                runOnUiThread(() -> {
                    if (!liveVisionRunning || liveVisionDestroyed || isFinishing()) {
                        liveVisionStarting = false;
                        return;
                    }
                    bindLiveVisionCamera();
                });

            } catch (Exception e) {
                liveVisionRunning = false;
                liveVisionStarting = false;
                runOnUiThread(() -> {
                    if (liveVisionStatus != null) {
                        liveVisionStatus.setText(
                            "Model error: " + e.getMessage()
                        );
                    }
                });
            }
        });
    }

    private void bindLiveVisionCamera() {
        if (!liveVisionRunning || liveVisionPreviewView == null) return;

        try {
            ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(this);

            future.addListener(() -> {
                if (!liveVisionRunning || liveVisionDestroyed || isFinishing()) return;

                try {
                    ProcessCameraProvider provider = future.get();
                    if (!liveVisionRunning || liveVisionDestroyed || isFinishing()) return;
                    cameraProvider = provider;

                    Preview preview = new Preview.Builder().build();
                    preview.setSurfaceProvider(
                        liveVisionPreviewView.getSurfaceProvider()
                    );

                    ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(
                            ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                        )
                        .build();

                    liveVisionAnalysis = analysis;
                    analysis.setAnalyzer(
                        liveVisionExecutor,
                        this::processLiveVisionFrame
                    );

                    liveVisionCameraBound = true;
                    provider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_FRONT_CAMERA,
                        preview,
                        analysis
                    );
                    liveVisionStarting = false;

                    if (liveVisionStatus != null) {
                        liveVisionStatus.setText(
                            "स्थिति: Live Hand Tracking चालू है"
                        );
                    }

                } catch (Exception e) {
                    liveVisionStarting = false;
                    stopLiveVision();
                    if (liveVisionStatus != null) {
                        liveVisionStatus.setText(
                            "Camera error: " + e.getMessage()
                        );
                    }
                }
            }, ContextCompat.getMainExecutor(this));

        } catch (Exception e) {
            liveVisionStarting = false;
            stopLiveVision();
            if (liveVisionStatus != null) {
                liveVisionStatus.setText(
                    "Camera error: " + e.getMessage()
                );
            }
        }
    }

    private void processLiveVisionFrame(ImageProxy imageProxy) {
        MPImage mpImage = null;

        try {
            HandLandmarker activeModel = handLandmarker;
            if (!liveVisionRunning || activeModel == null) return;

            android.media.Image mediaImage = imageProxy.getImage();
            if (mediaImage == null) return;

            mpImage = new MediaImageBuilder(mediaImage).build();

            long timestamp = Math.max(
                android.os.SystemClock.uptimeMillis(),
                liveVisionLastTimestamp + 1
            );
            liveVisionLastTimestamp = timestamp;

            ImageProcessingOptions processingOptions =
                ImageProcessingOptions.builder()
                    .setRotationDegrees(
                        imageProxy.getImageInfo().getRotationDegrees()
                    )
                    .build();

            HandLandmarkerResult result =
                activeModel.detectForVideo(
                    mpImage, processingOptions, timestamp
                );

            final boolean foundHand =
                result != null && !result.landmarks().isEmpty();

            runOnUiThread(() -> {
                if (!liveVisionRunning) return;

                if (liveVisionGesture != null) {
                    liveVisionGesture.setText(
                        foundHand
                            ? "Gesture: हाथ मिला — landmarks तैयार"
                            : "Gesture: कोई हाथ नहीं"
                    );
                }
            });

        } catch (Exception e) {
            runOnUiThread(() -> {
                if (liveVisionRunning && liveVisionStatus != null) {
                    liveVisionStatus.setText(
                        "Tracking error: " + e.getMessage()
                    );
                }
            });
        } finally {
            if (mpImage != null) mpImage.close();
            imageProxy.close();
        }
    }

    private void stopLiveVision() {
        liveVisionRunning = false;
        liveVisionStarting = false;

        if (liveVisionAnalysis != null) {
            liveVisionAnalysis.clearAnalyzer();
            liveVisionAnalysis = null;
        }

        if (liveVisionCameraBound && cameraProvider != null) {
            try {
                cameraProvider.unbindAll();
            } catch (Exception e) {
                android.util.Log.e("DeviLiveVision", "Camera unbind failed", e);
            } finally {
                cameraProvider = null;
                liveVisionCameraBound = false;
            }
        }

        HandLandmarker oldModel;
        synchronized (liveVisionLock) {
            oldModel = handLandmarker;
            handLandmarker = null;
        }

        if (oldModel != null) {
            if (!liveVisionExecutor.isShutdown()) {
                liveVisionExecutor.execute(oldModel::close);
            } else {
                oldModel.close();
            }
        }

        liveVisionLastTimestamp = 0;

        if (liveVisionStatus != null) {
            liveVisionStatus.setText("स्थिति: कैमरा बंद है");
        }
        if (liveVisionGesture != null) {
            liveVisionGesture.setText("Gesture: कोई हाथ नहीं");
        }
    }



    private void startCameraPreview() {
        cameraDialog = new Dialog(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(Color.BLACK);

        PreviewView previewView = new PreviewView(this);
        previewView.setImplementationMode(
            PreviewView.ImplementationMode.COMPATIBLE);
        layout.addView(previewView,
            new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout controls = new LinearLayout(this);
        controls.setPadding(10, 8, 10, 8);

        Button capture = makeButton("📸 फोटो खींचें", 0xFF1976D2);
        Button close = makeButton("बंद करें", 0xFF8B3030);

        controls.addView(capture,
            new LinearLayout.LayoutParams(0, 54, 1));
        LinearLayout.LayoutParams closeParams =
            new LinearLayout.LayoutParams(0, 54, 1);
        closeParams.setMargins(8, 0, 0, 0);
        controls.addView(close, closeParams);

        layout.addView(controls);
        cameraDialog.setContentView(layout);
        cameraDialog.setCancelable(true);
        cameraDialog.setOnCancelListener(dialog -> {
            if (cameraProvider != null) {
                cameraProvider.unbindAll();
                cameraProvider = null;
            }
            imageCapture = null;
            cameraDialog = null;
        });
        cameraDialog.show();

        if (cameraDialog.getWindow() != null) {
            cameraDialog.getWindow().setLayout(
                -1, -1);
        }

        close.setOnClickListener(v -> closeCameraPreview());

        capture.setOnClickListener(v -> {
            if (imageCapture == null) {
                status.setText("कैमरा अभी तैयार नहीं है।");
                return;
            }

            File photoFile = new File(
                getCacheDir(),
                "devi_camera_" + System.currentTimeMillis() + ".jpg");

            ImageCapture.OutputFileOptions options =
                new ImageCapture.OutputFileOptions.Builder(photoFile).build();

            imageCapture.takePicture(
                options,
                ContextCompat.getMainExecutor(this),
                new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(
                            ImageCapture.OutputFileResults result) {
                        Bitmap bitmap = decodeCameraPhoto(photoFile);
                        if (bitmap != null) {
                            selectedImage = bitmap;
                            closeCameraPreview();
                            showSelectedImage();
                        } else {
                            status.setText("फोटो पढ़ने में समस्या हुई।");
                        }
                    }

                    @Override
                    public void onError(ImageCaptureException error) {
                        status.setText(
                            "फोटो खींचने में समस्या: " + error.getMessage());
                    }
                });
        });

        ListenableFuture<ProcessCameraProvider> future =
            ProcessCameraProvider.getInstance(this);

        future.addListener(() -> {
            try {
                cameraProvider = future.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(
                    previewView.getSurfaceProvider());

                imageCapture = new ImageCapture.Builder()
                    .setCaptureMode(
                        ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build();

                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture
                );

                status.setText("Camera Live चालू है। फोटो खींच सकते हैं।");

            } catch (Exception error) {
                status.setText(
                    "कैमरा शुरू नहीं हुआ: " + error.getMessage());
                closeCameraPreview();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private Bitmap decodeCameraPhoto(File file) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);

            BitmapFactory.Options options = new BitmapFactory.Options();
            int sample = 1;
            while (bounds.outWidth / sample > 2048
                    || bounds.outHeight / sample > 2048) {
                sample *= 2;
            }
            options.inSampleSize = sample;

            return BitmapFactory.decodeFile(
                file.getAbsolutePath(), options);
        } catch (Exception error) {
            return null;
        }
    }

    private void closeCameraPreview() {
        if (cameraProvider != null) {
            cameraProvider.unbindAll();
            cameraProvider = null;
        }
        imageCapture = null;

        if (cameraDialog != null && cameraDialog.isShowing()) {
            cameraDialog.dismiss();
        }
        cameraDialog = null;
    }



    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_HOME_PHOTOS) {
            if (resultCode == RESULT_OK && data != null) {
                importHomePhotos(data);
            }
            return;
        }
                if (resultCode != RESULT_OK || data == null) return;
        try {
            if (requestCode == REQ_CAMERA_CAPTURE) {
                Bundle extras = data.getExtras();
                if (extras != null && extras.get("data") instanceof Bitmap) {
                    selectedImage = (Bitmap) extras.get("data");
                    showSelectedImage();
                }
            } else if (requestCode == REQ_GALLERY) {
                Uri uri = data.getData();
                if (uri != null) {
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        selectedImage = BitmapFactory.decodeStream(in);
                    }
                    showSelectedImage();
                }
            }
        } catch (Exception e) {
            status.setText("फोटो खोलने में समस्या: " + e.getMessage());
        }
    }

    private void showSelectedImage() {
        if (selectedImage != null) {
            photoPreview.setImageBitmap(selectedImage);
            photoPreview.setVisibility(View.VISIBLE);
            status.setText("फोटो तैयार है। अब सवाल लिखकर भेजें।");
        }
    }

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
        int provider = preferredAiProvider();
        String initialKey = providerKey(provider);
        final String key =
            provider == DeviApiProviderManager.GEMINI && initialKey.isEmpty()
                ? savedGeminiKey() : initialKey;
        final String selectedModel = providerModel(provider);
        DeviCentralMind.Decision mindDecision =
            centralMind.decide(question, selectedImage != null, provider);
        if (mindDecision.route == DeviCentralMind.Route.BLOCKED) {
            status.setText(mindDecision.reason);
            addChatMessage("Devi", mindDecision.reason
                + "। अभी कोई डेटा Cloud पर नहीं भेजा गया। यदि यह सामान्य सवाल है तो API Settings में Cloud उपयोग और Paid API की अलग-अलग सहमति चालू करें।", true);
            return;
        }
        if (mindDecision.route == DeviCentralMind.Route.LOCAL_RULE) {
            addChatMessage("आप", question, false);
            try {
                memoryDb.saveChat("आप", question, currentConversationId);
                long answerId = memoryDb.saveChat("Devi", mindDecision.localAnswer, currentConversationId);
                addChatMessage("Devi", mindDecision.localAnswer, true, String.valueOf(answerId));
            } catch (Exception ignored) {
                addChatMessage("Devi", mindDecision.localAnswer, true);
            }
            status.setText("स्थानीय उत्तर तैयार।");
            questionInput.setText("");
            return;
        }

        if (mindDecision.route != DeviCentralMind.Route.LOCAL_LLM && key.isEmpty()) {
            status.setText(provider == 0 ? "पहले OpenRouter API Key डालें।"
                : provider == 1 ? "पहले Gemini API Key डालें।" : "पहले Groq API Key डालें।");
            if (voiceLive) {
                voiceLive = false;
                voiceSessionId++;
                voiceRetryCount = 0;
                if (speechRecognizer != null) {
                    speechRecognizer.cancel();
                    speechRecognizer.destroy();
                    speechRecognizer = null;
                }
                if (tts != null) tts.stop();
            }
            return;
        }

        addChatMessage("आप", question, false);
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

                String answer;
                if (mindDecision.route == DeviCentralMind.Route.LOCAL_LLM) {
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
                } else {
                    String systemPrompt = loadDeviMasterPrompt() + "\n\n"
                        + "नीचे तुम्हारी स्थानीय बातचीत की Memory है। इसे संदर्भ की तरह उपयोग करो; "
                        + "गलत या विरोधाभासी जानकारी को तथ्य मत मानो।\n" + memoryContext;
                    String imageData = imageToSend == null ? null : bitmapToBase64(imageToSend);
                    answer = generateCloudWithFallback(provider, key, selectedModel,
                        systemPrompt, question, imageData);
                }

                final String finalAnswer = answer;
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
                    addChatMessage("Devi", finalAnswer, true,
                        savedAnswerId > 0 ? String.valueOf(savedAnswerId)
                            : java.util.UUID.randomUUID().toString());
                    status.setText("जवाब मिल गया।");
                    boolean requestSessionStillCurrent =
                        !requestWasVoiceLive ||
                        (voiceLive && requestVoiceSessionId == voiceSessionId);

                    boolean autoRead = prefs.getBoolean("tts_auto_read", false);
                    if (ttsReady && tts != null && requestSessionStillCurrent
                            && (requestWasVoiceLive || autoRead)) {
                        String spokenAnswer = finalSpokenAnswer;
                        voiceMind.saveVoiceContext("last_delivery_at",
                            String.valueOf(System.currentTimeMillis()));
                        tts.speak(
                            spokenAnswer,
                            TextToSpeech.QUEUE_FLUSH,
                            null,
                            "devi_answer_" + requestVoiceSessionId
                        );
                    } else if (requestWasVoiceLive && voiceLive
                            && requestVoiceSessionId == voiceSessionId) {
                        scheduleVoiceListening(requestVoiceSessionId, 500);
                    }
                });
            } catch (Exception e) {
                String error = e.getMessage() == null ? "अज्ञात त्रुटि" : e.getMessage();
                runOnUiThread(() -> {
                    status.setText("त्रुटि: " + error);
                    addChatMessage("Devi", "अभी जवाब नहीं मिल पाया। API Key, इंटरनेट और मॉडल जाँचें।", true);
                    if (requestWasVoiceLive && voiceLive
                            && requestVoiceSessionId == voiceSessionId) {
                        status.setText("जवाब नहीं मिला। Voice Live फिर से सुन रही हूँ...");
                        scheduleVoiceListening(requestVoiceSessionId, 1200);
                    }
                });
            }
        });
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

    private String generateCloudWithFallback(int provider, String key, String selectedModel,
            String systemPrompt, String question, String imageBase64) throws Exception {
        try {
            return generateCloud(provider, key, selectedModel, systemPrompt, question, imageBase64);
        } catch (Exception primaryError) {
            if (!prefs.getBoolean("fallback_enabled", false)) throw primaryError;
            int fallback = Math.max(0, Math.min(2, prefs.getInt("fallback_provider", 1)));
            if (fallback == provider) throw primaryError;
            String fallbackKey = secretStore.get(
                fallback == 0 ? "openrouter_key" : fallback == 1 ? "gemini_key" : "groq_key");
            if (fallbackKey.isEmpty()) throw primaryError;
            try {
                return generateCloud(fallback, fallbackKey, savedProviderModel(fallback),
                    systemPrompt, question, imageBase64);
            } catch (Exception fallbackError) {
                throw new Exception("Primary provider failed; configured fallback also failed: "
                    + (fallbackError.getMessage() == null ? "provider error" : fallbackError.getMessage()),
                    primaryError);
            }
        }
    }

    private String generateCloud(int provider, String key, String model,
            String systemPrompt, String question, String imageBase64) throws Exception {
        String chosen = model == null ? "" : model.trim();
        if (chosen.isEmpty()) {
            // खाली model कभी 404 नहीं देगा — provider का सुरक्षित default लगाएँ।
            chosen = provider == DeviApiProviderManager.OPENROUTER
                ? "openrouter/free" : DeviApiProviderManager.normalizeModel("", provider);
            final String resolved = chosen;
            prefs.edit().putString(provider == 0 ? "openrouter_model"
                : provider == 1 ? "gemini_model" : "groq_model", resolved).apply();
            runOnUiThread(() -> {
                if (provider == 0 && openRouterModelInput != null) openRouterModelInput.setText(resolved);
                else if (provider == 1 && geminiModelInput != null) geminiModelInput.setText(resolved);
                else if (provider == 2 && groqModelInput != null) groqModelInput.setText(resolved);
            });
        }
        return providerManager.generate(provider, key, chosen, systemPrompt, question, imageBase64);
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
        if (requestCode == REQ_LIVE_VISION_CAMERA) {
            if (grantResults.length > 0 &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startLiveVision();
            } else if (liveVisionStatus != null) {
                liveVisionStatus.setText("कैमरा अनुमति जरूरी है।");
            }
        } else if (requestCode == REQ_CAMERA) {
            if (grantResults.length > 0 &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startCameraPreview();
            } else {
                status.setText("Camera के लिए अनुमति जरूरी है।");
            }
        } else if (requestCode == REQ_AUDIO_PERMISSION && grantResults.length > 0 &&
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

    @Override
    protected void onResume() {
        super.onResume();
        DeviTermuxResultService.setListener((id, stdout, stderr,
                exitCode, errorCode, errorMessage) -> {
            String js = "window.deviCommandResult && window.deviCommandResult("
                + id + "," + JSONObject.quote(stdout) + ","
                + JSONObject.quote(stderr) + "," + exitCode + ","
                + errorCode + "," + JSONObject.quote(errorMessage) + ")";
            workspaceEvaluate(js);
        });
        DeviTermuxResultService.setHeartbeatListener((id, stdout, stderr,
                exitCode, errorCode, errorMessage) -> {
            if (!heartbeatExecutionIds.remove(id)) return;
            String js = "window.deviChatResult && window.deviChatResult("
                + id + "," + JSONObject.quote(stdout) + ","
                + JSONObject.quote(stderr) + "," + exitCode + ","
                + errorCode + "," + JSONObject.quote(errorMessage) + ")";
            heartbeatEvaluate(js);
        });
        if (!hasHomeResumed) {
            hasHomeResumed = true;
            homeBackgrounded = false;
            advanceHomePhoto();
        } else if (homeBackgrounded) {
            homeBackgrounded = false;
            if (suppressHomeRotationOnResume) {
                suppressHomeRotationOnResume = false;
            } else {
                advanceHomePhoto();
            }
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







    @Override
    protected void onPause() {
        stopVoicePreview();
        homeBackgrounded = true;
        if (liveVisionRunning) {
            stopLiveVision();
        }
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

            if (status != null) {
                status.setText("Voice Live बंद है। दोबारा शुरू करने के लिए Voice दबाएँ।");
            }
        }

        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopVoicePreview();
        apiCheckExecutor.shutdownNow();
        liveVisionDestroyed = true;
        stopLiveVision();
        liveVisionExecutor.shutdown();
        wakeWordSetupExecutor.shutdownNow();
        closeCameraPreview();
        voiceLive = false;
        voiceSessionId++;
        if (speechRecognizer != null) speechRecognizer.destroy();
        if (tts != null) tts.shutdown();
        executor.shutdownNow();
        DeviTermuxResultService.setListener(null);
        DeviTermuxResultService.setHeartbeatListener(null);
        heartbeatExecutionIds.clear();
        if (workspaceWebView != null) {
            workspaceWebView.removeJavascriptInterface("DeviWorkspace");
            workspaceWebView.destroy();
            workspaceWebView = null;
        }
        if (heartbeatWebView != null) {
            heartbeatWebView.removeJavascriptInterface("HeartbeatChat");
            heartbeatWebView.destroy();
            heartbeatWebView = null;
        }
        super.onDestroy();
    }
}
