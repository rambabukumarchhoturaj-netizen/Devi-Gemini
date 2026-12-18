package com.devi.assistant;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class DeviWakeWordModelManager {

    private static final String MODEL_URL =
        "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip";

    private static final String EXPECTED_SHA256 =
        "7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48";

    private static final long ARCHIVE_BYTES = 44458845L;
    private static final long MODEL_BYTES = 82084166L;

    private static final String MODEL_NAME =
        "vosk-model-small-hi-0.22";

    private DeviWakeWordModelManager() { }

    public interface ProgressListener {
        void onProgress(int percent);
        void onStage(String message);
    }

    public static File getModelDirectory(Context context) {
        return new File(context.getFilesDir(), MODEL_NAME);
    }

    public static boolean isModelReady(Context context) {
        File model = getModelDirectory(context);

        return validFile(model, "am/final.mdl")
            && validFile(model, "graph/Gr.fst")
            && validFile(model, "graph/HCLr.fst")
            && validFile(model, "conf/model.conf")
            && validFile(model, "conf/mfcc.conf");
    }

    private static boolean validFile(File root, String relative) {
        File file = new File(root, relative);
        return file.isFile() && file.length() > 0;
    }

    public static File ensureModel(
        Context context,
        ProgressListener listener
    ) throws Exception {

        if (isModelReady(context)) {
            notifyStage(listener, "Hindi model पहले से तैयार है।");
            return getModelDirectory(context);
        }

        File base = context.getFilesDir();
        File archive = new File(base, "vosk-model-download.tmp");
        File extraction = new File(base, "vosk-model-extract.tmp");
        File destination = getModelDirectory(context);

        if (destination.exists()) {
            throw new IllegalStateException(
                "मौजूदा model folder अधूरा है। उसे overwrite नहीं किया गया।"
            );
        }

        deleteTree(extraction);
        if (archive.exists() && !archive.delete()) {
            throw new IllegalStateException("पुरानी temporary ZIP हट नहीं सकी।");
        }

        try {
            download(archive, listener);
            verifyArchive(archive, listener);
            extract(archive, extraction, listener);

            File extractedModel = new File(extraction, MODEL_NAME);

            if (!isModelReadyAt(extractedModel)) {
                throw new IllegalStateException(
                    "Extracted Hindi model की जरूरी files अधूरी हैं।"
                );
            }

            long extractedBytes = directoryBytes(extractedModel);
            if (extractedBytes != MODEL_BYTES) {
                throw new IllegalStateException(
                    "Extracted model size mismatch: " + extractedBytes
                );
            }

            if (!extractedModel.renameTo(destination)) {
                throw new IllegalStateException(
                    "Model को app storage में final location पर नहीं रख सके।"
                );
            }

            notifyStage(listener, "Hindi model तैयार और verified है।");
            return destination;

        } finally {
            if (archive.exists()) archive.delete();
            deleteTree(extraction);
        }
    }

    private static void download(
        File destination,
        ProgressListener listener
    ) throws Exception {

        notifyStage(listener, "Official Hindi model डाउनलोड हो रहा है...");

        HttpURLConnection connection = null;

        try {
            connection = (HttpURLConnection)
                new URL(MODEL_URL).openConnection();

            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(30000);
            connection.setRequestMethod("GET");

            int response = connection.getResponseCode();
            if (response != HttpURLConnection.HTTP_OK) {
                throw new IllegalStateException(
                    "Model download HTTP error: " + response
                );
            }

            long contentLength = connection.getContentLengthLong();
            if (contentLength != ARCHIVE_BYTES) {
                throw new IllegalStateException(
                    "Official ZIP size unexpected: " + contentLength
                );
            }

            long total = 0;
            byte[] buffer = new byte[16384];

            try (
                InputStream input = new BufferedInputStream(
                    connection.getInputStream()
                );
                FileOutputStream output = new FileOutputStream(destination)
            ) {
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;

                    if (total > ARCHIVE_BYTES) {
                        throw new IllegalStateException(
                            "ZIP expected size से बड़ी है।"
                        );
                    }

                    output.write(buffer, 0, count);

                    if (listener != null) {
                        listener.onProgress(
                            (int) Math.min(100, total * 100 / ARCHIVE_BYTES)
                        );
                    }
                }

                output.getFD().sync();
            }

            if (total != ARCHIVE_BYTES) {
                throw new IllegalStateException(
                    "Incomplete ZIP download: " + total
                );
            }

        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static void verifyArchive(
        File archive,
        ProgressListener listener
    ) throws Exception {

        notifyStage(listener, "SHA-256 और ZIP verify हो रही है...");

        MessageDigest digest = MessageDigest.getInstance("SHA-256");

        try (
            InputStream input = new BufferedInputStream(
                new FileInputStream(archive)
            )
        ) {
            byte[] buffer = new byte[16384];
            int count;

            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }
        }

        StringBuilder actual = new StringBuilder();
        for (byte value : digest.digest()) {
            actual.append(String.format(
                Locale.US, "%02x", value & 0xff
            ));
        }

        if (!EXPECTED_SHA256.equals(actual.toString())) {
            throw new SecurityException(
                "Model SHA-256 verification failed."
            );
        }

        if (archive.length() != ARCHIVE_BYTES) {
            throw new IllegalStateException("ZIP file size गलत है।");
        }
    }

    private static void extract(
        File archive,
        File extraction,
        ProgressListener listener
    ) throws Exception {

        notifyStage(listener, "Verified model extract हो रहा है...");

        if (!extraction.mkdirs()) {
            throw new IllegalStateException(
                "Temporary extraction folder नहीं बना।"
            );
        }

        String rootPath = extraction.getCanonicalPath()
            + File.separator;

        long totalBytes = 0;
        int fileCount = 0;

        try (
            ZipInputStream zip = new ZipInputStream(
                new BufferedInputStream(new FileInputStream(archive))
            )
        ) {
            ZipEntry entry;

            while ((entry = zip.getNextEntry()) != null) {
                File output = new File(extraction, entry.getName());
                String canonical = output.getCanonicalPath();

                if (!canonical.startsWith(rootPath)) {
                    throw new SecurityException(
                        "Unsafe ZIP entry rejected."
                    );
                }

                if (entry.isDirectory()) {
                    if (!output.isDirectory() && !output.mkdirs()) {
                        throw new IllegalStateException(
                            "Model directory नहीं बना।"
                        );
                    }
                } else {
                    File parent = output.getParentFile();

                    if (parent == null
                        || (!parent.isDirectory() && !parent.mkdirs())) {
                        throw new IllegalStateException(
                            "Model parent directory नहीं बनी।"
                        );
                    }

                    try (
                        BufferedOutputStream out =
                            new BufferedOutputStream(
                                new FileOutputStream(output)
                            )
                    ) {
                        byte[] buffer = new byte[16384];
                        int count;

                        while ((count = zip.read(buffer)) != -1) {
                            totalBytes += count;

                            if (totalBytes > MODEL_BYTES) {
                                throw new IllegalStateException(
                                    "Extracted model size limit पार हुई।"
                                );
                            }

                            out.write(buffer, 0, count);
                        }
                    }

                    fileCount++;
                }

                zip.closeEntry();
            }
        }

        if (fileCount != 20 || totalBytes != MODEL_BYTES) {
            throw new IllegalStateException(
                "Model archive contents unexpected. Files="
                    + fileCount + ", bytes=" + totalBytes
            );
        }
    }

    private static boolean isModelReadyAt(File model) {
        return validFile(model, "am/final.mdl")
            && validFile(model, "graph/Gr.fst")
            && validFile(model, "graph/HCLr.fst")
            && validFile(model, "conf/model.conf")
            && validFile(model, "conf/mfcc.conf");
    }

    private static long directoryBytes(File directory) {
        File[] files = directory.listFiles();
        if (files == null) return 0;

        long total = 0;
        for (File file : files) {
            total += file.isDirectory()
                ? directoryBytes(file)
                : file.length();
        }
        return total;
    }

    private static void notifyStage(
        ProgressListener listener,
        String message
    ) {
        if (listener != null) listener.onStage(message);
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;

        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }

        file.delete();
    }
}
