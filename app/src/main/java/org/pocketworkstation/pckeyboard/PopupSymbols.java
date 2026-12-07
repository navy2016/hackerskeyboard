package org.pocketworkstation.pckeyboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class PopupSymbols {
    static final String COMMA_KEY = "pref_comma_popup_symbols";
    static final String PERIOD_KEY = "pref_period_popup_symbols";
    static final int COLUMNS = 7;
    static final int MAX_SLOTS = 14;

    static boolean isPreference(String key) {
        return COMMA_KEY.equals(key) || PERIOD_KEY.equals(key);
    }

    static List<String> parse(String value, boolean comma) {
        if (value == null) throw new IllegalArgumentException("Missing symbol sequence");
        int limit = comma ? MAX_SLOTS - 1 : MAX_SLOTS;
        if (value.length() > limit * 2) throw new IllegalArgumentException("Too many symbols");
        List<String> symbols = new ArrayList<>();
        for (int offset = 0; offset < value.length();) {
            int code = value.codePointAt(offset);
            int type = Character.getType(code);
            if (Character.isLetterOrDigit(code) || Character.isWhitespace(code)
                    || Character.isSpaceChar(code) || Character.isISOControl(code)
                    || type == Character.SURROGATE || type == Character.FORMAT
                    || type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK || type == Character.PRIVATE_USE
                    || type == Character.UNASSIGNED) {
                throw new IllegalArgumentException("Expected a standalone symbol");
            }
            symbols.add(new String(Character.toChars(code)));
            if (symbols.size() > limit) throw new IllegalArgumentException("Too many symbols");
            offset += Character.charCount(code);
        }
        return Collections.unmodifiableList(symbols);
    }

    static List<String> resolve(String configured, boolean comma, boolean chinese) {
        if (configured != null && !configured.isEmpty()) {
            try { return parse(configured, comma); }
            catch (IllegalArgumentException ignored) { }
        }
        String defaults = comma
                ? (chinese ? "，、；：？！“”‘’（）《" : ",;:?!\"'()[]<>")
                : (chinese ? "。…·？！；：、，（）【】—" : ".?!;:,()[]{}~-");
        return parse(defaults, comma);
    }

    static int rows(int slots) {
        if (slots < 0 || slots > MAX_SLOTS) throw new IllegalArgumentException("Invalid slot count");
        return (slots + COLUMNS - 1) / COLUMNS;
    }
}
