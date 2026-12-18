package com.devi.assistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.TelephonyManager;

/** Call-state awareness only; does not read caller number, record audio or place calls. */
public class DeviCallAwarenessReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction())) return;
        if (!context.getSharedPreferences("devi_settings", Context.MODE_PRIVATE)
                .getBoolean("call_awareness_enabled", false)) return;
        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        String safe = TelephonyManager.EXTRA_STATE_RINGING.equals(state) ? "ringing"
                : TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state) ? "in_call"
                : TelephonyManager.EXTRA_STATE_IDLE.equals(state) ? "idle" : "unknown";
        context.getSharedPreferences("devi_call_awareness", Context.MODE_PRIVATE)
                .edit().putString("last_call_state", safe)
                .putLong("last_call_state_at", System.currentTimeMillis()).apply();
    }
}
