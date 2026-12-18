package com.devi.assistant;

public final class DeviNativeEngine {
    static {
        System.loadLibrary("ggml-base");
        System.loadLibrary("ggml-cpu");
        System.loadLibrary("ggml");
        System.loadLibrary("llama");
        System.loadLibrary("devi_native");
    }

    private DeviNativeEngine() {}

    public static native boolean nativeLoadModel(
        String path, int contextSize, int threads
    );

    public static native String nativeGenerate(
        String systemPrompt, String question,
        int maxTokens, float temperature
    );

    public static native void nativeRelease();
}
