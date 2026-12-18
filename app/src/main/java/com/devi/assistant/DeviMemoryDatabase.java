package com.devi.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

public class DeviMemoryDatabase extends SQLiteOpenHelper {

    private static final String DB_NAME = "devi_memory.db";
    private static final int DB_VERSION = 1;

    public DeviMemoryDatabase(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
            "CREATE TABLE chat_history (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "role TEXT NOT NULL," +
            "message TEXT NOT NULL," +
            "created_at INTEGER NOT NULL)"
        );

        db.execSQL(
            "CREATE TABLE memories (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT," +
            "fact TEXT NOT NULL UNIQUE," +
            "category TEXT DEFAULT 'general'," +
            "importance INTEGER DEFAULT 5," +
            "pinned INTEGER DEFAULT 0," +
            "created_at INTEGER NOT NULL," +
            "updated_at INTEGER NOT NULL)"
        );

        db.execSQL(
            "CREATE INDEX idx_chat_created ON chat_history(created_at)"
        );

        db.execSQL(
            "CREATE INDEX idx_memory_updated ON memories(updated_at)"
        );
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Future database upgrades will be handled without deleting user data.
    }

    public synchronized void saveChat(String role, String message) {
        if (message == null || message.trim().isEmpty()) return;

        // Do not store messages containing common credential indicators.
        if (containsSensitiveData(message)) return;

        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("role", role == null ? "unknown" : role);
        values.put("message", message.trim());
        values.put("created_at", System.currentTimeMillis());
        db.insert("chat_history", null, values);
    }

    private boolean containsSensitiveData(String message) {
        String lower = message.toLowerCase(Locale.ROOT);

        String[] sensitiveTerms = {
            "password", "पासवर्ड", "passcode",
            "api key", "apikey", "secret",
            "token", "otp", "ओटीपी",
            "private key", "access key",
            "authorization", "bearer",
            "cvv", "credit card", "क्रेडिट कार्ड"
        };

        for (String term : sensitiveTerms) {
            if (lower.contains(term)) return true;
        }
        return false;
    }

    public synchronized void remember(
            String fact, String category, int importance, boolean pinned) {

        if (fact == null || fact.trim().isEmpty()) return;

        String cleanFact = fact.trim();
        long now = System.currentTimeMillis();

        SQLiteDatabase db = getWritableDatabase();

        ContentValues values = new ContentValues();
        values.put("fact", cleanFact);
        values.put("category",
                category == null ? "general" : category.trim());
        values.put("importance", Math.max(1, Math.min(10, importance)));
        values.put("pinned", pinned ? 1 : 0);
        values.put("updated_at", now);

        Cursor cursor = db.rawQuery(
                "SELECT id FROM memories WHERE fact = ?",
                new String[]{cleanFact});

        try {
            if (cursor.moveToFirst()) {
                db.update("memories", values, "fact = ?",
                        new String[]{cleanFact});
            } else {
                values.put("created_at", now);
                db.insert("memories", null, values);
            }
        } finally {
            cursor.close();
        }
    }

    public synchronized String getRelevantContext(String question) {
        StringBuilder result = new StringBuilder();
        SQLiteDatabase db = getReadableDatabase();

        result.append("DEVI LONG-TERM MEMORY:\n");

        ArrayList<String> memoryLines = new ArrayList<>();

        String cleanQuestion = question == null ? "" : question.toLowerCase(Locale.ROOT);
        String[] words = cleanQuestion.split("[^\\p{L}\\p{N}]+");

        StringBuilder selection = new StringBuilder("pinned = 1");
        ArrayList<String> args = new ArrayList<>();

        for (String word : words) {
            if (word.length() < 3 || args.size() >= 12) continue;

            selection.append(" OR fact LIKE ?");
            args.add("%" + word + "%");
        }

        Cursor memoryCursor = db.query(
                "memories",
                new String[]{"fact", "category", "pinned"},
                selection.toString(),
                args.toArray(new String[0]),
                null,
                null,
                "pinned DESC, importance DESC, updated_at DESC",
                "12"
        );

        try {
            while (memoryCursor.moveToNext()) {
                String fact = memoryCursor.getString(0);
                String category = memoryCursor.getString(1);
                boolean pinned = memoryCursor.getInt(2) == 1;

                memoryLines.add(
                    (pinned ? "[PINNED] " : "") +
                    "[" + category + "] " + fact
                );
            }
        } finally {
            memoryCursor.close();
        }

        for (String line : memoryLines) {
            result.append("- ").append(line).append("\n");
        }

        result.append("\nRECENT CONVERSATION:\n");

        ArrayList<String> recentLines = new ArrayList<>();

        Cursor chatCursor = db.query(
                "chat_history",
                new String[]{"role", "message"},
                null,
                null,
                null,
                null,
                "id DESC",
                "8"
        );

        try {
            while (chatCursor.moveToNext()) {
                String role = chatCursor.getString(0);
                String message = chatCursor.getString(1);

                if (message != null) {
                    recentLines.add(role + ": " + message);
                }
            }
        } finally {
            chatCursor.close();
        }

        Collections.reverse(recentLines);

        int used = 0;
        for (String line : recentLines) {
            if (used + line.length() > 3500) break;
            result.append(line).append("\n");
            used += line.length();
        }

        return result.toString();
    }

    public synchronized int getChatCount() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM chat_history", null);

        try {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        } finally {
            cursor.close();
        }
    }

    public synchronized int getMemoryCount() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM memories", null);

        try {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        } finally {
            cursor.close();
        }
    }
}
