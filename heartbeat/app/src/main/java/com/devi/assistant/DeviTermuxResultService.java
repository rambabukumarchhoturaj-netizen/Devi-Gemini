package com.devi.assistant;

import android.app.IntentService;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

public class DeviTermuxResultService extends IntentService {
    public static final String EXTRA_EXECUTION_ID = "devi_execution_id";
    public interface ResultListener {
        void onTermuxResult(int id, String stdout, String stderr,
                            int exitCode, int errorCode, String errorMessage);
    }
    private static volatile ResultListener listener;
    private static volatile ResultListener heartbeatListener;
    private static int nextId = 1000;

    public DeviTermuxResultService() {
        super("DeviTermuxResultService");
    }

    public static synchronized int nextExecutionId() {
        return nextId++;
    }

    public static void setListener(ResultListener value) {
        listener = value;
    }

    public static void setHeartbeatListener(ResultListener value) {
        heartbeatListener = value;
    }

    @Override
    protected void onHandleIntent(Intent intent) {
        if (intent == null) return;
        Bundle b = intent.getBundleExtra("result");
        if (b == null) return;

        int id = intent.getIntExtra(EXTRA_EXECUTION_ID, 0);
        String out = b.getString("stdout", "");
        String err = b.getString("stderr", "");
        int exit = b.getInt("exitCode", -1);
        int error = b.getInt("err", -1);
        String message = b.getString("errmsg", "");

        getSharedPreferences("devi_termux_results", MODE_PRIVATE)
            .edit().putInt("last_exit_code", exit)
            .putString("last_stdout", out)
            .putString("last_stderr", err)
            .putString("last_error", message)
            .apply();

        ResultListener current = listener;
        ResultListener heartbeatCurrent = heartbeatListener;
        if (current != null || heartbeatCurrent != null) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (current != null)
                    current.onTermuxResult(id, out, err, exit, error, message);
                if (heartbeatCurrent != null)
                    heartbeatCurrent.onTermuxResult(id, out, err, exit, error, message);
            });
        }
    }
}
