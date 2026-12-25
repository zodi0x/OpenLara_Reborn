package com.zodi0x.openlara;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

final class GameFiles {
    static final String FOLDER_NAME = "OpenLara";
    static final String PREFS_NAME = "openlara_setup";
    static final String KEY_SETUP_DONE = "setup_done";

    private GameFiles() {}

    static File getGameDir() {
        return new File(Environment.getExternalStorageDirectory(), FOLDER_NAME);
    }

    static String getGameDirPath() {
        return getGameDir().getAbsolutePath();
    }

    static String getGameDirPathWithSlash() {
        String path = getGameDirPath();
        return path.endsWith("/") ? path : path + "/";
    }

    static boolean hasStoragePermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED
                    && context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    static boolean ensureGameDir() {
        File dir = getGameDir();
        if (dir.exists()) {
            return dir.isDirectory();
        }
        return dir.mkdirs();
    }

    static boolean createStandardSubfolders() {
        File dir = getGameDir();
        boolean ok = dir.exists() || dir.mkdirs();
        String[] subdirs = { "level/1", "level/2", "level/3", "audio", "video" };
        for (String sub : subdirs) {
            File f = new File(dir, sub);
            if (!f.exists() && !f.mkdirs()) {
                ok = false;
            }
        }
        return ok;
    }

    static final class ScanResult {
        final boolean dirExists;
        final List<String> detectedGames = new ArrayList<>();
        final boolean hasAudio;
        final boolean hasVideo;
        final int fileCount;

        ScanResult(boolean dirExists, boolean hasAudio, boolean hasVideo, int fileCount) {
            this.dirExists = dirExists;
            this.hasAudio = hasAudio;
            this.hasVideo = hasVideo;
            this.fileCount = fileCount;
        }

        boolean hasAnyGame() {
            return !detectedGames.isEmpty();
        }
    }

    private static boolean hasFile(File base, String relPath) {
        File f = new File(base, relPath);
        return f.isFile() && f.length() > 0;
    }

    private static boolean hasNonEmptyDir(File base, String relPath) {
        File d = new File(base, relPath);
        if (!d.isDirectory()) return false;
        File[] children = d.listFiles();
        return children != null && children.length > 0;
    }

    private static int countFiles(File dir, int depth) {
        if (depth > 4 || !dir.isDirectory()) return 0;
        File[] children = dir.listFiles();
        if (children == null) return 0;
        int total = 0;
        for (File child : children) {
            if (child.isFile()) {
                total++;
            } else if (child.isDirectory()) {
                total += countFiles(child, depth + 1);
            }
        }
        return total;
    }

    /**
     * Checks the same entry-point files that TR::getGameVersion() and
     * TR::getGameLevelFile() in src/gameflow.h probe on startup.
     */
    static ScanResult scan(File base) {
        if (!base.isDirectory()) {
            return new ScanResult(false, false, false, 0);
        }

        boolean hasAudio = hasNonEmptyDir(base, "audio") || hasNonEmptyDir(base, "AUDIO");
        boolean hasVideo = hasNonEmptyDir(base, "video") || hasNonEmptyDir(base, "VIDEO")
                || hasNonEmptyDir(base, "FMV") || hasNonEmptyDir(base, "fmv");
        int files = countFiles(base, 0);

        ScanResult result = new ScanResult(true, hasAudio, hasVideo, files);

        // Easy-start PC / PSX / Saturn layouts
        if (hasFile(base, "DATA/GYM.PHD") || hasFile(base, "GYM.PHD")) {
            result.detectedGames.add("Tomb Raider I (PC) — DATA/GYM.PHD");
        }
        if (hasFile(base, "PSXDATA/GYM.PSX")) {
            result.detectedGames.add("Tomb Raider I (PSX) — PSXDATA/GYM.PSX");
        }
        if (hasFile(base, "DATA/GYM.SAT")) {
            result.detectedGames.add("Tomb Raider I (Saturn) — DATA/GYM.SAT");
        }
        if (hasFile(base, "data/ASSAULT.TR2") || hasFile(base, "assault.TR2")) {
            result.detectedGames.add("Tomb Raider II (PC) — data/ASSAULT.TR2");
        }
        if (hasFile(base, "DATA/ASSAULT.PSX")) {
            result.detectedGames.add("Tomb Raider II (PSX) — DATA/ASSAULT.PSX");
        }
        if (hasFile(base, "data/JUNGLE.TR2")) {
            result.detectedGames.add("Tomb Raider III (PC) — data/JUNGLE.TR2");
        }
        if (hasFile(base, "DATA/JUNGLE.PSX")) {
            result.detectedGames.add("Tomb Raider III (PSX) — DATA/JUNGLE.PSX");
        }
        if (hasFile(base, "data/angkor1.tr4")) {
            result.detectedGames.add("Tomb Raider IV (PC) — data/angkor1.tr4");
        }

        // Standard OpenLara level/ layout
        if (hasFile(base, "level/1/TITLE.PSX")) {
            result.detectedGames.add("Tomb Raider I (PSX) — level/1/TITLE.PSX");
        }
        if (hasFile(base, "level/1/TITLE.PHD")) {
            result.detectedGames.add("Tomb Raider I (PC) — level/1/TITLE.PHD");
        }
        if (hasFile(base, "level/1/TITLE.SAT")) {
            result.detectedGames.add("Tomb Raider I (Saturn) — level/1/TITLE.SAT");
        }
        if (hasFile(base, "level/2/TITLE.TR2")) {
            result.detectedGames.add("Tomb Raider II (PC) — level/2/TITLE.TR2");
        }
        if (hasFile(base, "level/2/TITLE.PSX")) {
            result.detectedGames.add("Tomb Raider II (PSX) — level/2/TITLE.PSX");
        }
        if (hasFile(base, "level/3/TITLE.TR2")) {
            result.detectedGames.add("Tomb Raider III (PC) — level/3/TITLE.TR2");
        }
        if (hasFile(base, "level/3/TITLE.PSX")) {
            result.detectedGames.add("Tomb Raider III (PSX) — level/3/TITLE.PSX");
        }

        return result;
    }

    static boolean isSetupDone(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_SETUP_DONE, false);
    }

    static void setSetupDone(Context context, boolean done) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SETUP_DONE, done)
                .apply();
    }

    interface ImportProgress {
        void onProgress(int copiedFiles, String currentFile);
    }

    /**
     * Recursively copies the contents of a SAF document tree URI into destDir.
     */
    static int copyTree(Context context, Uri treeUri, File destDir, ImportProgress progress) throws IOException {
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw new IOException("Cannot create directory: " + destDir.getAbsolutePath());
        }
        ContentResolver resolver = context.getContentResolver();
        String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
        int[] count = { 0 };
        copyChildren(resolver, treeUri, rootDocId, destDir, count, progress);
        return count[0];
    }

    private static void copyChildren(
            ContentResolver resolver,
            Uri treeUri,
            String parentDocId,
            File destDir,
            int[] count,
            ImportProgress progress
    ) throws IOException {
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };

        try (Cursor cursor = resolver.query(childrenUri, projection, null, null, null)) {
            if (cursor == null) return;
            while (cursor.moveToNext()) {
                String docId = cursor.getString(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")) continue;
                // Guard against unexpected path separators in display names
                String safeName = new File(name).getName();
                File target = new File(destDir, safeName);

                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    if (!target.exists() && !target.mkdirs()) {
                        throw new IOException("Cannot create directory: " + target.getAbsolutePath());
                    }
                    copyChildren(resolver, treeUri, docId, target, count, progress);
                } else {
                    Uri fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                    copyFile(resolver, fileUri, target);
                    count[0]++;
                    if (progress != null) {
                        progress.onProgress(count[0], safeName);
                    }
                }
            }
        }
    }

    private static void copyFile(ContentResolver resolver, Uri srcUri, File dstFile) throws IOException {
        try (InputStream in = resolver.openInputStream(srcUri);
             OutputStream out = new FileOutputStream(dstFile)) {
            if (in == null) {
                throw new IOException("Unable to open stream for " + srcUri);
            }
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
        }
    }
}
