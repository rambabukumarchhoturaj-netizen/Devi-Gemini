package com.devi.assistant;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends ComponentActivity {

    private static final int REQ_AUDIO = 201;
    private static final int REQ_LOCATION = 202;

    private final int pageBg = Color.parseColor("#E6ECF8");
    private final int cardWhite = Color.parseColor("#F5F7FC");
    private final int softBlue = Color.parseColor("#DCE6FA");
    private final int textDark = Color.parseColor("#182032");
    private final int textMuted = Color.parseColor("#5C667A");
    private final int pinkAccent = Color.parseColor("#F462A8");
    private final int pinkGlow = Color.parseColor("#F99AC6");
    private final int purpleAccent = Color.parseColor("#7B5CF6");

    private SharedPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    private FrameLayout rootHost;
    private View homeScrollView;
    private LinearLayout workspacePage;
    private TextView workspaceTitle;
    private LinearLayout workspaceBody;
    private LinearLayout drawerOverlay;
    private LinearLayout drawerPanel;

    private TextView connectionBadge;
    private TextView personalTimeLine;
    private TextView greetingText;
    private TextView energyText;
    private TextView mausamTempText;
    private TextView mausamSubText;
    private TextView calendarDateText;
    private TextView calendarSubText;
    private Spinner modeSpinner;

    private HeartbeatPulseView heartbeatView;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private final List<Voice> localVoices = new ArrayList<>();
    private final List<String> localVoiceLabels = new ArrayList<>();

    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateClockAndGreeting();
            uiHandler.postDelayed(this, 1000L);
        }
    };

    private final Runnable weatherTicker = new Runnable() {
        @Override
        public void run() {
            refreshWeatherIfPermitted();
            uiHandler.postDelayed(this, 15 * 60 * 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("devi_heartbeat_prefs", MODE_PRIVATE);

        getWindow().setStatusBarColor(pageBg);
        getWindow().setNavigationBarColor(cardWhite);

        buildUi();
        initLocalTts();
        updateClockAndGreeting();
        updateCalendarTile();
        refreshWeatherIfPermitted();

        uiHandler.post(clockTicker);
        uiHandler.postDelayed(weatherTicker, 1500L);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (drawerOverlay != null && drawerOverlay.getVisibility() == View.VISIBLE) {
                    closeDrawer();
                } else if (workspacePage != null && workspacePage.getVisibility() == View.VISIBLE) {
                    showHomeScreen();
                } else {
                    finish();
                }
            }
        });
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable pillCard(int fillColor, int strokeColor, float radiusDp, int strokeDp) {
 GradientDrawable d = new GradientDrawable();
 d.setColor(fillColor);
 d.setCornerRadius(dp((int) radiusDp));
 d.setStroke(dp(strokeDp), strokeColor);
 return d;
    }
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp((int) radiusDp));
        d.setStroke(dp(strokeDp), strokeColor);
        return d;
    }

    private TextView makeText(String text, int spSize, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(spSize);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private void buildUi() {
        rootHost = new FrameLayout(this);
        rootHost.setBackgroundColor(pageBg);

        LinearLayout mainColumn = new LinearLayout(this);
        mainColumn.setOrientation(LinearLayout.VERTICAL);
        mainColumn.setBackgroundColor(pageBg);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(pageBg);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(18));
        scroll.addView(content);

        // Top Bar: Menu button | देवी + status | अ/A button
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        Button menuBtn = new Button(this);
        menuBtn.setText("≡");
        menuBtn.setTextSize(20);
        menuBtn.setTextColor(textDark);
        menuBtn.setBackground(pillCard(cardWhite, Color.WHITE, 24, 1));
        menuBtn.setOnClickListener(v -> openDrawer());
        topBar.addView(menuBtn, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout centerBrand = new LinearLayout(this);
        centerBrand.setOrientation(LinearLayout.VERTICAL);
        centerBrand.setGravity(Gravity.CENTER);

        TextView brandTitle = makeText("देवी", 22, textDark, true);
        brandTitle.setGravity(Gravity.CENTER);
        centerBrand.addView(brandTitle);

        boolean online = hasAnyApiKey();
        connectionBadge = makeText(
            online ? "● देवी ऑनलाइन" : "● देवी ऑफ़लाइन",
            12,
            online ? Color.parseColor("#1E8E5A") : textMuted,
            false
        );
        connectionBadge.setGravity(Gravity.CENTER);
        centerBrand.addView(connectionBadge);

        topBar.addView(centerBrand, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button langBtn = new Button(this);
        langBtn.setText("अ/A");
        langBtn.setTextSize(14);
        langBtn.setTypeface(Typeface.DEFAULT_BOLD);
        langBtn.setTextColor(textDark);
        langBtn.setBackground(pillCard(cardWhite, Color.WHITE, 24, 1));
        langBtn.setOnClickListener(v -> toggleLanguageHint());
        topBar.addView(langBtn, new LinearLayout.LayoutParams(dp(48), dp(48)));

        content.addView(topBar, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Personal Time Card
        LinearLayout timeCard = new LinearLayout(this);
        timeCard.setOrientation(LinearLayout.VERTICAL);
        timeCard.setPadding(dp(16), dp(12), dp(16), dp(12));
        timeCard.setBackground(pillCard(softBlue, Color.WHITE, 18, 1));
        LinearLayout.LayoutParams timeCardParams = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        timeCardParams.topMargin = dp(14);

        personalTimeLine = makeText("Ram's Personal • 00:00:00 am", 14, textDark, true);
        TextView assistantSub = makeText("देवी AI सहायक", 12, textMuted, false);
        timeCard.addView(personalTimeLine);
        timeCard.addView(assistantSub);
        content.addView(timeCard, timeCardParams);

        // Greeting + Energy Row
        LinearLayout greetRow = new LinearLayout(this);
        greetRow.setOrientation(LinearLayout.HORIZONTAL);
        greetRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams greetRowParams = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        greetRowParams.topMargin = dp(14);

        LinearLayout greetLeft = new LinearLayout(this);
        greetLeft.setOrientation(LinearLayout.VERTICAL);
        TextView periodLabel = makeText("लाइव समय", 12, textMuted, false);
        greetingText = makeText("नमस्ते!", 28, textDark, true);
        greetLeft.addView(periodLabel);
        greetLeft.addView(greetingText);
        greetRow.addView(greetLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout energyBadge = new LinearLayout(this);
        energyBadge.setOrientation(LinearLayout.VERTICAL);
        energyBadge.setGravity(Gravity.CENTER);
        energyBadge.setPadding(dp(14), dp(8), dp(14), dp(8));
        energyBadge.setBackground(pillCard(cardWhite, Color.WHITE, 16, 1));
        energyText = makeText("⚡ " + energyVal, 16, textDark, true);
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        int energyVal = bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : 100;
        
        TextView energySub = makeText("Energy", 12, textMuted, false);
        energyBadge.addView(energyText);
        energyBadge.addView(energySub);
        greetRow.addView(energyBadge, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(greetRow, greetRowParams);

        // Heartbeat + Wave Centerpiece
        heartbeatView = new HeartbeatPulseView(this);
        heartbeatView.setOnClickListener(v -> {
            heartbeatView.triggerBeat();
            speakWithSelectedVoice("मैं यहाँ हूँ। बताओ, आज क्या बात करें?");
        });
        LinearLayout.LayoutParams hbParams = new LinearLayout.LayoutParams(-1, dp(220));
        hbParams.topMargin = dp(10);
        hbParams.bottomMargin = dp(10);
        content.addView(heartbeatView, hbParams);

        // 6 Feature Tiles Container
        LinearLayout tilesOuter = new LinearLayout(this);
        tilesOuter.setOrientation(LinearLayout.VERTICAL);
        tilesOuter.setPadding(dp(10), dp(10), dp(10), dp(10));
        tilesOuter.setBackground(pillCard(Color.parseColor("#DCE4F5"), Color.WHITE, 22, 1));

        LinearLayout gridRow1 = new LinearLayout(this);
        gridRow1.setOrientation(LinearLayout.HORIZONTAL);

        View gaaneTile = createGradientTile(
            "♫", "Gaane", "",
            new int[]{Color.parseColor("#FBE0CA"), Color.parseColor("#F7C7D4")},
            () -> openWorkspaceSection("Gaane")
        );
        View padhaiTile = createGradientTile(
            "▤", "Padhai", "",
            new int[]{Color.parseColor("#D5E5FC"), Color.parseColor("#E3DCFC")},
            () -> openWorkspaceSection("Padhai")
        );
        View journalTile = createGradientTile(
            "✎", "Journal", "",
            new int[]{Color.parseColor("#EBD8FC"), Color.parseColor("#F6D6EC")},
            () -> openWorkspaceSection("Journal")
        );

        gridRow1.addView(gaaneTile, tileParams(0, 0, dp(4), 0));
        gridRow1.addView(padhaiTile, tileParams(dp(4), 0, dp(4), 0));
        gridRow1.addView(journalTile, tileParams(dp(4), 0, 0, 0));
        tilesOuter.addView(gridRow1, new LinearLayout.LayoutParams(-1, dp(112)));

        LinearLayout gridRow2 = new LinearLayout(this);
        gridRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams row2Params = new LinearLayout.LayoutParams(-1, dp(116));
        row2Params.topMargin = dp(8);

        LinearLayout mausamCard = createBaseTileCard(
            new int[]{Color.parseColor("#CEF3E6"), Color.parseColor("#DDF4EC")},
            v -> refreshWeatherIfPermitted()
        );
        mausamCard.addView(makeText("☀ Mausam", 13, textDark, true));
        mausamTempText = makeText("--", 18, textDark, true);
        LinearLayout.LayoutParams tempParams = new LinearLayout.LayoutParams(-2, -2);
        tempParams.topMargin = dp(4);
        mausamCard.addView(mausamTempText, tempParams);
        mausamSubText = makeText("लोकेशन मिलने पर मौसम अपडेट होगा", 10, textMuted, false);
        mausamCard.addView(mausamSubText);

        LinearLayout calendarCard = createBaseTileCard(
            new int[]{Color.parseColor("#FCE2C4"), Color.parseColor("#F8E6CF")},
            v -> openWorkspaceSection("Calendar")
        );
        calendarCard.addView(makeText("▣ Calendar", 13, textDark, true));
        calendarDateText = makeText("", 15, textDark, true);
        LinearLayout.LayoutParams calParams = new LinearLayout.LayoutParams(-2, -2);
        calParams.topMargin = dp(4);
        calendarCard.addView(calendarDateText, calParams);
        calendarSubText = makeText("", 11, textMuted, false);
        calendarCard.addView(calendarSubText);

        LinearLayout modeCard = createBaseTileCard(
            new int[]{Color.parseColor("#EFE5FD"), Color.parseColor("#E3E7FC")},
            null
        );
        modeCard.addView(makeText("♥ Mode", 13, textDark, true));
        modeSpinner = new Spinner(this);
        String[] modes = {"Assistant", "Study", "Companion", "Calm"};
        ArrayAdapter<String> modeAdapter = new ArrayAdapter<>(
            this, android.R.layout.simple_spinner_dropdown_item, modes
        );
        modeSpinner.setAdapter(modeAdapter);
        modeSpinner.setSelection(prefs.getInt("chat_mode_idx", 0));
        modeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                prefs.edit().putInt("chat_mode_idx", pos).apply();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        modeCard.addView(modeSpinner, new LinearLayout.LayoutParams(-1, dp(36)));
        modeCard.addView(makeText("चुना हुआ बातचीत मोड", 10, textMuted, false));

        gridRow2.addView(mausamCard, tileParams(0, 0, dp(4), 0));
        gridRow2.addView(calendarCard, tileParams(dp(4), 0, dp(4), 0));
        gridRow2.addView(modeCard, tileParams(dp(4), 0, 0, 0));
        tilesOuter.addView(gridRow2, row2Params);

        content.addView(tilesOuter, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        homeScrollView = scroll;
        mainColumn.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Workspace Sub-Page (Gaane / Padhai / Journal / Chat / Voice Settings)
        workspacePage = new LinearLayout(this);
        workspacePage.setOrientation(LinearLayout.VERTICAL);
        workspacePage.setPadding(dp(16), dp(14), dp(16), dp(16));
        workspacePage.setBackgroundColor(pageBg);
        workspacePage.setVisibility(View.GONE);

        LinearLayout wsHeader = new LinearLayout(this);
        wsHeader.setOrientation(LinearLayout.HORIZONTAL);
        wsHeader.setGravity(Gravity.CENTER_VERTICAL);

        Button backBtn = new Button(this);
        backBtn.setText("← Home");
        backBtn.setTextColor(textDark);
        backBtn.setAllCaps(false);
        backBtn.setBackground(pillCard(cardWhite, Color.WHITE, 16, 1));
        backBtn.setOnClickListener(v -> showHomeScreen());
        wsHeader.addView(backBtn, new LinearLayout.LayoutParams(dp(96), dp(44)));

        workspaceTitle = makeText("Section", 20, textDark, true);
        workspaceTitle.setGravity(Gravity.CENTER);
        wsHeader.addView(workspaceTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        workspacePage.addView(wsHeader, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView wsScroll = new ScrollView(this);
        wsScroll.setFillViewport(true);
        workspaceBody = new LinearLayout(this);
        workspaceBody.setOrientation(LinearLayout.VERTICAL);
        workspaceBody.setPadding(0, dp(14), 0, dp(14));
        wsScroll.addView(workspaceBody);
        workspacePage.addView(wsScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        mainColumn.addView(workspacePage, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Bottom Navigation Bar: Home | Scan | Voice | Mind | Chat
        mainColumn.addView(buildBottomNavBar(), new LinearLayout.LayoutParams(-1, dp(72)));

        rootHost.addView(mainColumn, new FrameLayout.LayoutParams(-1, -1));
        buildSideDrawer();
        setContentView(rootHost);
    }

    private LinearLayout.LayoutParams tileParams(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1f);
        p.setMargins(left, top, right, bottom);
        return p;
    }

    private LinearLayout createBaseTileCard(int[] gradientColors, View.OnClickListener clickListener) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));

        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, gradientColors);
        gd.setCornerRadius(dp(18));
        gd.setStroke(dp(1), Color.WHITE);
        card.setBackground(gd);

        if (clickListener != null) {
            card.setOnClickListener(clickListener);
        }
        return card;
    }

    private View createGradientTile(String icon, String title, String subtitle, int[] colors, Runnable onClick) {
        LinearLayout card = createBaseTileCard(colors, v -> {
            if (onClick != null) onClick.run();
        });
        card.addView(makeText(icon, 16, textDark, true));
        TextView t = makeText(title, 14, textDark, true);
        t.setGravity(Gravity.CENTER);
        card.addView(t);
        if (!subtitle.isEmpty()) {
            TextView s = makeText(subtitle, 10, textMuted, false);
            s.setGravity(Gravity.CENTER);
            card.addView(s);
        }
        return card;
    }

    private View buildBottomNavBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(8));
        bar.setBackground(pillCard(cardWhite, Color.WHITE, 28, 1));

        bar.addView(makeNavItem("⌂", "Home", false, this::showHomeScreen), new LinearLayout.LayoutParams(0, -1, 1f));
        bar.addView(makeNavItem("▣", "Scan", false, () -> openWorkspaceSection("Scan")), new LinearLayout.LayoutParams(0, -1, 1f));
        bar.addView(makeNavItem("🎙", "Voice", true, this::openVoiceStudioSection), new LinearLayout.LayoutParams(0, -1, 1.15f));
        bar.addView(makeNavItem("✿", "Mind", false, () -> openWorkspaceSection("Mind")), new LinearLayout.LayoutParams(0, -1, 1f));
        bar.addView(makeNavItem("≡", "Chat", false, () -> openWorkspaceSection("Chat")), new LinearLayout.LayoutParams(0, -1, 1f));

        return bar;
    }

    private View makeNavItem(String icon, String labelText, boolean elevatedMic, Runnable action) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);

        TextView iconView = makeText(icon, elevatedMic ? 22 : 17, elevatedMic ? purpleAccent : textDark, true);
        if (elevatedMic) {
            iconView.setBackground(pillCard(softBlue, Color.WHITE, 22, 1));
            iconView.setPadding(dp(12), dp(4), dp(12), dp(4));
        }

        TextView labelView = makeText(labelText, 11, elevatedMic ? textDark : textMuted, elevatedMic);
        item.addView(iconView);
        item.addView(labelView);
        item.setOnClickListener(v -> {
            if (action != null) action.run();
        });
        return item;
    }

    private void buildSideDrawer() {
        drawerOverlay = new LinearLayout(this);
        drawerOverlay.setOrientation(LinearLayout.HORIZONTAL);
        drawerOverlay.setBackgroundColor(Color.parseColor("#55000000"));
        drawerOverlay.setVisibility(View.GONE);
        drawerOverlay.setOnClickListener(v -> closeDrawer());

        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setPadding(dp(14), dp(18), dp(14), dp(18));
        drawerPanel.setBackgroundColor(pageBg);
        drawerPanel.setOnClickListener(v -> { });

        ScrollView drawerScroll = new ScrollView(this);
        LinearLayout drawerList = new LinearLayout(this);
        drawerList.setOrientation(LinearLayout.VERTICAL);
        drawerScroll.addView(drawerList);

        String[] menuItems = {
            "Home >",
            "Devi Home >",
            "Markets >",
            "Documents >",
            "My photos >",
            "Website / Coding >",
            "Settings >",
            "Advanced >",
            "Optional >",
            "Battery saver >"
        };

        for (String item : menuItems) {
            Button rowBtn = new Button(this);
            rowBtn.setText("✦  " + item);
            rowBtn.setTextSize(15);
            rowBtn.setTypeface(Typeface.DEFAULT_BOLD);
            rowBtn.setTextColor(textDark);
            rowBtn.setAllCaps(false);
            rowBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            rowBtn.setPadding(dp(18), 0, dp(16), 0);
            rowBtn.setBackground(pillCard(cardWhite, Color.WHITE, 24, 1));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(52));
            params.bottomMargin = dp(10);
            drawerList.addView(rowBtn, params);

            rowBtn.setOnClickListener(v -> {
                closeDrawer();
                handleDrawerSelection(item);
            });
        }

        drawerPanel.addView(drawerScroll, new LinearLayout.LayoutParams(-1, -1));

        int drawerWidth = (int) (getResources().getDisplayMetrics().widthPixels * 0.78f);
        drawerOverlay.addView(drawerPanel, new LinearLayout.LayoutParams(drawerWidth, -1));

        View spacer = new View(this);
        drawerOverlay.addView(spacer, new LinearLayout.LayoutParams(0, -1, 1f));

        rootHost.addView(drawerOverlay, new FrameLayout.LayoutParams(-1, -1));
    }

    private void openDrawer() {
        if (drawerOverlay != null) {
            drawerOverlay.setVisibility(View.VISIBLE);
        }
    }

    private void closeDrawer() {
        if (drawerOverlay != null) {
            drawerOverlay.setVisibility(View.GONE);
        }
    }

    private void handleDrawerSelection(String item) {
        if (item.startsWith("Home") || item.startsWith("Devi Home")) {
            showHomeScreen();
        } else if (item.startsWith("Settings")) {
            openVoiceStudioSection();
        } else {
            openWorkspaceSection(item.replace(" >", ""));
        }
    }

    private void showHomeScreen() {
        if (workspacePage != null) workspacePage.setVisibility(View.GONE);
        if (homeScrollView != null) homeScrollView.setVisibility(View.VISIBLE);
    }

    private void openWorkspaceSection(String sectionName) {
        if (homeScrollView != null) homeScrollView.setVisibility(View.GONE);
        if (workspacePage != null) workspacePage.setVisibility(View.VISIBLE);
        workspaceTitle.setText(sectionName);
        workspaceBody.removeAllViews();

        switch (sectionName) {
            case "Gaane":
                populateGaaneSection();
                break;
            case "Padhai":
                populatePadhaiSection();
                break;
            case "Journal":
                populateJournalSection();
                break;
            case "Chat":
                populateChatSection();
                break;
            default:
                populateGenericSection(sectionName);
                break;
        }
    }

    private void populateGaaneSection() {
        workspaceBody.addView(makeText("संगीत और प्लेलिस्ट (Gaane)", 17, textDark, true));
        workspaceBody.addView(makeText("अपने पसंदीदा गाने, भजन या मूड ट्रैक चुनें।", 13, textMuted, false));

        String[] tracks = {
            "♫ शांत शाम — Relaxing Instrumental",
            "♫ पढ़ाई फोकस — Lo-Fi Study Beats",
            "♫ भक्ति व प्रेरणा — Morning Calm"
        };

        for (String track : tracks) {
            Button b = new Button(this);
            b.setText(track);
            b.setAllCaps(false);
            b.setTextColor(textDark);
            b.setBackground(pillCard(cardWhite, Color.WHITE, 16, 1));
            b.setOnClickListener(v -> {
                heartbeatView.triggerBeat();
                speakWithSelectedVoice("अब चल रहा है: " + track);
                Toast.makeText(this, "Selected: " + track, Toast.LENGTH_SHORT).show();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(52));
            p.topMargin = dp(10);
            workspaceBody.addView(b, p);
        }
    }

    private void populatePadhaiSection() {
        workspaceBody.addView(makeText("पढ़ाई और नोट्स (Padhai)", 17, textDark, true));
        EditText topicInput = new EditText(this);
        topicInput.setHint("कोई विषय या प्रश्न लिखें...");
        topicInput.setTextColor(textDark);
        topicInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        topicInput.setBackground(pillCard(cardWhite, Color.WHITE, 16, 1));
        LinearLayout.LayoutParams inParams = new LinearLayout.LayoutParams(-1, dp(56));
        inParams.topMargin = dp(10);
        workspaceBody.addView(topicInput, inParams);

        TextView noteBox = makeText(
            prefs.getString("padhai_notes", "यहाँ आपके अध्ययन नोट्स सेव होंगे।"),
            14, textDark, false
        );
        noteBox.setPadding(dp(14), dp(14), dp(14), dp(14));
        noteBox.setBackground(pillCard(softBlue, Color.WHITE, 16, 1));
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = dp(10);
        workspaceBody.addView(noteBox, noteParams);

        Button saveNoteBtn = new Button(this);
        saveNoteBtn.setText("नोट सेव करें और बोलकर पढ़ें");
        saveNoteBtn.setAllCaps(false);
        saveNoteBtn.setTextColor(Color.WHITE);
        saveNoteBtn.setBackground(pillCard(purpleAccent, purpleAccent, 16, 1));
        saveNoteBtn.setOnClickListener(v -> {
            String val = topicInput.getText().toString().trim();
            if (!val.isEmpty()) {
                String updated = val + "\n\n" + prefs.getString("padhai_notes", "");
                prefs.edit().putString("padhai_notes", updated).apply();
                noteBox.setText(updated);
                topicInput.setText("");
                speakWithSelectedVoice(val);
            }
        });
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(-1, dp(50));
        btnParams.topMargin = dp(12);
        workspaceBody.addView(saveNoteBtn, btnParams);
    }

    private void populateJournalSection() {
        workspaceBody.addView(makeText("दैनिक जर्नल (Journal)", 17, textDark, true));

        EditText entryInput = new EditText(this);
        entryInput.setHint("आज का अनुभव या विचार लिखें...");
        entryInput.setMinLines(3);
        entryInput.setTextColor(textDark);
        entryInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        entryInput.setBackground(pillCard(cardWhite, Color.WHITE, 16, 1));
        LinearLayout.LayoutParams inP = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        inP.topMargin = dp(10);
        workspaceBody.addView(entryInput, inP);

        String savedEntries = prefs.getString("journal_entries", "अभी तक कोई एंट्री नहीं है।");
        TextView historyTv = makeText(savedEntries, 13, textDark, false);
        historyTv.setPadding(dp(14), dp(14), dp(14), dp(14));
        historyTv.setBackground(pillCard(softBlue, Color.WHITE, 16, 1));
        LinearLayout.LayoutParams histP = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        histP.topMargin = dp(10);
        workspaceBody.addView(historyTv, histP);

        Button saveBtn = new Button(this);
        saveBtn.setText("जर्नल में सेव करें");
        saveBtn.setAllCaps(false);
        saveBtn.setTextColor(Color.WHITE);
        saveBtn.setBackground(pillCard(pinkAccent, pinkAccent, 16, 1));
        saveBtn.setOnClickListener(v -> {
            String text = entryInput.getText().toString().trim();
            if (!text.isEmpty()) {
                String stamp = new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(new Date());
                String newLog = "• [" + stamp + "] " + text + "\n\n" + prefs.getString("journal_entries", "");
                prefs.edit().putString("journal_entries", newLog).apply();
                historyTv.setText(newLog);
                entryInput.setText("");
                Toast.makeText(this, "Journal सेव हो गया", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams bP = new LinearLayout.LayoutParams(-1, dp(50));
        bP.topMargin = dp(12);
        workspaceBody.addView(saveBtn, bP);
    }

    private void populateChatSection() {
        workspaceBody.addView(makeText("देवी चैट और वॉइस", 17, textDark, true));

        EditText msgInput = new EditText(this);
        msgInput.setHint("देवी से बात करें...");
        msgInput.setTextColor(textDark);
        msgInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        msgInput.setBackground(pillCard(cardWhite, Color.WHITE, 16, 1));
        LinearLayout.LayoutParams mP = new LinearLayout.LayoutParams(-1, dp(54));
        mP.topMargin = dp(10);
        workspaceBody.addView(msgInput, mP);

        TextView replyBox = makeText("नमस्ते! मैं यहाँ हूँ।", 14, textDark, false);
        replyBox.setPadding(dp(14), dp(14), dp(14), dp(14));
        replyBox.setBackground(pillCard(softBlue, Color.WHITE, 16, 1));
        LinearLayout.LayoutParams rP = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        rP.topMargin = dp(10);
        workspaceBody.addView(replyBox, rP);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowP = new LinearLayout.LayoutParams(-1, dp(50));
        rowP.topMargin = dp(10);

        Button sendBtn = new Button(this);
        sendBtn.setText("भेजें व बोलें");
        sendBtn.setAllCaps(false);
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setBackground(pillCard(purpleAccent, purpleAccent, 16, 1));
        sendBtn.setOnClickListener(v -> {
            String q = msgInput.getText().toString().trim();
            if (q.isEmpty()) q = "आज का दिन कैसा है?";
            heartbeatView.triggerBeat();
            String reply = "तुमने पूछा: \"" + q + "\" — मैं तुम्हारे साथ हूँ।";
            replyBox.setText(reply);
            msgInput.setText("");
            speakWithSelectedVoice(reply);
        });

        Button micBtn = new Button(this);
        micBtn.setText("🎙 बोलें");
        micBtn.setAllCaps(false);
        micBtn.setTextColor(textDark);
        micBtn.setBackground(pillCard(cardWhite, Color.WHITE, 16, 1));
        micBtn.setOnClickListener(v -> startSpeechInput(msgInput));

        btnRow.addView(sendBtn, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams micP = new LinearLayout.LayoutParams(dp(110), -1);
        micP.leftMargin = dp(8);
        btnRow.addView(micBtn, micP);
        workspaceBody.addView(btnRow, rowP);
    }

    private void populateGenericSection(String title) {
        workspaceBody.addView(makeText(title + " सेक्शन", 17, textDark, true));
        TextView info = makeText(
            title + " मॉड्यूल तैयार है। आप यहाँ से सेटिंग्स और वॉइस विकल्प भी खोल सकते हैं।",
            14, textMuted, false
        );
        info.setPadding(dp(14), dp(14), dp(14), dp(14));
        info.setBackground(pillCard(cardWhite, Color.WHITE, 16, 1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(10);
        workspaceBody.addView(info, p);

        Button voiceCfgBtn = new Button(this);
        voiceCfgBtn.setText("🔊 वॉइस सेटअप (Local / Free / ElevenLabs)");
        voiceCfgBtn.setAllCaps(false);
        voiceCfgBtn.setTextColor(Color.WHITE);
        voiceCfgBtn.setBackground(pillCard(purpleAccent, purpleAccent, 16, 1));
        voiceCfgBtn.setOnClickListener(v -> openVoiceStudioSection());
        LinearLayout.LayoutParams bP = new LinearLayout.LayoutParams(-1, dp(52));
        bP.topMargin = dp(14);
        workspaceBody.addView(voiceCfgBtn, bP);
    }

    // Multiple Voice Setup (Local TTS, Free/Cloud Voices, ElevenLabs Custom Voices)
    private void openVoiceStudioSection() {
        if (homeScrollView != null) homeScrollView.setVisibility(View.GONE);
        if (workspacePage != null) workspacePage.setVisibility(View.VISIBLE);
        workspaceTitle.setText("Voice Studio");
        workspaceBody.removeAllViews();

        workspaceBody.addView(makeText("TTS इंजन चुनें (Multiple Voice Options)", 16, textDark, true));

        Spinner engineSpinner = new Spinner(this);
        String[] engines = {
            "1. Local Android TTS (ऑफ़लाइन / डिवाइस वॉइस)",
            "2. Free / Cloud Voices (Google / Microsoft)",
            "3. ElevenLabs Custom Voices (API Key + Voice IDs)"
        };
        engineSpinner.setAdapter(new ArrayAdapter<>(
            this, android.R.layout.simple_spinner_dropdown_item, engines
        ));
        engineSpinner.setSelection(prefs.getInt("tts_engine_idx", 0));
        LinearLayout.LayoutParams engP = new LinearLayout.LayoutParams(-1, dp(50));
        engP.topMargin = dp(8);
        workspaceBody.addView(engineSpinner, engP);

        // Local voice selector
        workspaceBody.addView(makeText("Local Device Voice:", 13, textDark, true));
        Spinner localSpinner = new Spinner(this);
        List<String> opts = new ArrayList<>();
        opts.add("Default Hindi / System Voice");
        opts.addAll(localVoiceLabels);
        localSpinner.setAdapter(new ArrayAdapter<>(
            this, android.R.layout.simple_spinner_dropdown_item, opts
        ));
        int savedLocalIdx = Math.min(prefs.getInt("local_voice_idx", 0), opts.size() - 1);
        localSpinner.setSelection(Math.max(0, savedLocalIdx));
        workspaceBody.addView(localSpinner, new LinearLayout.LayoutParams(-1, dp(48)));

        // Free / Cloud preset selector
        workspaceBody.addView(makeText("Free / Cloud Voice Preset:", 13, textDark, true));
        Spinner cloudSpinner = new Spinner(this);
        String[] cloudVoices = {
            "Google Hindi Standard (hi-IN)",
            "Google Hindi WaveNet / Neural Style",
            "Microsoft Swara Neural (hi-IN)",
            "Microsoft Neerja Neural (en-IN)"
        };
        cloudSpinner.setAdapter(new ArrayAdapter<>(
            this, android.R.layout.simple_spinner_dropdown_item, cloudVoices
        ));
        cloudSpinner.setSelection(prefs.getInt("cloud_voice_idx", 0));
        workspaceBody.addView(cloudSpinner, new LinearLayout.LayoutParams(-1, dp(48)));

        // ElevenLabs API Key + Voice IDs
        workspaceBody.addView(makeText("ElevenLabs API Key:", 13, textDark, true));
        EditText elevenKeyInput = new EditText(this);
        elevenKeyInput.setHint("xi-...");
        elevenKeyInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        elevenKeyInput.setText(prefs.getString("eleven_api_key", ""));
        elevenKeyInput.setTextColor(textDark);
        elevenKeyInput.setBackground(pillCard(cardWhite, Color.WHITE, 14, 1));
        elevenKeyInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        workspaceBody.addView(elevenKeyInput, new LinearLayout.LayoutParams(-1, dp(50)));

        workspaceBody.addView(makeText("ElevenLabs Voice ID (नया Voice जोड़ें या चुनें):", 13, textDark, true));
        EditText newVoiceName = new EditText(this);
        newVoiceName.setHint("Voice Name (जैसे: Devi Soft)");
        newVoiceName.setTextColor(textDark);
        newVoiceName.setBackground(pillCard(cardWhite, Color.WHITE, 14, 1));
        newVoiceName.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams vnP = new LinearLayout.LayoutParams(-1, dp(48));
        vnP.topMargin = dp(6);
        workspaceBody.addView(newVoiceName, vnP);

        EditText newVoiceId = new EditText(this);
        newVoiceId.setHint("ElevenLabs Voice ID (जैसे: 21m00Tcm4TlvDq8ikWAM)");
        newVoiceId.setTextColor(textDark);
        newVoiceId.setBackground(pillCard(cardWhite, Color.WHITE, 14, 1));
        newVoiceId.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams viP = new LinearLayout.LayoutParams(-1, dp(48));
        viP.topMargin = dp(6);
        workspaceBody.addView(newVoiceId, viP);

        Spinner elevenVoiceSpinner = new Spinner(this);
        refreshElevenVoicesSpinner(elevenVoiceSpinner);
        LinearLayout.LayoutParams evsP = new LinearLayout.LayoutParams(-1, dp(48));
        evsP.topMargin = dp(6);
        workspaceBody.addView(elevenVoiceSpinner, evsP);

        Button addElevenVoiceBtn = new Button(this);
        addElevenVoiceBtn.setText("+ नया ElevenLabs Voice जोड़ें");
        addElevenVoiceBtn.setAllCaps(false);
        addElevenVoiceBtn.setTextColor(textDark);
        addElevenVoiceBtn.setBackground(pillCard(softBlue, Color.WHITE, 14, 1));
        addElevenVoiceBtn.setOnClickListener(v -> {
            String name = newVoiceName.getText().toString().trim();
            String vid = newVoiceId.getText().toString().trim();
            if (name.isEmpty() || vid.isEmpty()) {
                Toast.makeText(this, "कृपया Voice Name और Voice ID दोनों लिखें", Toast.LENGTH_SHORT).show();
                return;
            }
            addCustomElevenVoice(name, vid);
            refreshElevenVoicesSpinner(elevenVoiceSpinner);
            newVoiceName.setText("");
            newVoiceId.setText("");
            Toast.makeText(this, "नया Voice जुड़ गया", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams addBtnP = new LinearLayout.LayoutParams(-1, dp(46));
        addBtnP.topMargin = dp(8);
        workspaceBody.addView(addElevenVoiceBtn, addBtnP);

        EditText testPhrase = new EditText(this);
        testPhrase.setText("नमस्ते! मैं देवी हूँ, बताओ BOSS आज क्या हाल है?");
        testPhrase.setTextColor(textDark);
        testPhrase.setBackground(pillCard(cardWhite, Color.WHITE, 14, 1));
        testPhrase.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams tpP = new LinearLayout.LayoutParams(-1, dp(50));
        tpP.topMargin = dp(12);
        workspaceBody.addView(testPhrase, tpP);

        Button saveAndTestBtn = new Button(this);
        saveAndTestBtn.setText("सेव करें और बोलकर टेस्ट करें");
        saveAndTestBtn.setAllCaps(false);
        saveAndTestBtn.setTextColor(Color.WHITE);
        saveAndTestBtn.setBackground(pillCard(purpleAccent, purpleAccent, 16, 1));
        saveAndTestBtn.setOnClickListener(v -> {
            int engIdx = engineSpinner.getSelectedItemPosition();
            int locIdx = localSpinner.getSelectedItemPosition();
            int cldIdx = cloudSpinner.getSelectedItemPosition();
            String eKey = elevenKeyInput.getText().toString().trim();

            String selectedElevenId = extractSelectedElevenVoiceId(elevenVoiceSpinner);

            prefs.edit()
                .putInt("tts_engine_idx", engIdx)
                .putInt("local_voice_idx", locIdx)
                .putInt("cloud_voice_idx", cldIdx)
                .putString("eleven_api_key", eKey)
                .putString("eleven_active_voice_id", selectedElevenId)
                .apply();

            applyLocalVoiceSelection(locIdx);
            heartbeatView.triggerBeat();
            speakWithSelectedVoice(testPhrase.getText().toString().trim());
        });
        LinearLayout.LayoutParams stP = new LinearLayout.LayoutParams(-1, dp(52));
        stP.topMargin = dp(10);
        workspaceBody.addView(saveAndTestBtn, stP);
    }

    private void refreshElevenVoicesSpinner(Spinner spinner) {
        List<String> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("eleven_custom_voices", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                list.add(obj.optString("name", "Voice") + " [" + obj.optString("id", "") + "]");
            }
        } catch (Exception ignored) { }

        if (list.isEmpty()) {
            list.add("Default Rachel [21m00Tcm4TlvDq8ikWAM]");
        }

        spinner.setAdapter(new ArrayAdapter<>(
            this, android.R.layout.simple_spinner_dropdown_item, list
        ));

        String activeId = prefs.getString("eleven_active_voice_id", "");
        for (int i = 0; i < list.size(); i++) {
            if (!activeId.isEmpty() && list.get(i).contains("[" + activeId + "]")) {
                spinner.setSelection(i);
                break;
            }
        }
    }

    private void addCustomElevenVoice(String name, String voiceId) {
        try {
            JSONArray arr = new JSONArray(prefs.getString("eleven_custom_voices", "[]"));
            JSONObject obj = new JSONObject();
            obj.put("name", name);
            obj.put("id", voiceId);
            arr.put(obj);
            prefs.edit()
                .putString("eleven_custom_voices", arr.toString())
                .putString("eleven_active_voice_id", voiceId)
                .apply();
        } catch (Exception ignored) { }
    }

    private String extractSelectedElevenVoiceId(Spinner spinner) {
        if (spinner == null || spinner.getSelectedItem() == null) {
            return "21m00Tcm4TlvDq8ikWAM";
        }
        String label = spinner.getSelectedItem().toString();
        int open = label.lastIndexOf('[');
        int close = label.lastIndexOf(']');
        if (open != -1 && close > open) {
            return label.substring(open + 1, close).trim();
        }
        return "21m00Tcm4TlvDq8ikWAM";
    }

    private void initLocalTts() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
                tts.setLanguage(new Locale("hi", "IN"));
                localVoices.clear();
                localVoiceLabels.clear();

                try {
                    Set<Voice> voices = tts.getVoices();
                    if (voices != null) {
                        for (Voice v : voices) {
                            Locale loc = v.getLocale();
                            if (loc != null && ("hi".equalsIgnoreCase(loc.getLanguage())
                                    || "en".equalsIgnoreCase(loc.getLanguage()))) {
                                localVoices.add(v);
                                localVoiceLabels.add(v.getName() + " (" + loc.toLanguageTag() + ")");
                            }
                        }
                    }
                } catch (Exception ignored) { }

                int savedIdx = prefs.getInt("local_voice_idx", 0);
                applyLocalVoiceSelection(savedIdx);
            }
        });
    }

    private void applyLocalVoiceSelection(int spinnerIdx) {
        if (!ttsReady || tts == null) return;
        if (spinnerIdx > 0 && spinnerIdx - 1 < localVoices.size()) {
            tts.setVoice(localVoices.get(spinnerIdx - 1));
        } else {
            tts.setLanguage(new Locale("hi", "IN"));
        }
    }

    private void speakWithSelectedVoice(String text) {
        if (text == null || text.trim().isEmpty()) return;
        int engine = prefs.getInt("tts_engine_idx", 0);

        if (engine == 2) {
            String apiKey = prefs.getString("eleven_api_key", "").trim();
            String voiceId = prefs.getString("eleven_active_voice_id", "21m00Tcm4TlvDq8ikWAM").trim();
            if (!apiKey.isEmpty()) {
                speakWithElevenLabs(text, apiKey, voiceId);
                return;
            }
        } else if (engine == 1) {
            int cloudIdx = prefs.getInt("cloud_voice_idx", 0);
            if (cloudIdx == 2 || cloudIdx == 3) {
                speakWithEdgeTts(text, cloudIdx == 3 ? "en-IN-NeerjaNeural" : "hi-IN-SwaraNeural");
                return;
            }
        }

        speakWithLocalTts(text);
    }

    private void speakWithLocalTts(String text) {
        if (ttsReady && tts != null) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "devi_local_utt");
        }
    }

    private void speakWithElevenLabs(String text, String apiKey, String voiceId) {
        ioExecutor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL("https://api.elevenlabs.io/v1/text-to-speech/" + Uri.encode(voiceId));
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setDoOutput(true);
                conn.setRequestProperty("xi-api-key", apiKey);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("Accept", "audio/mpeg");

                JSONObject body = new JSONObject();
                body.put("text", text);
                body.put("model_id", "eleven_multilingual_v2");

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes("UTF-8"));
                }

                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    File outFile = new File(getCacheDir(), "eleven_reply.mp3");
                    try (InputStream is = conn.getInputStream();
                         FileOutputStream fos = new FileOutputStream(outFile)) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = is.read(buf)) != -1) fos.write(buf, 0, n);
                    }
                    runOnUiThread(() -> playAudioFile(outFile, text));
                } else {
                    runOnUiThread(() -> speakWithLocalTts(text));
                }
            } catch (Exception e) {
                runOnUiThread(() -> speakWithLocalTts(text));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private void speakWithEdgeTts(String text, String voiceName) {
        // Optional free/cloud endpoint hook; falls back cleanly to local TTS if unreachable
        ioExecutor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String endpoint = prefs.getString("free_tts_endpoint", "").trim();
                if (endpoint.isEmpty()) {
                    runOnUiThread(() -> speakWithLocalTts(text));
                    return;
                }
                URL url = new URL(endpoint);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(20000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");

                JSONObject body = new JSONObject();
                body.put("text", text);
                body.put("voice", voiceName);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes("UTF-8"));
                }

                if (conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
                    File outFile = new File(getCacheDir(), "cloud_reply.mp3");
                    try (InputStream is = conn.getInputStream();
                         FileOutputStream fos = new FileOutputStream(outFile)) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = is.read(buf)) != -1) fos.write(buf, 0, n);
                    }
                    runOnUiThread(() -> playAudioFile(outFile, text));
                } else {
                    runOnUiThread(() -> speakWithLocalTts(text));
                }
            } catch (Exception e) {
                runOnUiThread(() -> speakWithLocalTts(text));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private void playAudioFile(File file, String fallbackText) {
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(file.getAbsolutePath());
            mp.setOnCompletionListener(MediaPlayer::release);
            mp.setOnErrorListener((player, what, extra) -> {
                player.release();
                speakWithLocalTts(fallbackText);
                return true;
            });
            mp.prepare();
            mp.start();
        } catch (Exception e) {
            speakWithLocalTts(fallbackText);
        }
    }

    private void startSpeechInput(EditText targetInput) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech Recognition उपलब्ध नहीं है", Toast.LENGTH_SHORT).show();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
        try {
            startActivityForResult(intent, 301);
        } catch (Exception ignored) { }
    }

    private void updateClockAndGreeting() {
        Calendar cal = Calendar.getInstance();
        SimpleDateFormat sdf = new SimpleDateFormat("hh:mm:ss a", Locale.ENGLISH);
        String timeStr = sdf.format(cal.getTime()).toLowerCase(Locale.ENGLISH);

        String profileName = prefs.getString("profile_name", "Ram's Personal");
        if (personalTimeLine != null) {
            personalTimeLine.setText(profileName + " • " + timeStr);
        }

        int hour = cal.get(Calendar.HOUR_OF_DAY);
        String greet;
        if (hour >= 4 && hour < 12) {
            greet = "सुप्रभात!";
        } else if (hour >= 12 && hour < 17) {
            greet = "नमस्ते!";
        } else if (hour >= 17 && hour < 21) {
            greet = "शुभ संध्या!";
        } else {
            greet = "शुभ रात्रि!";
        }

        if (greetingText != null) {
            greetingText.setText(greet);
        }
    }

    private void updateCalendarTile() {
        Calendar cal = Calendar.getInstance();
        SimpleDateFormat dateFmt = new SimpleDateFormat("dd MMMM\nyyyy", new Locale("hi", "IN"));
        SimpleDateFormat dayFmt = new SimpleDateFormat("EEEE", new Locale("hi", "IN"));

        if (calendarDateText != null) {
            calendarDateText.setText(dateFmt.format(cal.getTime()));
        }
        if (calendarSubText != null) {
            calendarSubText.setText(dayFmt.format(cal.getTime()));
        }
    }

    private void refreshWeatherIfPermitted() {
        boolean fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
        boolean coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;

        if (!fine && !coarse) {
            if (mausamTempText != null) mausamTempText.setText("--");
            if (mausamSubText != null) mausamSubText.setText("लोकेशन मिलने पर मौसम अपडेट होगा");
            return;
        }

        Location loc = getLastKnownLocation();
        if (loc == null) {
            if (mausamSubText != null) mausamSubText.setText("लोकेशन खोजी जा रही है...");
            return;
        }

        final double lat = loc.getLatitude();
        final double lon = loc.getLongitude();

        ioExecutor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String apiUrl = "https://api.open-meteo.com/v1/forecast?latitude="
                    + lat + "&longitude=" + lon + "&current_weather=true";
                conn = (HttpURLConnection) new URL(apiUrl).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(12000);

                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                }

                JSONObject json = new JSONObject(sb.toString());
                JSONObject cw = json.optJSONObject("current_weather");
                if (cw != null) {
                    double temp = cw.optDouble("temperature", Double.NaN);
                    final String tempLabel = Double.isNaN(temp) ? "--" : Math.round(temp) + "°C";
                    runOnUiThread(() -> {
                        if (mausamTempText != null) mausamTempText.setText(tempLabel);
                        if (mausamSubText != null) mausamSubText.setText("लाइव मौसम अपडेट");
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (mausamSubText != null) mausamSubText.setText("मौसम अभी उपलब्ध नहीं");
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private Location getLastKnownLocation() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            List<String> providers = lm.getProviders(true);
            Location best = null;
            for (String p : providers) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getAccuracy() < best.getAccuracy())) {
                    best = l;
                }
            }
            return best;
        } catch (SecurityException e) {
            return null;
        }
    }

    private void toggleLanguageHint() {
        boolean english = prefs.getBoolean("use_english_hint", false);
        prefs.edit().putBoolean("use_english_hint", !english).apply();
        Toast.makeText(
            this,
            !english ? "Language hint: Hinglish / English" : "Language hint: हिंदी (Hindi)",
            Toast.LENGTH_SHORT
        ).show();
    }

    private boolean hasAnyApiKey() {
        return !prefs.getString("eleven_api_key", "").trim().isEmpty()
            || !prefs.getString("gemini_api_key", "").trim().isEmpty()
            || !prefs.getString("openrouter_api_key", "").trim().isEmpty();
    }

    private class HeartbeatPulseView extends View {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint heartPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wavePath = new Path();

        private float pulseScale = 1.0f;
        private float wavePhase = 0f;

        HeartbeatPulseView(Context context) {
            super(context);
            ringPaint.setStyle(Paint.Style.FILL);
            corePaint.setStyle(Paint.Style.FILL);
            heartPaint.setStyle(Paint.Style.FILL);
            heartPaint.setColor(pinkAccent);

            wavePaint.setStyle(Paint.Style.STROKE);
            wavePaint.setStrokeWidth(dp(2));
            wavePaint.setColor(pinkGlow);
            wavePaint.setPathEffect(new DashPathEffect(new float[]{dp(8), dp(5)}, 0));

            ValueAnimator beatAnim = ValueAnimator.ofFloat(1.0f, 1.12f, 1.0f);
            beatAnim.setDuration(900);
            beatAnim.setRepeatCount(ValueAnimator.INFINITE);
            beatAnim.setInterpolator(new AccelerateDecelerateInterpolator());
            beatAnim.addUpdateListener(a -> {
                pulseScale = (float) a.getAnimatedValue();
                invalidate();
            });
            beatAnim.start();

            ValueAnimator waveAnim = ValueAnimator.ofFloat(0f, 1f);
            waveAnim.setDuration(1400);
            waveAnim.setRepeatCount(ValueAnimator.INFINITE);
            waveAnim.setInterpolator(new AccelerateDecelerateInterpolator());
            waveAnim.addUpdateListener(a -> {
                wavePhase = (float) a.getAnimatedValue();
                invalidate();
            });
            waveAnim.start();
        }

        void triggerBeat() {
            ValueAnimator burst = ValueAnimator.ofFloat(1.0f, 1.22f, 1.0f);
            burst.setDuration(380);
            burst.addUpdateListener(a -> {
                pulseScale = (float) a.getAnimatedValue();
                invalidate();
            });
            burst.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float cy = h * 0.5f;
            float cx = w * 0.5f;

            // Background continuous ECG wave
            wavePath.reset();
            float step = Math.max(dp(12), w / 28f);
            float shift = wavePhase * step * 4f;
            wavePath.moveTo(-step * 4f, cy);
            int idx = 0;
            for (float x = -step * 4f + shift; x <= w + step * 4f; x += step) {
                float y = cy;
                int mod = idx % 8;
                if (mod == 2) y = cy - dp(14);
                else if (mod == 3) y = cy + dp(22);
                else if (mod == 4) y = cy - dp(28);
                else if (mod == 5) y = cy + dp(12);
                wavePath.lineTo(x, y);
                idx++;
            }
            canvas.drawPath(wavePath, wavePaint);

            // Outer pink glow ring
            float baseRadius = Math.min(w, h) * 0.27f * pulseScale;
            ringPaint.setColor(pinkGlow);
            canvas.drawCircle(cx, cy, baseRadius, ringPaint);

            // Inner dark circle
            corePaint.setColor(Color.parseColor("#180D1F"));
            canvas.drawCircle(cx, cy, baseRadius * 0.72f, corePaint);

            // Heart shape in center
            float hs = baseRadius * 0.26f;
            Path heart = new Path();
            heart.moveTo(cx, cy + hs * 0.9f);
            heart.cubicTo(cx - hs * 2.2f, cy - hs * 0.4f, cx - hs * 0.9f, cy - hs * 1.9f, cx, cy - hs * 0.6f);
            heart.cubicTo(cx + hs * 0.9f, cy - hs * 1.9f, cx + hs * 2.2f, cy - hs * 0.4f, cx, cy + hs * 0.9f);
            canvas.drawPath(heart, heartPaint);
        }
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacks(clockTicker);
        uiHandler.removeCallbacks(weatherTicker);
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        ioExecutor.shutdownNow();
        super.onDestroy();
    }
}
