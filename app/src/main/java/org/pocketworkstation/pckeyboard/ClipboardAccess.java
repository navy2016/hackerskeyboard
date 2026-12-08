package org.pocketworkstation.pckeyboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import lu.knaff.alain.son_of_hacker.R;

final class ClipboardAccess {
    private static ClipboardHistory history(Context context) {
        return new ClipboardHistory(new File(context.getNoBackupFilesDir(), "quick-text"),
                TextToolsPreferences.clipboardLimit(context));
    }

    static int capture(Context context, boolean automatic, boolean allowPersistence) {
        if (automatic && (!TextToolsPreferences.syncEnabled(context) || !allowPersistence)) return 0;
        try {
            ClipboardManager manager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (manager == null) return 0;
            ClipDescription description = manager.getPrimaryClipDescription();
            if (description == null) return 0;
            if (sensitive(description)) return R.string.text_tools_clipboard_sensitive;
            if (!description.hasMimeType("text/plain") && !description.hasMimeType("text/html")) return 0;
            ClipData data = manager.getPrimaryClip();
            if (data == null || data.getItemCount() == 0) return 0;
            if (sensitive(data.getDescription())) return R.string.text_tools_clipboard_sensitive;
            CharSequence text = data.getItemAt(0).getText();
            if (text == null || text.length() == 0) return 0;
            if (text.length() > QuickTextStore.MAX_TEXT_LENGTH) return R.string.text_tools_clipboard_too_long;
            if (allowPersistence && TextToolsPreferences.syncEnabled(context)) history(context).remember(text.toString());
            QuickTextStore.rememberClipboard(text.toString(), TextToolsPreferences.clipboardLimit(context));
            return 0;
        } catch (IOException | RuntimeException e) {
            return R.string.text_tools_clipboard_unavailable;
        }
    }

    static List<String> list(Context context) throws IOException {
        int limit = TextToolsPreferences.clipboardLimit(context);
        List<String> merged = new ArrayList<>(QuickTextStore.clipboard());
        for (String value : history(context).list()) if (!merged.contains(value)) merged.add(value);
        return new ArrayList<>(merged.subList(0, Math.min(limit, merged.size())));
    }

    static void delete(Context context, String value) throws IOException {
        history(context).delete(value);
        QuickTextStore.deleteClipboard(value);
    }

    static void deleteAll(Context context, Set<String> values) throws IOException {
        // Persist first: a failed write must leave the in-memory history intact.
        history(context).deleteAll(values);
        QuickTextStore.deleteClipboardAll(values);
    }

    static void clear(Context context) throws IOException {
        history(context).clear();
        QuickTextStore.clearClipboard();
    }

    static void trim(Context context) throws IOException { history(context).trimToLimit(); }

    private static boolean sensitive(ClipDescription description) {
        return description.getExtras() != null
                && description.getExtras().getBoolean("android.content.extra.IS_SENSITIVE", false);
    }
}
