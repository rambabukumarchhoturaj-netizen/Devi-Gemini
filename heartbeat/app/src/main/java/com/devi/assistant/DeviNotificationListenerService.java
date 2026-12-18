package com.devi.assistant;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.content.SharedPreferences;

/** Opt-in notification awareness. Stores counts/timestamps only, never notification text. */
public class DeviNotificationListenerService extends NotificationListenerService {
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || sbn.getPackageName() == null) return;
        getSharedPreferences("devi_notification_awareness", MODE_PRIVATE).edit()
                .putLong("last_notification_at", System.currentTimeMillis())
                .putString("last_notification_package", sbn.getPackageName())
                .putInt("notification_count",
                        getSharedPreferences("devi_notification_awareness", MODE_PRIVATE)
                                .getInt("notification_count", 0) + 1)
                .apply();
    }
}
