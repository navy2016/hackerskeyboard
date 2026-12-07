package org.pocketworkstation.pckeyboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class PopupSymbols {
    static final String COMMA_KEY = "pref_comma_popup_symbols";
    static final String PERIOD_KEY = "pref_period_popup_symbols";
    static final String SCALE_KEY = "pref_symbol_popup_scale";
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
            try { return forMode(parse(configured, comma), chinese); }
            catch (IllegalArgumentException ignored) { }
        }
        String defaults = comma
                ? (chinese ? "，、；：？！“”‘’（）《" : ",;:?!\"'()[]<>")
                : (chinese ? "。…·？！；：、，（）【】—" : ".?!;:,()[]{}~-");
        return forMode(parse(defaults, comma), chinese);
    }

    static float scale(String stored) {
        try {
            float value = Float.parseFloat(stored);
            return Float.isNaN(value) || Float.isInfinite(value) ? 1f : Math.max(0.5f, Math.min(2f, value));
        } catch (NumberFormatException | NullPointerException e) {
            return 1f;
        }
    }

    private static List<String> forMode(List<String> source, boolean chinese) {
        List<String> converted = new ArrayList<>(source.size());
        ChineseInput input = new ChineseInput();
        for (String symbol : source) {
            int code = symbol.codePointAt(0);
            if (chinese && "‘’“”…—·".indexOf(code) >= 0) {
                converted.add(symbol);
                continue;
            }
            String half;
            switch (code) {
                case '。': half = "."; break;
                case '、': half = "\\"; break;
                case '【': case '〔': half = "["; break;
                case '】': case '〕': half = "]"; break;
                case '《': case '〈': half = "<"; break;
                case '》': case '〉': half = ">"; break;
                case '“': case '”': half = "\""; break;
                case '‘': case '’': half = "'"; break;
                case '…': half = "..."; break;
                case '—': half = "--"; break;
                case '￥': half = "$"; break;
                default:
                    half = code >= 0xff01 && code <= 0xff5e
                            ? String.valueOf((char) (code - 0xfee0)) : symbol;
            }
            String full = chinese && half.length() == 1 ? input.punctuation(half.charAt(0)) : null;
            converted.add(full == null ? half : full);
        }
        return Collections.unmodifiableList(converted);
    }

    static int rows(int slots) {
        if (slots < 0 || slots > MAX_SLOTS) throw new IllegalArgumentException("Invalid slot count");
        return (slots + COLUMNS - 1) / COLUMNS;
    }
}
