package com.devi.assistant;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs the real AntiGem execution bridge (Go, verified upstream commit
 * 05c9277, GPLv3) inside the app sandbox.
 *
 * The compiled arm64 binary ships as jniLibs/arm64-v8a/libantigem_bridge.so
 * so Android installs it into the executable nativeLibraryDir (app data
 * directories are not executable for targetSdk >= 29). The bridge listens on
 * 127.0.0.1 only and requires the framed security-token header on every API
 * call except /api/health.
 *
 * The engine is an execution backend only: Gemini remains the chat brain and
 * all existing Heartbeat UI, memory and permissions stay untouched.
 */
public final class AntiGemEngine {

    private static final String TAG = "AntiGemEngine";
    private static final String BINARY_NAME = "libantigem_bridge.so";
    private static final String TOKEN_CHARS =
        "0123456789abcdefghijklmnopqrstuvwxyz";
    private static final int TOKEN_LENGTH = 12;
    private static final int MAX_OUTPUT_CHARS = 12000;
    private static final int MAX_SHELL_BYTES = 64 * 1024;
    private static final long HEALTH_INTERVAL_MS = 5000L;
    private static final long MAX_BACKOFF_MS = 30000L;

    private static volatile AntiGemEngine instance;

    private final Context appContext;
    private final SecureRandom random = new SecureRandom();
    private final AtomicBoolean starting = new AtomicBoolean(false);
    private final Object lifecycleLock = new Object();

    private volatile Process process;
    private volatile boolean ready;
    private volatile String version = "";
    private volatile String status = "Unavailable · engine not started";
    private volatile int port;
    private volatile String token = "";

    private volatile boolean userStopped = true;
    private volatile boolean watchdogRunning;
    private volatile boolean restartPending;
    private volatile Thread watchdogThread;
    private volatile int restartCount;
    private volatile int healthFailures;
    private volatile String lastError = "";

    private File workspaceDir;
    private File homeDir;
    private File logFile;

    private AntiGemEngine(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public static AntiGemEngine get(Context context) {
        if (instance == null) {
            synchronized (AntiGemEngine.class) {
                if (instance == null) {
                    instance = new AntiGemEngine(context);
                }
            }
        }
        return instance;
    }

    /** Starts the bridge and its health watchdog without blocking the UI. */
    public void startAsync() {
        userStopped = false;
        startWatchdog();
        if (isReady() || !starting.compareAndSet(false, true)) return;
        Thread thread = new Thread(() -> {
            try {
                startBlocking();
            } finally {
                starting.set(false);
            }
        }, "antigem-engine-start");
        thread.setDaemon(true);
        thread.start();
    }

    private void startWatchdog() {
        synchronized (lifecycleLock) {
            if (watchdogRunning) return;
            watchdogRunning = true;
        }
        Thread thread = new Thread(() -> {
            Log.i(TAG, "health watchdog started");
            while (!userStopped) {
                try {
                    Thread.sleep(HEALTH_INTERVAL_MS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (userStopped) break;
                try {
                    watchdogTick();
                } catch (Exception error) {
                    Log.w(TAG, "watchdog tick failed: " + error.getMessage());
                }
            }
            watchdogRunning = false;
            Log.i(TAG, "health watchdog stopped");
        }, "antigem-watchdog");
        thread.setDaemon(true);
        watchdogThread = thread;
        thread.start();
    }

    private void watchdogTick() {
        if (userStopped || restartPending) return;
        Process current = process;
        boolean alive = current != null && current.isAlive();
        boolean healthy = false;
        if (alive) {
            String health = rawHealth();
            if (health != null) {
                try {
                    healthy = "ok".equals(
                        new JSONObject(health).optString("status"));
                } catch (Exception ignored) { }
            }
        }

        if (healthy) {
            healthFailures = 0;
            return;
        }

        healthFailures++;
        if (alive && healthFailures < 2) {
            status = "Degraded · health check failed";
            Log.w(TAG, "health check failed once");
            return;
        }

        ready = false;
        lastError = alive
            ? "health check failed " + healthFailures + " times"
            : (current == null ? "engine process missing" : "engine process exited");
        Log.w(TAG, "engine unhealthy: " + lastError + "; scheduling recovery");
        synchronized (lifecycleLock) {
            stopLocked();
        }
        scheduleRestart();
    }

    private void scheduleRestart() {
        if (userStopped || restartPending) return;
        restartPending = true;
        restartCount++;
        long backoff = Math.min(MAX_BACKOFF_MS,
            1000L << Math.min(restartCount - 1, 5));
        status = "Unavailable · recovery " + restartCount
            + " in " + (backoff / 1000L) + "s";
        Log.i(TAG, "scheduled recovery #" + restartCount
            + " after " + backoff + "ms");
        Thread thread = new Thread(() -> {
            try {
                Thread.sleep(backoff);
                if (userStopped) return;
                if (!starting.compareAndSet(false, true)) return;
                try {
                    Log.i(TAG, "attempting engine recovery #" + restartCount);
                    startBlocking();
                } finally {
                    starting.set(false);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                restartPending = false;
            }
        }, "antigem-recovery");
        thread.setDaemon(true);
        thread.start();
    }

    public boolean isReady() {
        Process p = process;
        return ready && p != null && p.isAlive();
    }

    public String statusText() {
        if (isReady()) {
            return "Available · AntiGem engine "
                + (version.isEmpty() ? "" : "v" + version + " ")
                + "on 127.0.0.1:" + port;
        }
        String current = status;
        if (current == null || current.startsWith("Available")) {
            return "Unavailable · engine stopped";
        }
        return current;
    }

    public String workspacePath() {
        File dir = workspaceDir;
        if (dir == null) {
            dir = new File(appContext.getFilesDir(), "antigem/workspace");
        }
        return dir.getAbsolutePath();
    }

    /** True when the device provides the Android system shell. */
    public static boolean deviceShellAvailable() {
        File sh = new File("/system/bin/sh");
        return sh.exists() && sh.canExecute();
    }

    private void startBlocking() {
        synchronized (lifecycleLock) {
            startBlockingLocked();
        }
    }

    private void startBlockingLocked() {
        if (isReady()) return;
        ready = false;
        try {
            File filesDir = appContext.getFilesDir();
            workspaceDir = new File(filesDir, "antigem/workspace");
            homeDir = new File(filesDir, "antigem/home");
            if (!workspaceDir.isDirectory() && !workspaceDir.mkdirs()) {
                throw new IOException("workspace dir नहीं बना");
            }
            if (!homeDir.isDirectory() && !homeDir.mkdirs()) {
                throw new IOException("engine home dir नहीं बना");
            }
            logFile = new File(homeDir, "bridge.log");

            File binary = new File(
                appContext.getApplicationInfo().nativeLibraryDir, BINARY_NAME);
            if (!binary.isFile()) {
                status = "Unavailable · engine binary missing (" + binary.getName() + ")";
                return;
            }
            if (!binary.canExecute()) {
                status = "Unavailable · engine binary not executable";
                return;
            }

            port = findFreePort();
            token = generateToken();

            ProcessBuilder builder = new ProcessBuilder(
                binary.getAbsolutePath(),
                "-p", String.valueOf(port),
                "--bind", "127.0.0.1",
                "-t", token,
                "--no-hub",
                "--no-claude",
                "--no-opencode",
                "--no-codex",
                "--no-dsh",
                "--no-agy-patch",
                "--no-telemetry",
                "-d", workspaceDir.getAbsolutePath());
            builder.directory(workspaceDir);
            builder.redirectErrorStream(true);
            builder.redirectOutput(logFile);

            java.util.Map<String, String> env = builder.environment();
            env.put("HOME", homeDir.getAbsolutePath());
            env.put("TMPDIR", new File(appContext.getCacheDir(), "antigem").getAbsolutePath());
            new File(env.get("TMPDIR")).mkdirs();
            env.put("WORKSPACE_DIR", workspaceDir.getAbsolutePath());
            env.put("PATH", "/system/bin:/system/xbin:/product/bin");
            env.put("SHELL", "/system/bin/sh");

            status = "Starting · AntiGem engine";
            Process started = builder.start();
            process = started;
            ready = false;

            String lastError = "";
            long deadline = System.currentTimeMillis() + 10000L;
            while (System.currentTimeMillis() < deadline) {
                if (!started.isAlive()) {
                    lastError = "process exited (" + safeExitCode(started) + ")";
                    break;
                }
                String health = rawHealth();
                if (health != null) {
                    try {
                        JSONObject json = new JSONObject(health);
                        if ("ok".equals(json.optString("status"))) {
                            version = json.optString("version", "");
                            ready = true;
                            healthFailures = 0;
                            lastError = "";
                            status = statusText();
                            Log.i(TAG, "engine ready on port " + port
                                + " version " + version);
                            return;
                        }
                    } catch (Exception ignored) { }
                }
                Thread.sleep(150L);
            }
            status = "Unavailable · engine start failed"
                + (lastError.isEmpty() ? "" : " · " + lastError);
            Log.w(TAG, "engine start failed: " + lastError);
            stopLocked();
        } catch (Exception error) {
            lastError = error.getMessage() == null
                ? error.getClass().getSimpleName() : error.getMessage();
            status = "Unavailable · engine error: " + lastError;
            Log.e(TAG, "engine start error: " + lastError);
            stopLocked();
        }
    }

    private static int safeExitCode(Process p) {
        try {
            return p.exitValue();
        } catch (Exception error) {
            return -1;
        }
    }

    private static void forceDestroy(Process process) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                process.destroyForcibly();
            } else {
                process.destroy();
            }
        } catch (Exception ignored) { }
    }

    public void stop() {
        userStopped = true;
        ready = false;
        Thread watchdog = watchdogThread;
        if (watchdog != null) watchdog.interrupt();
        synchronized (lifecycleLock) {
            stopLocked();
        }
        status = "Unavailable · engine stopped";
        Log.i(TAG, "engine stopped by app");
    }

    public int restartCount() {
        return restartCount;
    }

    public int healthFailures() {
        return healthFailures;
    }

    public String lastError() {
        return lastError == null ? "" : lastError;
    }

    public boolean watchdogActive() {
        return watchdogRunning && !userStopped;
    }

    private void stopLocked() {
        Process p = process;
        process = null;
        if (p != null) {
            try { p.destroy(); } catch (Exception ignored) { }
            long deadline = System.currentTimeMillis() + 1200L;
            while (System.currentTimeMillis() < deadline) {
                try {
                    p.exitValue();
                    break;
                } catch (IllegalThreadStateException running) {
                    try { Thread.sleep(50L); } catch (InterruptedException ignored) { break; }
                } catch (Exception ignored) { break; }
            }
            boolean alive;
            try {
                p.exitValue();
                alive = false;
            } catch (IllegalThreadStateException running) {
                alive = true;
            } catch (Exception ignored) {
                alive = false;
            }
            if (alive) {
                forceDestroy(p);
            }
        }
        String current = status;
        if (current == null || current.startsWith("Available")) {
            status = "Unavailable · engine stopped";
        }
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1,
                java.net.InetAddress.getByName("127.0.0.1"))) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private String generateToken() {
        StringBuilder builder = new StringBuilder(TOKEN_LENGTH);
        for (int i = 0; i < TOKEN_LENGTH; i++) {
            builder.append(TOKEN_CHARS.charAt(random.nextInt(TOKEN_CHARS.length())));
        }
        return builder.toString();
    }

    private String framedHeaderName() {
        return "x-ag" + token + "_9qx";
    }

    private String rawHealth() {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("http://127.0.0.1:" + port + "/api/health");
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(400);
            connection.setReadTimeout(600);
            connection.setRequestMethod("GET");
            if (connection.getResponseCode() != 200) return null;
            return readAll(connection.getInputStream());
        } catch (Exception error) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /* ------------------------- bridge HTTP API ------------------------- */

    public static final class ApiResult {
        public final int code;
        public final String body;

        ApiResult(int code, String body) {
            this.code = code;
            this.body = body == null ? "" : body;
        }

        public boolean ok() {
            return code >= 200 && code < 300;
        }
    }

    private ApiResult request(String method, String path, JSONObject body)
            throws IOException {
        if (!isReady()) {
            throw new IOException("AntiGem engine अभी ready नहीं है — " + status);
        }
        HttpURLConnection connection = null;
        try {
            URL url = new URL("http://127.0.0.1:" + port + path);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(20000);
            connection.setRequestMethod(method);
            connection.setRequestProperty(framedHeaderName(), "1");
            connection.setRequestProperty("Accept", "application/json, text/plain, */*");
            if (body != null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 400
                ? connection.getErrorStream() : connection.getInputStream();
            return new ApiResult(code, stream == null ? "" : readAll(stream));
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readAll(InputStream stream) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = stream.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            if (out.size() > 2 * 1024 * 1024) break;
        }
        return out.toString("UTF-8");
    }

    private String errorOf(ApiResult result) {
        String body = result.body == null ? "" : result.body.trim();
        try {
            JSONObject json = new JSONObject(body);
            String message = json.optString("error", "");
            if (!message.isEmpty()) return message;
            String detail = json.optString("message", "");
            if (!detail.isEmpty()) return detail;
        } catch (Exception ignored) { }
        if (body.length() > 300) body = body.substring(0, 300) + "…";
        return body.isEmpty() ? ("HTTP " + result.code) : body;
    }

    private String requireOk(ApiResult result) throws IOException {
        if (!result.ok()) {
            throw new IOException(errorOf(result));
        }
        return result.body;
    }

    /* ------------------------- workspace sandbox ------------------------- */

    public File resolveInWorkspace(String path) throws IOException {
        File base = workspaceDir != null
            ? workspaceDir.getCanonicalFile()
            : new File(appContext.getFilesDir(), "antigem/workspace").getCanonicalFile();
        String raw = path == null ? "" : path.trim();
        File target;
        if (raw.isEmpty() || raw.equals(".") || raw.equals("~")) {
            target = base;
        } else if (raw.startsWith("~/")) {
            target = new File(base, raw.substring(2));
        } else if (raw.startsWith("/")) {
            target = new File(raw);
        } else {
            target = new File(base, raw);
        }
        File canonical = target.getCanonicalFile();
        if (!canonical.equals(base)
                && !canonical.getPath().startsWith(base.getPath() + File.separator)) {
            throw new IOException("path workspace के बाहर है: " + path);
        }
        return canonical;
    }

    private String relativeDisplay(File file) {
        try {
            File base = workspaceDir.getCanonicalFile();
            String path = file.getCanonicalPath();
            if (path.equals(base.getPath())) return ".";
            if (path.startsWith(base.getPath() + File.separator)) {
                return path.substring(base.getPath().length() + 1);
            }
            return path;
        } catch (Exception error) {
            return file.getName();
        }
    }

    public String fileList(String path) throws IOException {
        File dir = resolveInWorkspace(path);
        if (!dir.exists()) throw new IOException("folder नहीं मिला: " + relativeDisplay(dir));
        if (!dir.isDirectory()) throw new IOException("यह folder नहीं है: " + relativeDisplay(dir));
        String query = URLEncoder.encode(dir.getAbsolutePath(), "UTF-8");
        ApiResult result = request("GET", "/api/tree?depth=1&dir=" + query, null);
        return requireOk(result);
    }

    public String fileRead(String path) throws IOException {
        File file = resolveInWorkspace(path);
        if (!file.exists()) throw new IOException("फाइल नहीं मिली: " + relativeDisplay(file));
        if (file.isDirectory()) throw new IOException("यह folder है, फाइल नहीं");
        if (file.length() > 512 * 1024) {
            throw new IOException("फाइल बहुत बड़ी है (" + file.length() + " bytes); सीमा 512 KB है");
        }
        String query = URLEncoder.encode(file.getAbsolutePath(), "UTF-8");
        ApiResult result = request("GET", "/api/file/read?path=" + query, null);
        return requireOk(result);
    }

    public String fileWrite(String path, String content) throws IOException {
        File file = resolveInWorkspace(path);
        if (file.equals(new File(workspacePath()).getCanonicalFile())) {
            throw new IOException("workspace root पर फाइल नहीं लिखी जा सकती");
        }
        if (file.isDirectory()) throw new IOException("यह folder है, फाइल नहीं");
        JSONObject body = new JSONObject();
        try {
            body.put("path", file.getAbsolutePath());
            body.put("content", content == null ? "" : content);
            body.put("force", true);
        } catch (Exception error) {
            throw new IOException(error.getMessage());
        }
        ApiResult result = request("POST", "/api/file/save", body);
        requireOk(result);
        return "फाइल सेव हो गई: " + relativeDisplay(file)
            + " (" + (content == null ? 0 : content.length()) + " chars)";
    }

    public String fileCreate(String path, boolean directory) throws IOException {
        File file = resolveInWorkspace(path);
        if (file.equals(new File(workspacePath()).getCanonicalFile())) {
            throw new IOException("workspace root पहले से है");
        }
        JSONObject body = new JSONObject();
        try {
            body.put("path", file.getAbsolutePath());
            body.put("isDir", directory);
        } catch (Exception error) {
            throw new IOException(error.getMessage());
        }
        ApiResult result = request("POST", "/api/file/create", body);
        requireOk(result);
        return (directory ? "folder बना" : "फाइल बनी") + ": " + relativeDisplay(file);
    }

    public String fileDelete(String path) throws IOException {
        File file = resolveInWorkspace(path);
        if (file.equals(new File(workspacePath()).getCanonicalFile())) {
            throw new IOException("workspace root delete नहीं किया जा सकता");
        }
        if (!file.exists()) throw new IOException("मौजूद नहीं है: " + relativeDisplay(file));
        JSONObject body = new JSONObject();
        try {
            body.put("path", file.getAbsolutePath());
        } catch (Exception error) {
            throw new IOException(error.getMessage());
        }
        ApiResult result = request("POST", "/api/file/delete", body);
        requireOk(result);
        return "डिलीट हो गया: " + relativeDisplay(file);
    }

    public String fileRename(String path, String newPath) throws IOException {
        File from = resolveInWorkspace(path);
        File to = resolveInWorkspace(newPath);
        File root = new File(workspacePath()).getCanonicalFile();
        if (from.equals(root) || to.equals(root)) {
            throw new IOException("workspace root rename नहीं हो सकता");
        }
        JSONObject body = new JSONObject();
        try {
            body.put("path", from.getAbsolutePath());
            body.put("newPath", to.getAbsolutePath());
        } catch (Exception error) {
            throw new IOException(error.getMessage());
        }
        ApiResult result = request("POST", "/api/file/rename", body);
        requireOk(result);
        return "rename हो गया: " + relativeDisplay(from) + " → " + relativeDisplay(to);
    }

    public String filePatch(String path, int startLine, int endLine, String replacement)
            throws IOException {
        File file = resolveInWorkspace(path);
        if (!file.isFile()) throw new IOException("फाइल नहीं मिली: " + relativeDisplay(file));
        JSONObject body = new JSONObject();
        try {
            body.put("path", file.getAbsolutePath());
            body.put("startLine", startLine);
            body.put("endLine", endLine);
            body.put("replacement", replacement == null ? "" : replacement);
        } catch (Exception error) {
            throw new IOException(error.getMessage());
        }
        ApiResult result = request("POST", "/api/file/patch", body);
        requireOk(result);
        return "patch लागू हुआ: " + relativeDisplay(file);
    }

    /**
     * Searches workspace text files directly in Java. The bridge's own
     * /api/search shells out to ripgrep, which is not present in the app
     * sandbox, so this performs the real walk without pretending.
     */
    public String fileSearch(String query) throws IOException {
        String needle = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
        if (needle.isEmpty()) throw new IOException("search query खाली है");
        File base = new File(workspacePath()).getCanonicalFile();
        StringBuilder matches = new StringBuilder();
        int[] count = new int[]{0};
        int[] scanned = new int[]{0};
        searchDirectory(base, needle, matches, count, scanned);
        if (count[0] == 0) {
            return "कोई match नहीं मिला (" + scanned[0] + " files scan हुए)";
        }
        return matches.toString() + "\n(" + count[0] + " matches, "
            + scanned[0] + " files scan हुए)";
    }

    private void searchDirectory(File dir, String needle, StringBuilder out,
                                 int[] count, int[] scanned) {
        File[] entries = dir.listFiles();
        if (entries == null) return;
        java.util.Arrays.sort(entries, (a, b) ->
            a.getName().compareToIgnoreCase(b.getName()));
        entries: for (File entry : entries) {
            if (count[0] >= 100 || scanned[0] >= 2000) return;
            if (entry.isDirectory()) {
                if (entry.getName().equals(".git")) continue;
                searchDirectory(entry, needle, out, count, scanned);
                continue;
            }
            if (!entry.isFile() || entry.length() > 512 * 1024) continue;
            scanned[0]++;
            try (InputStream in = new FileInputStream(entry)) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int read;
                boolean binary = false;
                while ((read = in.read(chunk)) != -1) {
                    for (int i = 0; i < read; i++) {
                        if (chunk[i] == 0) { binary = true; break; }
                    }
                    if (binary) break;
                    buffer.write(chunk, 0, read);
                    if (buffer.size() > 512 * 1024) { binary = true; break; }
                }
                if (binary) continue entries;
                String text = buffer.toString("UTF-8");
                String[] lines = text.split("\n", -1);
                for (int i = 0; i < lines.length && count[0] < 100; i++) {
                    if (lines[i].toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                        count[0]++;
                        out.append(relativeDisplay(entry)).append(':')
                            .append(i + 1).append(": ")
                            .append(lines[i].trim())
                            .append('\n');
                    }
                }
                if (out.length() > 12000) return;
            } catch (Exception ignored) { }
        }
    }

    /* ------------------------- projects ------------------------- */

    public String projectList() throws IOException {
        ApiResult result = request("GET", "/api/projects", null);
        return requireOk(result);
    }

    public String projectCreate(String name, String template) throws IOException {
        String project = name == null ? "" : name.trim();
        if (project.isEmpty()) throw new IOException("project name खाली है");
        if (project.contains("/") || project.contains("\\")
                || project.equals(".") || project.equals("..")) {
            throw new IOException("project name में path नहीं हो सकता");
        }
        String tmpl = template == null ? "web" : template.trim().toLowerCase();
        if (!java.util.Arrays.asList("web", "python", "node", "kotlin", "cpp", "blank")
                .contains(tmpl)) {
            throw new IOException("template registered नहीं है: " + tmpl);
        }
        JSONObject body = new JSONObject();
        try {
            body.put("name", project);
            body.put("template", tmpl);
            body.put("path", workspacePath());
        } catch (Exception error) {
            throw new IOException(error.getMessage());
        }
        ApiResult result = request("POST", "/api/projects/create", body);
        requireOk(result);
        return "project बन गया: " + project + " (" + tmpl + ") → "
            + relativeDisplay(resolveInWorkspace(project));
    }

    /* ------------------------- real device shell ------------------------- */

    public interface CancelCheck {
        boolean isCancelled();
    }

    public String shellRun(String command, long timeoutMs) throws IOException {
        return shellRun(command, timeoutMs, null);
    }

    public String shellRun(String command, long timeoutMs, CancelCheck cancel)
            throws IOException {
        String cmd = command == null ? "" : command.trim();
        if (cmd.isEmpty()) throw new IOException("command खाली है");
        if (!deviceShellAvailable()) {
            throw new IOException("/system/bin/sh उपलब्ध नहीं है");
        }
        long timeout = timeoutMs <= 0 ? 15000L : timeoutMs;
        if (timeout > 60000L) timeout = 60000L;

        ProcessBuilder builder = new ProcessBuilder("/system/bin/sh", "-c", cmd);
        builder.directory(new File(workspacePath()));
        builder.redirectErrorStream(true);
        File wd = workspaceDir != null ? workspaceDir
            : new File(appContext.getFilesDir(), "antigem/workspace");
        builder.directory(wd);
        java.util.Map<String, String> env = builder.environment();
        env.put("HOME", homeDir != null ? homeDir.getAbsolutePath() : wd.getAbsolutePath());
        env.put("PATH", "/system/bin:/system/xbin:/product/bin");
        if (homeDir != null) env.put("TMPDIR", homeDir.getAbsolutePath());

        final Process proc = builder.start();
        final ByteArrayOutputStream captured = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            byte[] buffer = new byte[4096];
            try (InputStream in = proc.getInputStream()) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    synchronized (captured) {
                        int remaining = MAX_SHELL_BYTES - captured.size();
                        if (remaining > 0) captured.write(buffer, 0, Math.min(read, remaining));
                    }
                }
            } catch (Exception ignored) { }
        }, "antigem-shell-reader");
        reader.setDaemon(true);
        reader.start();

        boolean exited = false;
        boolean cancelled = false;
        int exitCode = -1;
        long deadline = System.currentTimeMillis() + timeout;
        while (System.currentTimeMillis() < deadline) {
            if (cancel != null && cancel.isCancelled()) {
                cancelled = true;
                try { proc.destroy(); } catch (Exception ignored) { }
                break;
            }
            try {
                exitCode = proc.exitValue();
                exited = true;
                break;
            } catch (IllegalThreadStateException running) {
                try { Thread.sleep(60L); } catch (InterruptedException ignored) { }
            }
        }
        if (!exited && !cancelled) {
            try { proc.destroy(); } catch (Exception ignored) { }
        }
        try { reader.join(1500L); } catch (InterruptedException ignored) { }
        String output;
        synchronized (captured) {
            output = captured.toString("UTF-8");
        }
        if (output.length() > MAX_OUTPUT_CHARS) {
            output = output.substring(0, MAX_OUTPUT_CHARS) + "\n…(output truncated)";
        }
        StringBuilder result = new StringBuilder();
        if (cancelled) {
            result.append("⏹ अनुरोध रद्द किया गया — process kill किया गया\n");
        } else if (!exited) {
            result.append("⏱ timeout ").append(timeout).append("ms — process kill किया गया\n");
        } else {
            result.append("exit code: ").append(exitCode).append('\n');
        }
        if (output.isEmpty()) {
            result.append("(कोई output नहीं)");
        } else {
            result.append(output);
        }
        return result.toString();
    }
}
