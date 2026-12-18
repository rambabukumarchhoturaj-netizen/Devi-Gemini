package com.devi.assistant;

import android.graphics.Color;

/** Small palette module for switching between the original Devi, clean chat and Maya-inspired surfaces. */
public final class DeviThemePalette {
    public static final String MAYA = "maya";
    public static final String CLEAN_CHAT = "clean_chat";
    public static final String AI_GIRL = "ai_girl";

    private final String name;
    public DeviThemePalette(String name) { this.name = name == null ? MAYA : name; }
    public String name() { return name; }
    public boolean isLight() { return !AI_GIRL.equals(name); }
    public int background() { return isLight() ? Color.rgb(245, 243, 251) : Color.rgb(10, 12, 34); }
    public int panel() { return isLight() ? Color.WHITE : Color.rgb(37, 33, 69); }
    public int surface() { return isLight() ? Color.rgb(234, 232, 245) : Color.rgb(27, 25, 45); }
    public int accent() { return isLight() ? Color.rgb(111, 96, 176) : Color.rgb(158, 105, 255); }
    public int blue() { return isLight() ? Color.rgb(82, 126, 190) : Color.rgb(50, 165, 245); }
    public int text() { return isLight() ? Color.rgb(35, 34, 51) : Color.WHITE; }
    public int mutedText() { return isLight() ? Color.rgb(89, 86, 108) : Color.rgb(205, 199, 219); }
    public int border() { return isLight() ? Color.rgb(211, 207, 231) : Color.rgb(71, 63, 104); }
    public int labelColor(int original) {
        if (!isLight()) return original;
        if (original == Color.WHITE || original == 0xFFF2F3F5 || original == 0xFFF5F6F8
                || original == 0xFFE6E8ED || original == 0xFFD7D9E0) return text();
        if (original == 0xFF9A9DA7 || original == 0xFFB5B7C0 || original == 0xFFAEB1BA
                || original == 0xFFBDB8CC) return mutedText();
        return original;
    }
    public int surfaceColor(int original) {
        if (!isLight()) return original;
        int r=Color.red(original), g=Color.green(original), b=Color.blue(original);
        return r < 62 && g < 62 && b < 82 ? surface() : original;
    }
    public int buttonColor(int original) { return surfaceColor(original); }
    public int buttonTextColor(int background) {
        if (!isLight()) return Color.WHITE;
        double y=0.2126*Color.red(background)+0.7152*Color.green(background)+0.0722*Color.blue(background);
        return y > 164 ? text() : Color.WHITE;
    }
}
