package org.pocketworkstation.pckeyboard;

import lu.knaff.alain.son_of_hacker.R;

import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.app.AlertDialog;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.activity.ComponentActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ExportSettingsActivity extends ComponentActivity {
    private ActivityResultLauncher<String> exportLauncher;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        exportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"),
            uri -> {
                if (uri != null) {
                    new Thread(() -> {
                            try {
                                lockedWriteZipToUri(uri);
                                runOnUiThread(this::finish);
                            } catch (Exception t) {
                                showError();
                            }
                    }).start();
                } else
                    finish();
            }
        );
        if (savedInstanceState == null) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.backup_export_notice_title)
                    .setMessage(R.string.backup_export_notice_message)
                    .setPositiveButton(R.string.backup_export_action,
                            (dialog, which) -> exportLauncher.launch("hk-settings.zip"))
                    .setNegativeButton(android.R.string.cancel, (dialog, which) -> finish())
                    .setOnCancelListener(dialog -> finish())
                    .show();
        }
    }

    private void showError() {
        runOnUiThread(()-> {
                if (isFinishing() || isDestroyed()) return;
                new AlertDialog.Builder(this)
                    .setTitle(R.string.backup_export_error_title)
                    .setMessage(R.string.backup_operation_failed)
                    .setPositiveButton(R.string.ok, (d, w) -> {
                            d.dismiss();
                            finish();
                    })
                    .show();

            });
    }

    private void lockedWriteZipToUri(Uri uri) throws IOException {
        // commit any pending shared preferences write
        var prefs = PreferenceManager.getDefaultSharedPreferences(this);

        boolean saved = prefs.edit().commit();
        if (!saved) {
            throw new IOException("Could not flush SharedPreferences to disk");
        }
        // lock both databases to before write
        synchronized(AutoDictionary.dbLock) {
            synchronized(UserBigramDictionary.dbLock) {
                writeZipToUri(uri);
            }
        }
    }

    private void writeZipToUri(Uri uri) throws IOException {

        OutputStream output = getContentResolver().openOutputStream(uri);
        if (output == null) {
            throw new IOException("Could not open output stream");
        }

        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            File dataDir = new File(getApplicationInfo().dataDir);

            addDirectoryToZip(dataDir, new File(dataDir, "shared_prefs"), zip);
            addDirectoryToZip(dataDir, new File(dataDir, "databases"), zip);
        }
    }

    private void addDirectoryToZip(File root,
                                   File directory,
                                   ZipOutputStream zip)
        throws IOException
    {
        File[] files = directory.listFiles();
        if (files == null) return;
        byte[] buffer = new byte[8192];

        for (File file : files) {
            String name = file.getName();
            boolean include = directory.getName().equals("shared_prefs")
                    ? name.equals(getPackageName() + "_preferences.xml")
                    : name.matches("(?:auto_dict|userbigram_dict)\\.db(?:-wal|-shm|-journal)?");
            if (file.isFile() && include) {
                String entryName = root.toURI()
                    .relativize(file.toURI())
                    .getPath();

                zip.putNextEntry(new ZipEntry(entryName));

                try (FileInputStream input = new FileInputStream(file)) {
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        zip.write(buffer, 0, count);
                    }
                }

                zip.closeEntry();
            }
        }
    }
}
