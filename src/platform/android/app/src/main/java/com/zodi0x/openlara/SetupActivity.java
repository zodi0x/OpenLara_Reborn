package com.zodi0x.openlara;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SetupActivity extends Activity {
    private static final int REQ_LEGACY_STORAGE = 1001;
    private static final int REQ_IMPORT_FOLDER = 1002;

    private TextView badgePermission;
    private TextView badgeFolder;
    private TextView badgeFiles;
    private TextView txtGamePath;
    private TextView txtScanSummary;
    private TextView txtImportStatus;
    private Button btnGrantPermission;
    private Button btnCreateFolder;
    private Button btnCreateSubfolders;
    private Button btnCopyPath;
    private Button btnImportFolder;
    private Button btnRescan;
    private Button btnStartGame;

    private ExecutorService executor;
    private volatile boolean importing = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Skip setup screen after first successful setup as long as access & files remain valid.
        if (GameFiles.isSetupDone(this)
                && GameFiles.hasStoragePermission(this)
                && GameFiles.scan(GameFiles.getGameDir()).hasAnyGame()) {
            launchGame();
            return;
        }

        setContentView(R.layout.activity_setup);

        badgePermission = findViewById(R.id.badgePermission);
        badgeFolder = findViewById(R.id.badgeFolder);
        badgeFiles = findViewById(R.id.badgeFiles);
        txtGamePath = findViewById(R.id.txtGamePath);
        txtScanSummary = findViewById(R.id.txtScanSummary);
        txtImportStatus = findViewById(R.id.txtImportStatus);
        btnGrantPermission = findViewById(R.id.btnGrantPermission);
        btnCreateFolder = findViewById(R.id.btnCreateFolder);
        btnCreateSubfolders = findViewById(R.id.btnCreateSubfolders);
        btnCopyPath = findViewById(R.id.btnCopyPath);
        btnImportFolder = findViewById(R.id.btnImportFolder);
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
                    Toast.makeText(SetupActivity.this, "Created level/1, level/2, level/3, audio, video", Toast.LENGTH_SHORT).show();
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
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivityForResult(intent, REQ_IMPORT_FOLDER);
                } catch (Exception e) {
                    Toast.makeText(SetupActivity.this, "No folder picker available on this device", Toast.LENGTH_LONG).show();
                }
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
                if (!GameFiles.scan(GameFiles.getGameDir()).hasAnyGame()) {
                    Toast.makeText(SetupActivity.this, "No valid game files found yet", Toast.LENGTH_SHORT).show();
                    refreshState();
                    return;
                }
                GameFiles.setSetupDone(SetupActivity.this, true);
                launchGame();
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

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_IMPORT_FOLDER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            startFolderImport(data.getData());
        }
    }

    private void startFolderImport(final Uri treeUri) {
        if (importing) return;
        importing = true;
        setImportControlsEnabled(false);
        txtImportStatus.setVisibility(View.VISIBLE);
        txtImportStatus.setText("Copying files to " + GameFiles.getGameDirPath() + "…");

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
                            GameFiles.getGameDir(),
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
                            txtImportStatus.setText("Import complete (" + total + " file(s) copied).");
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

        if (!hasPerm) {
            setBadge(badgeFiles, false, R.string.badge_found, R.string.badge_required);
            txtScanSummary.setText("Grant storage access in Step 1 so OpenLara Reborn can create and scan /storage/emulated/0/OpenLara.");
            btnStartGame.setEnabled(false);
            return;
        }

        setBadge(badgeFiles, scan.hasAnyGame(), R.string.badge_found, R.string.badge_not_found);

        StringBuilder sb = new StringBuilder();
        if (scan.hasAnyGame()) {
            sb.append("Ready to launch! Detected:\n");
            for (String game : scan.detectedGames) {
                sb.append("✓ ").append(game).append('\n');
            }
            if (scan.hasAudio || scan.hasVideo) {
                sb.append("\nOptional media:");
                if (scan.hasAudio) sb.append(" audio/ ✓");
                if (scan.hasVideo) sb.append(" video/ ✓");
            }
        } else if (scan.fileCount > 0) {
            sb.append("Found ").append(scan.fileCount)
              .append(" file(s) in OpenLara/, but no supported level entry file was matched.\n\n")
              .append("Check that filenames and folder names match one of the supported layouts below.");
        } else {
            sb.append("The OpenLara folder is empty.\n\n")
              .append("Paste your game files into:\n")
              .append(GameFiles.getGameDirPath())
              .append("\nor tap \"Import Folder…\" above, then press Rescan.");
        }
        txtScanSummary.setText(sb.toString().trim());
        btnStartGame.setEnabled(scan.hasAnyGame() && !importing);
    }

    private void launchGame() {
        Intent intent = new Intent(this, MainActivity.class);
        startActivity(intent);
        finish();
    }
}
