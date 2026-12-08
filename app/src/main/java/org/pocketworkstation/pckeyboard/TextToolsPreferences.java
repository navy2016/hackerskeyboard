package org.pocketworkstation.pckeyboard;

import android.content.Context;
import android.preference.PreferenceManager;

public final class TextToolsPreferences {
    public static final String SYNC = "pref_clipboard_sync";
    public static final String CLIP_LIMIT = "pref_clipboard_limit";
    public static final String PHRASE_LIMIT = "pref_phrase_limit";

    public static boolean syncEnabled(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(SYNC, false);
    }

    public static int clipboardLimit(Context context) { return limit(context, CLIP_LIMIT, 100); }
    public static int phraseLimit(Context context) { return limit(context, PHRASE_LIMIT, 50); }
    public static boolean isKey(String key) {
        return SYNC.equals(key) || CLIP_LIMIT.equals(key) || PHRASE_LIMIT.equals(key);
    }

    private static int limit(Context context, String key, int fallback) {
        try {
            int value = Integer.parseInt(PreferenceManager.getDefaultSharedPreferences(context)
                    .getString(key, String.valueOf(fallback)));
            return value >= 1 && value <= 1000 ? value : fallback;
        } catch (NumberFormatException | ClassCastException e) { return fallback; }
    }
}
