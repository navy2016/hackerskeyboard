package org.pocketworkstation.pckeyboard;

import lu.knaff.alain.son_of_hacker.R;

import android.app.AlertDialog;
import android.os.Bundle;
import android.util.Log;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import java.io.File;
import java.io.IOException;

public class ImportSettingsActivity extends ComponentActivity {
    private File stagedBackup;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityResultLauncher<String[]> launcher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), uri -> {
                    if (uri == null) {
                        finish();
                        return;
                    }
                    new Thread(() -> {
                        try {
                            File staged = SettingsBackup.prepare(this, uri);
                            runOnUiThread(() -> confirmRestore(staged));
                        } catch (Exception e) {
                            Log.w("PCKeyboard", "Backup validation failed", e);
                            showError();
                        }
                    }, "validate-backup").start();
                });
        if (savedInstanceState == null) launcher.launch(new String[]{"application/zip"});
    }

    private void confirmRestore(File staged) {
        if (isFinishing() || isDestroyed()) {
            discard(staged);
            return;
        }
        stagedBackup = staged;
        new AlertDialog.Builder(this)
                .setTitle(R.string.backup_restart_title)
                .setMessage(R.string.backup_restart_message)
                .setPositiveButton(R.string.backup_restart_action, (dialog, which) -> {
                    try {
                        SettingsBackup.schedule(staged);
                        stagedBackup = null;
                        Runtime.getRuntime().exit(0);
                    } catch (IOException e) {
                        Log.w("PCKeyboard", "Could not schedule restore", e);
                        showError();
                    }
                })
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private void showError() {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            new AlertDialog.Builder(this)
                    .setTitle(R.string.backup_import_error_title)
                    .setMessage(R.string.backup_invalid_message)
                    .setPositiveButton(R.string.ok, (dialog, which) -> finish())
                    .setOnCancelListener(dialog -> finish())
                    .show();
        });
    }

    private void discard(File staged) {
        try { BackupArchive.deleteTree(staged); }
        catch (IOException e) { Log.w("PCKeyboard", "Could not clean staged backup", e); }
    }

    @Override
    protected void onDestroy() {
        if (stagedBackup != null) discard(stagedBackup);
        super.onDestroy();
    }
}
