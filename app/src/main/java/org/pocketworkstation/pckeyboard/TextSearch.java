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

    static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT);
    }

    static boolean matches(String text, String query) {
        return text != null && matchesNormalized(normalize(text), normalize(query(query)));
    }

    static boolean matchesNormalized(String normalizedText, String normalizedQuery) {
        return normalizedQuery.isEmpty() || normalizedText.contains(normalizedQuery);
    }
}
