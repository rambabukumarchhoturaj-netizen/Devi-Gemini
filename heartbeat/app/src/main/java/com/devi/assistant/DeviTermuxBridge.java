package com.devi.assistant;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

public class DeviTermuxBridge {
    public interface Callback {
        void onStarted(int executionId);
        void onError(String message);
    }

    private static final String TERMUX = "com.termux";
    private static final String ACTION = "com.termux.RUN_COMMAND";
    private final Context context;

    public DeviTermuxBridge(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean isTermuxInstalled() {
        try {
            context.getPackageManager().getPackageInfo(TERMUX, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean hasRunPermission() {
        return context.checkSelfPermission(
            "com.termux.permission.RUN_COMMAND"
        ) == PackageManager.PERMISSION_GRANTED;
    }

    public void runCommand(String command, String workdir, Callback callback) {
        if (command == null || command.trim().isEmpty()) {
            callback.onError("Command खाली है।");
            return;
        }
        if (!isTermuxInstalled()) {
            callback.onError("Termux installed नहीं है।");
            return;
        }
        if (!hasRunPermission()) {
            callback.onError("Devi को Termux RUN_COMMAND permission दें।");
            return;
        }

        int id = DeviTermuxResultService.nextExecutionId();
        Intent resultIntent = new Intent(context,
            DeviTermuxResultService.class);
        resultIntent.putExtra(
            DeviTermuxResultService.EXTRA_EXECUTION_ID, id);

        int flags = PendingIntent.FLAG_ONE_SHOT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }

        PendingIntent resultPending = PendingIntent.getService(
            context, id, resultIntent, flags);

        Intent run = new Intent(ACTION);
        run.setClassName(TERMUX, "com.termux.app.RunCommandService");
        run.setAction(ACTION);
        run.putExtra("com.termux.RUN_COMMAND_PATH",
            "/data/data/com.termux/files/usr/bin/bash");
        run.putExtra("com.termux.RUN_COMMAND_ARGUMENTS",
            new String[]{"-lc", command});
        run.putExtra("com.termux.RUN_COMMAND_WORKDIR",
            workdir == null || workdir.trim().isEmpty()
                ? "/data/data/com.termux/files/home" : workdir);
        run.putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
        run.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT",
            resultPending);
        run.putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL",
            "Devi Workspace");

        try {
            context.startService(run);
            callback.onStarted(id);
        } catch (Exception e) {
            resultPending.cancel();
            callback.onError("Termux command शुरू नहीं हुआ: "
                + e.getMessage());
        }
    }


    /**
     * Fixed-purpose Heartbeat chat transport.
     * Never accepts an executable, shell command, or working directory from UI.
     */
    public void runHeartbeatChat(String requestJson, Callback callback) {
        if (callback == null) return;
        if (requestJson == null || requestJson.trim().isEmpty()
                || requestJson.length() > 12000) {
            callback.onError("संदेश का आकार अमान्य है।");
            return;
        }
        if (!isTermuxInstalled()) {
            callback.onError("Termux उपलब्ध नहीं है।");
            return;
        }
        if (!hasRunPermission()) {
            callback.onError("Termux RUN_COMMAND permission उपलब्ध नहीं है।");
            return;
        }

        int id = DeviTermuxResultService.nextExecutionId();
        Intent resultIntent = new Intent(context,
            DeviTermuxResultService.class);
        resultIntent.putExtra(
            DeviTermuxResultService.EXTRA_EXECUTION_ID, id);

        int flags = PendingIntent.FLAG_ONE_SHOT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }

        PendingIntent resultPending = PendingIntent.getService(
            context, id, resultIntent, flags);

        Intent run = new Intent(ACTION);
        run.setClassName(TERMUX, "com.termux.app.RunCommandService");
        run.setAction(ACTION);

        run.putExtra("com.termux.RUN_COMMAND_PATH",
            "/data/data/com.termux/files/usr/bin/python");
        run.putExtra("com.termux.RUN_COMMAND_ARGUMENTS",
            new String[]{
                "/data/data/com.termux/files/home/myai/devi_direct/heartbeat_runtime/heartbeat_entry.py"
            });
        run.putExtra("com.termux.RUN_COMMAND_STDIN", requestJson);
        run.putExtra("com.termux.RUN_COMMAND_WORKDIR",
            "/data/data/com.termux/files/home/myai/devi_direct/heartbeat_runtime");
        run.putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
        run.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT",
            resultPending);
        run.putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL",
            "Heartbeat Local Chat");

        try {
            context.startService(run);
            callback.onStarted(id);
        } catch (Exception e) {
            resultPending.cancel();
            callback.onError("Heartbeat runtime शुरू नहीं हुआ।");
        }
    }

}
