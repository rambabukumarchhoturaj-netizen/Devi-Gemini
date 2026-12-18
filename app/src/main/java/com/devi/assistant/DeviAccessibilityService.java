package com.devi.assistant;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DeviAccessibilityService extends AccessibilityService {
    private static DeviAccessibilityService instance;
    private static String lastExternalScreenText = "";
    private static String lastExternalPackage = "";

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || instance == null) return;

        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
                type != AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            return;
        }

        CharSequence packageName = event.getPackageName();
        if (packageName == null ||
                getPackageName().contentEquals(packageName)) {
            return;
        }

        // नई बाहरी विंडो खुलने पर ही पुराना स्क्रीन टेक्स्ट साफ करें।
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            clearScreenCache();
        }

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        try {
            CharSequence rootPackage = root.getPackageName();

            // केवल उसी ऐप की स्क्रीन पढ़ें जिससे Accessibility event आया है।
            if (rootPackage == null ||
                    !packageName.toString().contentEquals(rootPackage)) {
                return;
            }

            StringBuilder result = new StringBuilder();
            collectVisibleText(root, result);
            String captured = result.toString().trim();

            if (!captured.isEmpty()) {
                lastExternalScreenText = captured;
                lastExternalPackage = packageName.toString();
            }
        } finally {
            root.recycle();
        }
    }

    public static String consumeLastExternalScreenText() {
        if (instance == null) return "";

        String result = lastExternalScreenText;
        lastExternalScreenText = "";
        lastExternalPackage = "";
        return result == null ? "" : result.trim();
    }

    // नया फ़ीचर 1: वर्तमान में खुले बाहरी ऐप का पैकेज नाम प्राप्त करें
    public static String getLastExternalPackage() {
        if (instance == null || lastExternalPackage == null) return "";
        return lastExternalPackage;
    }

    public static String readVisibleScreenText() {
        if (instance == null) return "";

        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) return "";

        StringBuilder result = new StringBuilder();
        try {
            collectVisibleText(root, result);
        } finally {
            root.recycle();
        }
        return result.toString().trim();
    }

    // नया फ़ीचर 2: स्क्रीन टेक्स्ट से 4-8 अंकों का OTP या वेरिफिकेशन कोड निकालें
    public static String extractCodeFromScreen() {
        String screenText = readVisibleScreenText();
        if (screenText.isEmpty()) {
            screenText = lastExternalScreenText;
        }
        if (screenText == null || screenText.isEmpty()) return "";

        Pattern pattern = Pattern.compile("\\b\\d{4,8}\\b");
        Matcher matcher = pattern.matcher(screenText);
        if (matcher.find()) {
            return matcher.group();
        }
        return "";
    }

    private static void collectVisibleText(
            AccessibilityNodeInfo node, StringBuilder result) {
        if (node == null || result.length() >= 6000) return;

        // Password और editable input fields को कभी कैश न करें।
        if (node.isPassword() || node.isEditable()) return;

        CharSequence text = node.getText();
        CharSequence description = node.getContentDescription();

        appendScreenText(result, text);
        if (description != null &&
                (text == null || !description.toString().equals(text.toString()))) {
            appendScreenText(result, description);
        }

        for (int i = 0; i < node.getChildCount(); i++) {
            if (result.length() >= 6000) break;

            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                collectVisibleText(child, result);
                child.recycle();
            }
        }
    }

    private static void appendScreenText(
            StringBuilder result, CharSequence value) {
        if (value == null || result.length() >= 6000) return;

        String text = value.toString().trim();
        if (text.isEmpty() || result.indexOf(text) >= 0) return;

        if (result.length() > 0) result.append('\n');
        int remaining = 6000 - result.length();
        result.append(text.substring(0, Math.min(text.length(), remaining)));
    }

    private static void clearScreenCache() {
        lastExternalScreenText = "";
        lastExternalPackage = "";
    }

    @Override
    public void onInterrupt() {
        clearScreenCache();
    }

    @Override
    public void onDestroy() {
        clearScreenCache();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    public static boolean isConnected() {
        return instance != null;
    }

    // नया फ़ीचर 3: ग्लोबल सिस्टम नेविगेशन एक्शन्स
    public static boolean goBack() {
        return instance != null && instance.performGlobalAction(GLOBAL_ACTION_BACK);
    }

    public static boolean goHome() {
        return instance != null && instance.performGlobalAction(GLOBAL_ACTION_HOME);
    }

    public static boolean openRecents() {
        return instance != null && instance.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    public static boolean openNotifications() {
        return instance != null && instance.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }

    // सटीक टेक्स्ट मैच पर टैप करें
    public static boolean tapText(String text) {
        if (instance == null || text == null) return false;
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) return false;
        try {
            return clickNode(root, text, false, false);
        } finally {
            root.recycle();
        }
    }

    // नया फ़ीचर 4: आंशिक (Partial) टेक्स्ट मैच पर टैप करें
    public static boolean tapTextContains(String partialText) {
        if (instance == null || partialText == null) return false;
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) return false;
        try {
            return clickNode(root, partialText, true, false);
        } finally {
            root.recycle();
        }
    }

    // नया फ़ीचर 5: किसी टेक्स्ट या आइटम पर लॉन्ग प्रेस (Long Click) करें
    public static boolean longPressText(String text) {
        if (instance == null || text == null) return false;
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) return false;
        try {
            return clickNode(root, text, true, true);
        } finally {
            root.recycle();
        }
    }

    private static boolean clickNode(
            AccessibilityNodeInfo node, String text, boolean partialMatch, boolean longClick) {
        CharSequence label = node.getText();
        CharSequence desc = node.getContentDescription();

        boolean matched = false;
        String target = text.toLowerCase();

        if (label != null) {
            String l = label.toString().toLowerCase();
            matched = partialMatch ? l.contains(target) : l.equals(target);
        }
        if (!matched && desc != null) {
            String d = desc.toString().toLowerCase();
            matched = partialMatch ? d.contains(target) : d.equals(target);
        }

        if (matched) {
            int action = longClick
                    ? AccessibilityNodeInfo.ACTION_LONG_CLICK
                    : AccessibilityNodeInfo.ACTION_CLICK;
            boolean isActionable = longClick ? node.isLongClickable() : node.isClickable();

            if (isActionable && node.performAction(action)) return true;

            AccessibilityNodeInfo parent = node.getParent();
            if (parent != null) {
                boolean result = parent.performAction(action);
                parent.recycle();
                if (result) return true;
            }
        }

        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean result = clickNode(child, text, partialMatch, longClick);
                child.recycle();
                if (result) return true;
            }
        }
        return false;
    }

    public static boolean typeText(String text) {
        if (instance == null || text == null) return false;
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) return false;
        try {
            AccessibilityNodeInfo field = findEditable(root);
            if (field == null) return false;
            Bundle args = new Bundle();
            args.putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            boolean result = field.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            field.recycle();
            return result;
        } finally {
            root.recycle();
        }
    }

    private static AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node) {
        if (node.isEditable() && node.isEnabled()) {
            return AccessibilityNodeInfo.obtain(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                AccessibilityNodeInfo found = findEditable(child);
                child.recycle();
                if (found != null) return found;
            }
        }
        return null;
    }

    public static boolean scroll(boolean down) {
        if (instance == null) return false;
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) return false;
        try {
            return scrollNode(root, down);
        } finally {
            root.recycle();
        }
    }

    private static boolean scrollNode(AccessibilityNodeInfo node, boolean down) {
        if (node.isScrollable()) {
            int action = down ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                              : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
            if (node.performAction(action)) return true;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean result = scrollNode(child, down);
                child.recycle();
                if (result) return true;
            }
        }
        return false;
    }
}
