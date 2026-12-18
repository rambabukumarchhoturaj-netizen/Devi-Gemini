package com.devi.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

public class DeviMemoryDatabase extends SQLiteOpenHelper {

    private static final String DB_NAME = "devi_memory.db";
    private static final int DB_VERSION = 2;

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
            "conversation_id TEXT NOT NULL DEFAULT 'legacy'," +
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
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE chat_history ADD COLUMN conversation_id TEXT NOT NULL DEFAULT 'legacy'");
        }
    }

    public static final class ChatRow {
        public final long id;
        public final String role;
        public final String message;
        public ChatRow(long id, String role, String message) {
            this.id = id; this.role = role; this.message = message;
        }
    }

    public synchronized long saveChat(String role, String message) {
        return saveChat(role, message, "legacy");
    }

    public synchronized long saveChat(String role, String message, String conversationId) {
        if (message == null || message.trim().isEmpty()) return -1;

        // Do not store messages containing common credential indicators.
        if (containsSensitiveData(message)) return -1;

        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("role", role == null ? "unknown" : role);
        values.put("message", message.trim());
        values.put("conversation_id", conversationId == null || conversationId.trim().isEmpty()
            ? "legacy" : conversationId.trim());
        values.put("created_at", System.currentTimeMillis());
        return db.insert("chat_history", null, values);
    }

    public synchronized ArrayList<ChatRow> getRecentChat(int limit) {
        return getRecentChat(limit, null);
    }

    public synchronized ArrayList<ChatRow> getRecentChat(int limit, String conversationId) {
        ArrayList<ChatRow> rows = new ArrayList<>();
        String selection = conversationId == null ? null : "conversation_id = ?";
        String[] selectionArgs = conversationId == null ? null : new String[]{conversationId};
        try (Cursor cursor = getReadableDatabase().query("chat_history",
                new String[]{"id", "role", "message"}, selection, selectionArgs, null, null,
                "created_at DESC, id DESC", String.valueOf(Math.max(1, Math.min(limit, 500))))) {
            while (cursor.moveToNext()) rows.add(new ChatRow(
                cursor.getLong(0), cursor.getString(1), cursor.getString(2)));
        }
        Collections.reverse(rows);
        return rows;
    }

    public static final class ConversationPreview {
        public final String id;
        public final String title;
        public ConversationPreview(String id, String title) { this.id = id; this.title = title; }
    }

    public synchronized ArrayList<ConversationPreview> getConversationPreviews(int limit) {
        java.util.LinkedHashMap<String, String> previews = new java.util.LinkedHashMap<>();
        try (Cursor cursor = getReadableDatabase().query("chat_history",
                new String[]{"conversation_id", "role", "message"}, null, null, null, null,
                "id DESC", "2000")) {
            while (cursor.moveToNext() && previews.size() < Math.max(1, Math.min(limit, 100))) {
                String id = cursor.getString(0);
                if (id == null) continue;
                String role = cursor.getString(1);
                String message = cursor.getString(2);
                String title = previews.get(id);
                if (title != null) {
                    if (("Conversation".equals(title) || "Older conversation".equals(title))
                            && "आप".equals(role) && message != null && !message.trim().isEmpty()) {
                        title = message.replaceAll("\\s+", " ").trim();
                        if (title.length() > 54) title = title.substring(0, 51) + "…";
                        previews.put(id, title);
                    }
                    continue;
                }
                title = "legacy".equals(id) ? "Older conversation" : "Conversation";
                if ("आप".equals(role) && message != null && !message.trim().isEmpty()) {
                    title = message.replaceAll("\\s+", " ").trim();
                    if (title.length() > 54) title = title.substring(0, 51) + "…";
                }
                previews.put(id, title);
            }
        }
        ArrayList<ConversationPreview> result = new ArrayList<>();
        for (java.util.Map.Entry<String, String> item : previews.entrySet())
            result.add(new ConversationPreview(item.getKey(), item.getValue()));
        return result;
    }

    public synchronized int getChatCount() {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM chat_history", null)) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    public synchronized void clearChatHistory() {
        getWritableDatabase().delete("chat_history", null, null);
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
        if (containsSensitiveData(cleanFact)) return;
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
        return getRelevantContext(question, null);
    }

    public synchronized String getRelevantContext(String question, String conversationId) {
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

        String chatSelection = conversationId == null || conversationId.trim().isEmpty()
                ? null : "conversation_id = ?";
        String[] chatSelectionArgs = chatSelection == null
                ? null : new String[]{conversationId.trim()};

        Cursor chatCursor = db.query(
                "chat_history",
                new String[]{"role", "message"},
                chatSelection,
                chatSelectionArgs,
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


    public synchronized ArrayList<String> getRecentMemories(int limit) {
        ArrayList<String> rows = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("memories",
                new String[]{"fact", "category", "importance", "pinned"},
                null, null, null, null, "pinned DESC, updated_at DESC",
                String.valueOf(Math.max(1, Math.min(limit, 100))))) {
            while (cursor.moveToNext()) {
                rows.add((cursor.getInt(3) == 1 ? "★ " : "")
                    + "[" + cursor.getString(1) + ", " + cursor.getInt(2)
                    + "] " + cursor.getString(0));
            }
        }
        return rows;
    }

    /** Export existing explicitly saved facts for opt-in, additive local Mind sync. */
    public synchronized JSONArray exportMemoriesForMind(int offset, int limit) {
        JSONArray rows = new JSONArray();
        int safeOffset = Math.max(0, offset);
        int safeLimit = Math.max(1, Math.min(limit, 64));
        try (Cursor cursor = getReadableDatabase().query("memories",
                new String[]{"id", "fact", "category", "importance", "pinned", "updated_at"},
                null, null, null, null, "id ASC", safeLimit + " OFFSET " + safeOffset)) {
            while (cursor.moveToNext()) {
                JSONObject item = new JSONObject();
                item.put("id", cursor.getLong(0));
                item.put("fact", cursor.getString(1));
                item.put("category", cursor.getString(2));
                item.put("importance", cursor.getInt(3));
                item.put("pinned", cursor.getInt(4) == 1);
                item.put("updated_at", cursor.getLong(5));
                rows.put(item);
            }
        } catch (Exception ignored) { }
        return rows;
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
