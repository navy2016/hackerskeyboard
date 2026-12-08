package org.pocketworkstation.pckeyboard;

import java.util.Locale;

final class TextSearch {
    static String query(String query) {
        if (query == null) return "";
        query = query.trim();
        if (query.length() <= 256) return query;
        int end = Character.isHighSurrogate(query.charAt(255)) ? 255 : 256;
        return query.substring(0, end);
    }

    static boolean matches(String text, String query) {
        String normalized = query(query);
        return text != null && (normalized.isEmpty()
                || text.toLowerCase(Locale.ROOT).contains(normalized.toLowerCase(Locale.ROOT)));
    }
}
