package com.zodi0x.openlara;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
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
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class GameFiles {
    static final String FOLDER_NAME = "OpenLara";
    static final String PREFS_NAME = "openlara_setup";
    static final String KEY_SETUP_DONE = "setup_done";
    static final String KEY_SELECTED_CONTENT_DIR = "selected_content_dir";
    static final String KEY_SELECTED_LEVEL = "selected_level";
    static final String KEY_SELECTED_EASY_START = "selected_easy_start";
    static final String ACTION_OPEN_SETUP = "com.zodi0x.openlara.ACTION_OPEN_SETUP";

    static final String EXTRA_CONTENT_DIR = "content_dir";
    static final String EXTRA_LEVEL_FILE = "level_file";
    static final String EXTRA_USE_EASY_START = "use_easy_start";

    static final String[] GAME_SUBFOLDERS = { "TR1", "TR2", "TR3", "TR4" };

    private static final java.util.Set<String> RESERVED_DIRS = new java.util.HashSet<>(
            java.util.Arrays.asList("data", "psxdata", "cuts", "level", "audio", "video", "fmv",
                    "save", "saves", "cache", "pix", "android"));

    private GameFiles() {}

    static File getGameDir() {
        return new File(Environment.getExternalStorageDirectory(), FOLDER_NAME);
    }

    static String getGameDirPath() {
        return getGameDir().getAbsolutePath();
    }

    static String withTrailingSlash(String path) {
        if (path == null || path.isEmpty()) return "";
        return path.endsWith("/") ? path : path + "/";
    }

    static String getGameDirPathWithSlash() {
        return withTrailingSlash(getGameDirPath());
    }

    static boolean isInsideGameDir(File dir) {
        if (dir == null) return false;
        try {
            String rootCanonical = getGameDir().getCanonicalPath();
            String dirCanonical = dir.getCanonicalPath();
            return dirCanonical.equals(rootCanonical)
                    || dirCanonical.startsWith(rootCanonical + File.separator);
        } catch (IOException e) {
            return false;
        }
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
        for (String sub : GAME_SUBFOLDERS) {
            File f = new File(dir, sub);
            if (!f.exists() && !f.mkdirs()) {
                ok = false;
            }
        }
        return ok;
    }

    static final class GameEntry {
        final String title;
        final String detail;
        final String contentDir;
        final String folderLabel;
        final String levelFile;
        final boolean useEasyStart;
        final boolean hasAudio;
        final boolean hasVideo;

        GameEntry(
                String title,
                String detail,
                String contentDir,
                String folderLabel,
                String levelFile,
                boolean useEasyStart,
                boolean hasAudio,
                boolean hasVideo
        ) {
            this.title = title;
            this.detail = detail;
            this.contentDir = contentDir;
            this.folderLabel = folderLabel;
            this.levelFile = levelFile;
            this.useEasyStart = useEasyStart;
            this.hasAudio = hasAudio;
            this.hasVideo = hasVideo;
        }

        String getContentDirWithSlash() {
            return withTrailingSlash(contentDir);
        }

        boolean sameAs(GameEntry other) {
            return other != null
                    && contentDir.equals(other.contentDir)
                    && levelFile.equals(other.levelFile)
                    && useEasyStart == other.useEasyStart;
        }
    }

    static final class ScanResult {
        final boolean dirExists;
        final List<GameEntry> games = new ArrayList<>();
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
            return !games.isEmpty();
        }
    }

    private static boolean hasFile(File base, String relPath) {
        File f = new File(base, relPath);
        return f.isFile() && f.length() > 0;
    }

    private static String firstExisting(File base, String... candidates) {
        for (String rel : candidates) {
            if (hasFile(base, rel)) {
                return rel;
            }
        }
        return null;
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
     * Scans root (/storage/emulated/0/OpenLara) as well as immediate per-game
     * subfolders (e.g., TR1/, TR2/, TR3/, TR4/) so games never collide.
     */
    static ScanResult scan(File root) {
        if (!root.isDirectory()) {
            return new ScanResult(false, false, false, 0);
        }

        boolean rootHasAudio = hasNonEmptyDir(root, "audio") || hasNonEmptyDir(root, "AUDIO");
        boolean rootHasVideo = hasNonEmptyDir(root, "video") || hasNonEmptyDir(root, "VIDEO")
                || hasNonEmptyDir(root, "FMV") || hasNonEmptyDir(root, "fmv");
        int files = countFiles(root, 0);

        ScanResult result = new ScanResult(true, rootHasAudio, rootHasVideo, files);

        // Scan root directory first for backwards compatibility.
        scanDirectory(result, root, "");

        // Scan immediate subdirectories (e.g., TR1/, TR2/, TR3/, TR4/, or custom names).
        File[] children = root.listFiles();
        if (children != null) {
            java.util.Arrays.sort(children, new java.util.Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            for (File child : children) {
                if (!child.isDirectory()) continue;
                String name = child.getName();
                if (name.startsWith(".") || RESERVED_DIRS.contains(name.toLowerCase(java.util.Locale.ROOT))) {
                    continue;
                }
                scanDirectory(result, child, name + "/");
            }
        }

        return result;
    }

    private static void scanDirectory(ScanResult result, File base, String folderLabel) {
        String contentDir = base.getAbsolutePath();
        boolean hasAudio = hasNonEmptyDir(base, "audio") || hasNonEmptyDir(base, "AUDIO");
        boolean hasVideo = hasNonEmptyDir(base, "video") || hasNonEmptyDir(base, "VIDEO")
                || hasNonEmptyDir(base, "FMV") || hasNonEmptyDir(base, "fmv");

        // Easy-start PC / PSX / Saturn layouts
        addIfFound(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider I (PC)", true,
                new String[] { "DATA/TITLE.PHD", "TITLE.PHD" },
                new String[] { "DATA/GYM.PHD", "GYM.PHD" });
        addIfFound(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider I (PSX)", true,
                new String[] { "PSXDATA/TITLE.PSX" },
                new String[] { "PSXDATA/GYM.PSX" });
        addIfFound(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider I (Saturn)", true,
                new String[] { "DATA/TITLE.SAT" },
                new String[] { "DATA/GYM.SAT" });
        addIfFound(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider II (PC)", true,
                new String[] { "DATA/TITLE.TR2", "data/TITLE.TR2", "title.TR2", "TITLE.TR2" },
                new String[] { "data/ASSAULT.TR2", "DATA/ASSAULT.TR2", "assault.TR2" });
        addIfFound(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider II (PSX)", true,
                new String[] { "DATA/TITLE.PSX" },
                new String[] { "DATA/ASSAULT.PSX" });
        addIfFound(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider III (PC)", true,
                new String[] { "data/TITLE.TR2", "DATA/TITLE.TR2" },
                new String[] { "data/JUNGLE.TR2", "DATA/JUNGLE.TR2" });
        addIfFound(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider III (PSX)", true,
                new String[] { "DATA/TITLE.PSX" },
                new String[] { "DATA/JUNGLE.PSX" });
        addIfFound(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider IV (PC)", true,
                new String[] { "DATA/title.tr4", "data/title.tr4", "DATA/TITLE.TR4", "data/TITLE.TR4" },
                new String[] { "data/angkor1.tr4", "DATA/angkor1.tr4" });

        // Standard OpenLara level/ layout
        addDirect(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider I (PSX)", "level/1/TITLE.PSX", false);
        addDirect(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider I (PC)", "level/1/TITLE.PHD", false);
        addDirect(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider I (Saturn)", "level/1/TITLE.SAT", false);
        addDirect(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider II (PC)", "level/2/TITLE.TR2", false);
        addDirect(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider II (PSX)", "level/2/TITLE.PSX", false);
        addDirect(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider III (PC)", "level/3/TITLE.TR2", false);
        addDirect(result, base, contentDir, folderLabel, hasAudio, hasVideo, "Tomb Raider III (PSX)", "level/3/TITLE.PSX", false);
    }

    private static void addIfFound(
            ScanResult result,
            File base,
            String contentDir,
            String folderLabel,
            boolean hasAudio,
            boolean hasVideo,
            String title,
            boolean useEasyStart,
            String[] titleCandidates,
            String[] probeCandidates
    ) {
        String probe = firstExisting(base, probeCandidates);
        if (probe == null) return;
        String titleFile = firstExisting(base, titleCandidates);
        if (titleFile == null) return;
        // Avoid adding duplicate identical entries inside the same directory.
        for (GameEntry existing : result.games) {
            if (existing.contentDir.equals(contentDir)
                    && existing.levelFile.equals(titleFile)
                    && existing.useEasyStart == useEasyStart) {
                return;
            }
        }
        result.games.add(new GameEntry(title, folderLabel + titleFile, contentDir, folderLabel, titleFile, useEasyStart, hasAudio, hasVideo));
    }

    private static void addDirect(
            ScanResult result,
            File base,
            String contentDir,
            String folderLabel,
            boolean hasAudio,
            boolean hasVideo,
            String title,
            String relPath,
            boolean useEasyStart
    ) {
        if (hasFile(base, relPath)) {
            result.games.add(new GameEntry(title, folderLabel + relPath, contentDir, folderLabel, relPath, useEasyStart, hasAudio, hasVideo));
        }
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

    static void setSelectedGame(Context context, GameEntry entry) {
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        if (entry != null) {
            editor.putString(KEY_SELECTED_CONTENT_DIR, entry.contentDir);
            editor.putString(KEY_SELECTED_LEVEL, entry.levelFile);
            editor.putBoolean(KEY_SELECTED_EASY_START, entry.useEasyStart);
        } else {
            editor.remove(KEY_SELECTED_CONTENT_DIR);
            editor.remove(KEY_SELECTED_LEVEL);
            editor.remove(KEY_SELECTED_EASY_START);
        }
        editor.apply();
    }

    static GameEntry getSelectedGame(Context context, ScanResult scan) {
        if (scan == null || !scan.hasAnyGame()) return null;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String savedDir = prefs.getString(KEY_SELECTED_CONTENT_DIR, null);
        String savedLevel = prefs.getString(KEY_SELECTED_LEVEL, null);
        boolean savedEasy = prefs.getBoolean(KEY_SELECTED_EASY_START, true);
        if (savedLevel != null) {
            if (savedDir != null) {
                for (GameEntry entry : scan.games) {
                    if (entry.contentDir.equals(savedDir)
                            && entry.levelFile.equals(savedLevel)
                            && entry.useEasyStart == savedEasy) {
                        return entry;
                    }
                }
            }
            for (GameEntry entry : scan.games) {
                if (entry.levelFile.equals(savedLevel) && entry.useEasyStart == savedEasy) {
                    return entry;
                }
            }
        }
        return scan.games.get(0);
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

    /**
     * Extracts a ZIP archive into destDir with path-traversal (zip-slip) protection.
     */
    static int extractZip(Context context, Uri zipUri, File destDir, ImportProgress progress) throws IOException {
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw new IOException("Cannot create directory: " + destDir.getAbsolutePath());
        }
        String destCanonical = destDir.getCanonicalPath() + File.separator;
        ContentResolver resolver = context.getContentResolver();
        int count = 0;

        try (InputStream raw = resolver.openInputStream(zipUri);
             ZipInputStream zis = raw != null ? new ZipInputStream(raw) : null) {
            if (zis == null) {
                throw new IOException("Unable to open ZIP archive");
            }
            byte[] buf = new byte[64 * 1024];
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (name == null || name.isEmpty()) {
                    zis.closeEntry();
                    continue;
                }
                File target = new File(destDir, name);
                String targetCanonical = target.getCanonicalPath();
                if (!targetCanonical.startsWith(destCanonical) && !targetCanonical.equals(destDir.getCanonicalPath())) {
                    throw new IOException("Blocked unsafe ZIP entry: " + name);
                }

                if (entry.isDirectory()) {
                    if (!target.exists() && !target.mkdirs()) {
                        throw new IOException("Cannot create directory: " + target.getAbsolutePath());
                    }
                } else {
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("Cannot create directory: " + parent.getAbsolutePath());
                    }
                    try (OutputStream out = new FileOutputStream(target)) {
                        int n;
                        while ((n = zis.read(buf)) != -1) {
                            out.write(buf, 0, n);
                        }
                    }
                    count++;
                    if (progress != null) {
                        progress.onProgress(count, target.getName());
                    }
                }
                zis.closeEntry();
            }
        }
        return count;
    }
}
