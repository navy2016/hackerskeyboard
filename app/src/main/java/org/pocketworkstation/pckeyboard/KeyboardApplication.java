package org.pocketworkstation.pckeyboard;

import android.app.Application;
import android.util.Log;

import java.io.File;
import java.io.IOException;

public class KeyboardApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        try {
            SettingsBackup.restoreOnStartup(this);
        } catch (IOException | RuntimeException e) {
            Log.e("PCKeyboard", "Settings restore failed", e);
            File pending = new File(getNoBackupFilesDir(), "settings-restore/pending");
            if (new File(pending, "journal").exists()
                    && !new File(pending, "applied").exists()) {
                throw new IllegalStateException("Settings rollback must finish before opening databases", e);
            }
        }
    }
}
