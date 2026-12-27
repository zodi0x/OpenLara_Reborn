package com.zodi0x.openlara;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SetupActivity extends Activity {
    private static final int REQ_LEGACY_STORAGE = 1001;
    private static final int REQ_IMPORT_FOLDER = 1002;
    private static final int REQ_IMPORT_ZIP = 1003;

    private TextView badgePermission;
    private TextView badgeFolder;
    private TextView badgeFiles;
    private TextView txtGamePath;
    private TextView txtScanSummary;
    private LinearLayout gamePickerList;
    private TextView txtImportStatus;
    private Button btnGrantPermission;
    private Button btnCreateFolder;
    private Button btnCreateSubfolders;
    private Button btnCopyPath;
    private Button btnImportFolder;
    private Button btnImportZip;
    private Button btnRescan;
    private Button btnStartGame;

    private ExecutorService executor;
    private volatile boolean importing = false;
    private GameFiles.GameEntry selectedGame;
    private File pendingImportDir;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        boolean forceSetup = GameFiles.ACTION_OPEN_SETUP.equals(getIntent().getAction());

        // Skip setup screen after first successful setup unless opened via the "Game Files" shortcut.
        if (!forceSetup && GameFiles.isSetupDone(this) && GameFiles.hasStoragePermission(this)) {
            GameFiles.ScanResult quickScan = GameFiles.scan(GameFiles.getGameDir());
            if (quickScan.hasAnyGame()) {
                launchGame(GameFiles.getSelectedGame(this, quickScan));
                return;
            }
        }

        setContentView(R.layout.activity_setup);

        badgePermission = findViewById(R.id.badgePermission);
        badgeFolder = findViewById(R.id.badgeFolder);
        badgeFiles = findViewById(R.id.badgeFiles);
        txtGamePath = findViewById(R.id.txtGamePath);
        txtScanSummary = findViewById(R.id.txtScanSummary);
        gamePickerList = findViewById(R.id.gamePickerList);
        txtImportStatus = findViewById(R.id.txtImportStatus);
        btnGrantPermission = findViewById(R.id.btnGrantPermission);
        btnCreateFolder = findViewById(R.id.btnCreateFolder);
        btnCreateSubfolders = findViewById(R.id.btnCreateSubfolders);
        btnCopyPath = findViewById(R.id.btnCopyPath);
        btnImportFolder = findViewById(R.id.btnImportFolder);
        btnImportZip = findViewById(R.id.btnImportZip);
        btnRescan = findViewById(R.id.btnRescan);
        btnStartGame = findViewById(R.id.btnStartGame);

        txtGamePath.setText(GameFiles.getGameDirPath());

        btnGrantPermission.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestStoragePermission();
            }
        });

        btnCreateFolder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!GameFiles.hasStoragePermission(SetupActivity.this)) {
                    Toast.makeText(SetupActivity.this, "Grant storage access first", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (GameFiles.ensureGameDir()) {
                    Toast.makeText(SetupActivity.this, "Folder ready: " + GameFiles.getGameDirPath(), Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(SetupActivity.this, "Could not create OpenLara folder", Toast.LENGTH_LONG).show();
                }
                refreshState();
            }
        });

        btnCreateSubfolders.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!GameFiles.hasStoragePermission(SetupActivity.this)) {
                    Toast.makeText(SetupActivity.this, "Grant storage access first", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (GameFiles.createStandardSubfolders()) {
                    Toast.makeText(SetupActivity.this, "Created TR1, TR2, TR3, TR4 folders", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(SetupActivity.this, "Could not create all subfolders", Toast.LENGTH_LONG).show();
                }
                refreshState();
            }
        });

        btnCopyPath.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("OpenLara folder", GameFiles.getGameDirPath()));
                    Toast.makeText(SetupActivity.this, "Copied: " + GameFiles.getGameDirPath(), Toast.LENGTH_SHORT).show();
                }
            }
        });

        btnImportFolder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!GameFiles.hasStoragePermission(SetupActivity.this)) {
                    Toast.makeText(SetupActivity.this, "Grant storage access first", Toast.LENGTH_SHORT).show();
                    return;
                }
                showImportDestinationDialog(false);
            }
        });

        btnImportZip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!GameFiles.hasStoragePermission(SetupActivity.this)) {
                    Toast.makeText(SetupActivity.this, "Grant storage access first", Toast.LENGTH_SHORT).show();
                    return;
                }
                showImportDestinationDialog(true);
            }
        });

        btnRescan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refreshState();
            }
        });

        btnStartGame.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!GameFiles.hasStoragePermission(SetupActivity.this)) {
                    refreshState();
                    return;
                }
                GameFiles.ScanResult scan = GameFiles.scan(GameFiles.getGameDir());
                if (!scan.hasAnyGame()) {
                    Toast.makeText(SetupActivity.this, "No valid game files found yet", Toast.LENGTH_SHORT).show();
                    refreshState();
                    return;
                }
                GameFiles.GameEntry entry = selectedGame != null ? selectedGame : GameFiles.getSelectedGame(SetupActivity.this, scan);
                GameFiles.setSelectedGame(SetupActivity.this, entry);
                GameFiles.setSetupDone(SetupActivity.this, true);
                launchGame(entry);
            }
        });

        refreshState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (badgePermission != null && !importing) {
            refreshState();
        }
    }

    @Override
    protected void onDestroy() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        super.onDestroy();
    }

    private void requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception e) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                } catch (Exception ex) {
                    Toast.makeText(this, "Open system Settings > Apps > OpenLara Reborn > Files access", Toast.LENGTH_LONG).show();
                }
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestPermissions(
                    new String[] {
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                    },
                    REQ_LEGACY_STORAGE
            );
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LEGACY_STORAGE) {
            refreshState();
        }
    }

    private void showImportDestinationDialog(final boolean isZip) {
        final String[] options = new String[GameFiles.GAME_SUBFOLDERS.length + 1];
        options[0] = GameFiles.FOLDER_NAME + "/ (root)";
        for (int i = 0; i < GameFiles.GAME_SUBFOLDERS.length; i++) {
            options[i + 1] = GameFiles.FOLDER_NAME + "/" + GameFiles.GAME_SUBFOLDERS[i] + "/";
        }

        new AlertDialog.Builder(this)
                .setTitle(isZip ? "Extract ZIP into…" : "Copy folder into…")
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        File root = GameFiles.getGameDir();
                        pendingImportDir = (which == 0) ? root : new File(root, GameFiles.GAME_SUBFOLDERS[which - 1]);
                        if (isZip) {
                            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            intent.addCategory(Intent.CATEGORY_OPENABLE);
                            intent.setType("application/zip");
                            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                                    "application/zip",
                                    "application/x-zip-compressed"
                            });
                            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            try {
                                startActivityForResult(intent, REQ_IMPORT_ZIP);
                            } catch (Exception e) {
                                Toast.makeText(SetupActivity.this, "No file picker available on this device", Toast.LENGTH_LONG).show();
                            }
                        } else {
                            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            try {
                                startActivityForResult(intent, REQ_IMPORT_FOLDER);
                            } catch (Exception e) {
                                Toast.makeText(SetupActivity.this, "No folder picker available on this device", Toast.LENGTH_LONG).show();
                            }
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            File targetDir = pendingImportDir != null ? pendingImportDir : GameFiles.getGameDir();
            pendingImportDir = null;
            if (requestCode == REQ_IMPORT_FOLDER) {
                startFolderImport(data.getData(), targetDir);
            } else if (requestCode == REQ_IMPORT_ZIP) {
                startZipImport(data.getData(), targetDir);
            }
        }
    }

    private void startZipImport(final Uri zipUri, final File targetDir) {
        if (importing) return;
        importing = true;
        setImportControlsEnabled(false);
        txtImportStatus.setVisibility(View.VISIBLE);
        txtImportStatus.setText("Extracting ZIP to " + targetDir.getAbsolutePath() + "…");

        if (executor == null) {
            executor = Executors.newSingleThreadExecutor();
        }
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final int total = GameFiles.extractZip(
                            SetupActivity.this,
                            zipUri,
                            targetDir,
                            new GameFiles.ImportProgress() {
                                @Override
                                public void onProgress(final int copiedFiles, final String currentFile) {
                                    runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (txtImportStatus != null) {
                                                txtImportStatus.setText("Extracted " + copiedFiles + " file(s): " + currentFile);
                                            }
                                        }
                                    });
                                }
                            }
                    );
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            importing = false;
                            setImportControlsEnabled(true);
                            txtImportStatus.setText("ZIP import complete (" + total + " file(s) extracted to " + targetDir.getName() + "/).");
                            refreshState();
                        }
                    });
                } catch (final IOException | SecurityException e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            importing = false;
                            setImportControlsEnabled(true);
                            txtImportStatus.setText("ZIP import failed: " + e.getMessage());
                            refreshState();
                        }
                    });
                }
            }
        });
    }

    private void startFolderImport(final Uri treeUri, final File targetDir) {
        if (importing) return;
        importing = true;
        setImportControlsEnabled(false);
        txtImportStatus.setVisibility(View.VISIBLE);
        txtImportStatus.setText("Copying files to " + targetDir.getAbsolutePath() + "…");

        if (executor == null) {
            executor = Executors.newSingleThreadExecutor();
        }
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final int total = GameFiles.copyTree(
                            SetupActivity.this,
                            treeUri,
                            targetDir,
                            new GameFiles.ImportProgress() {
                                @Override
                                public void onProgress(final int copiedFiles, final String currentFile) {
                                    runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (txtImportStatus != null) {
                                                txtImportStatus.setText("Copied " + copiedFiles + " file(s): " + currentFile);
                                            }
                                        }
                                    });
                                }
                            }
                    );
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            importing = false;
                            setImportControlsEnabled(true);
                            txtImportStatus.setText("Import complete (" + total + " file(s) copied to " + targetDir.getName() + "/).");
                            refreshState();
                        }
                    });
                } catch (final IOException | SecurityException e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            importing = false;
                            setImportControlsEnabled(true);
                            txtImportStatus.setText("Import failed: " + e.getMessage());
                            refreshState();
                        }
                    });
                }
            }
        });
    }

    private void setImportControlsEnabled(boolean enabled) {
        btnImportFolder.setEnabled(enabled);
        btnImportZip.setEnabled(enabled);
        btnCreateFolder.setEnabled(enabled);
        btnCreateSubfolders.setEnabled(enabled);
        btnRescan.setEnabled(enabled);
        if (!enabled) {
            btnStartGame.setEnabled(false);
        }
    }

    private void setBadge(TextView badge, boolean ok, int okTextRes, int warnTextRes) {
        badge.setText(ok ? okTextRes : warnTextRes);
        badge.setBackgroundResource(ok ? R.drawable.bg_badge_ok : R.drawable.bg_badge_warn);
        badge.setTextColor(getResources().getColor(ok ? R.color.status_ok_text : R.color.status_warn_text));
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    private void renderGamePicker(final List<GameFiles.GameEntry> games) {
        gamePickerList.removeAllViews();
        if (games.isEmpty()) {
            gamePickerList.setVisibility(View.GONE);
            btnStartGame.setText(R.string.btn_start_game);
            return;
        }

        gamePickerList.setVisibility(View.VISIBLE);
        for (int i = 0; i < games.size(); i++) {
            final GameFiles.GameEntry entry = games.get(i);
            final boolean isSelected = entry.sameAs(selectedGame);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackgroundResource(isSelected ? R.drawable.bg_game_item_selected : R.drawable.bg_path_box);
            row.setClickable(true);
            row.setFocusable(true);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = (i == 0) ? 0 : dp(8);
            row.setLayoutParams(lp);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView title = new TextView(this);
            title.setText(entry.title);
            title.setTextColor(getResources().getColor(R.color.text_primary));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            textCol.addView(title);

            StringBuilder detailText = new StringBuilder(entry.detail);
            if (entry.hasAudio) detailText.append(" • audio/ ✓");
            if (entry.hasVideo) detailText.append(" • video/ ✓");

            TextView detail = new TextView(this);
            detail.setText(detailText.toString());
            detail.setTextColor(getResources().getColor(R.color.text_secondary));
            detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            detail.setTypeface(android.graphics.Typeface.MONOSPACE);
            textCol.addView(detail);

            TextView status = new TextView(this);
            status.setText(isSelected ? "Selected" : "Select");
            status.setTextColor(getResources().getColor(isSelected ? R.color.accent_amber : R.color.text_secondary));
            status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            status.setTypeface(null, isSelected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            status.setPadding(dp(8), 0, 0, 0);

            row.addView(textCol);
            row.addView(status);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedGame = entry;
                    GameFiles.setSelectedGame(SetupActivity.this, entry);
                    renderGamePicker(games);
                }
            });

            gamePickerList.addView(row);
        }

        if (selectedGame != null) {
            btnStartGame.setText("Play " + selectedGame.title);
        } else {
            btnStartGame.setText(R.string.btn_start_game);
        }
    }

    private void refreshState() {
        boolean hasPerm = GameFiles.hasStoragePermission(this);
        setBadge(badgePermission, hasPerm, R.string.badge_granted, R.string.badge_required);
        btnGrantPermission.setVisibility(hasPerm ? View.GONE : View.VISIBLE);

        // Automatically create /storage/emulated/0/OpenLara once storage access is granted.
        if (hasPerm) {
            GameFiles.ensureGameDir();
        }

        File gameDir = GameFiles.getGameDir();
        GameFiles.ScanResult scan = hasPerm ? GameFiles.scan(gameDir) : new GameFiles.ScanResult(false, false, false, 0);

        setBadge(badgeFolder, hasPerm && scan.dirExists, R.string.badge_ready, R.string.badge_missing);
        btnCreateFolder.setEnabled(hasPerm && !importing);
        btnCreateSubfolders.setEnabled(hasPerm && !importing);
        btnImportFolder.setEnabled(hasPerm && !importing);
        btnImportZip.setEnabled(hasPerm && !importing);

        if (!hasPerm) {
            setBadge(badgeFiles, false, R.string.badge_found, R.string.badge_required);
            txtScanSummary.setText("Grant storage access in Step 1 so OpenLara Reborn can create and scan /storage/emulated/0/OpenLara.");
            gamePickerList.setVisibility(View.GONE);
            btnStartGame.setText(R.string.btn_start_game);
            btnStartGame.setEnabled(false);
            return;
        }

        setBadge(badgeFiles, scan.hasAnyGame(), R.string.badge_found, R.string.badge_not_found);

        StringBuilder sb = new StringBuilder();
        if (scan.hasAnyGame()) {
            selectedGame = GameFiles.getSelectedGame(this, scan);
            if (scan.games.size() > 1) {
                sb.append("Found ").append(scan.games.size()).append(" games. Tap one to launch:");
            } else {
                sb.append("Ready to launch:");
            }
            renderGamePicker(scan.games);
        } else if (scan.fileCount > 0) {
            selectedGame = null;
            gamePickerList.setVisibility(View.GONE);
            btnStartGame.setText(R.string.btn_start_game);
            sb.append("Found ").append(scan.fileCount)
              .append(" file(s) in OpenLara/, but no supported level entry file was matched.\n\n")
              .append("Check that filenames and folder names match one of the supported layouts below.");
        } else {
            selectedGame = null;
            gamePickerList.setVisibility(View.GONE);
            btnStartGame.setText(R.string.btn_start_game);
            sb.append("The OpenLara folder is empty.\n\n")
              .append("Put each game in its own subfolder (e.g., TR1/, TR2/, TR3/, TR4/) inside:\n")
              .append(GameFiles.getGameDirPath())
              .append("\nor use \"Import Folder…\" / \"Import ZIP Archive…\" above, then press Rescan.");
        }
        txtScanSummary.setText(sb.toString().trim());
        btnStartGame.setEnabled(scan.hasAnyGame() && !importing);
    }

    private void launchGame(GameFiles.GameEntry entry) {
        Intent intent = new Intent(this, MainActivity.class);
        if (entry != null) {
            intent.putExtra(GameFiles.EXTRA_CONTENT_DIR, entry.contentDir);
            intent.putExtra(GameFiles.EXTRA_LEVEL_FILE, entry.levelFile);
            intent.putExtra(GameFiles.EXTRA_USE_EASY_START, entry.useEasyStart);
        }
        startActivity(intent);
        finish();
    }
}
