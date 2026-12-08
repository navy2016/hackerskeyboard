package org.pocketworkstation.pckeyboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TextSegments {
    public static final int MAX_TEXT_LENGTH = 8192;
    public static final int MAX_SEGMENTS = 256;
    private static final Pattern LINK = Pattern.compile(
            "(?i)(?:https?://|www\\.)[^\\s\\p{Z}<>\"“”‘’，。！？；、]+"
                    + "|[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+");

    public static final class Segment {
        public final int start;
        public final int end;

        private Segment(int start, int end) {
            this.start = start;
            this.end = end;
        }

        public String text(String source) {
            return source.substring(start, end);
        }
    }

    private TextSegments() {
    }

    public static List<Segment> split(String source) {
        validate(source);
        List<Segment> result = new ArrayList<>();
        Matcher link = LINK.matcher(source);
        int offset = 0;
        while (offset < source.length()) {
            int cp = source.codePointAt(offset);
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                offset += Character.charCount(cp);
                continue;
            }
            if (result.size() == MAX_SEGMENTS - 1) {
                result.add(new Segment(offset, source.length()));
                break;
            }
            int end = offset;
            link.region(offset, source.length());
            if (link.lookingAt()) {
                end = link.end();
                while (end > offset && ".,!?;:".indexOf(source.charAt(end - 1)) >= 0) end--;
                while (end > offset && unmatchedCloser(source, offset, end)) end--;
            }
            if (end == offset) {
                end = clusterEnd(source, offset);
                if ((isWord(cp) || Character.isDigit(cp)) && !hasEmojiExtension(source, offset)) {
                    boolean digits = Character.isDigit(cp);
                    while (end < source.length()) {
                        int next = source.codePointAt(end);
                        if (digits ? !Character.isDigit(next) : !isWord(next)) break;
                        if (hasEmojiExtension(source, end)) break;
                        end = clusterEnd(source, end);
                    }
                }
            }
            result.add(new Segment(offset, end));
            offset = end;
        }
        return Collections.unmodifiableList(result);
    }

    public static boolean[] range(int size, int anchor, int focus) {
        if (size < 0 || size > MAX_SEGMENTS || anchor < 0 || focus < 0
                || anchor >= size || focus >= size) {
            throw new IllegalArgumentException("Invalid selection range");
        }
        boolean[] result = new boolean[size];
        for (int i = Math.min(anchor, focus); i <= Math.max(anchor, focus); i++) result[i] = true;
        return result;
    }

    public static boolean[] dragSelection(boolean[] before, int anchor, int focus) {
        if (before == null || before.length > MAX_SEGMENTS || anchor < 0 || focus < 0
                || anchor >= before.length || focus >= before.length) {
            throw new IllegalArgumentException("Invalid drag selection");
        }
        boolean[] result = before.clone();
        for (int i = Math.min(anchor, focus); i <= Math.max(anchor, focus); i++) {
            result[i] = !before[anchor];
        }
        return result;
    }

    public static String selectedText(String source, List<Segment> segments, boolean[] selected) {
        validate(source);
        if (segments.size() != selected.length || segments.size() > MAX_SEGMENTS) {
            throw new IllegalArgumentException("Invalid selection size");
        }
        boolean all = !segments.isEmpty();
        for (boolean value : selected) all &= value;
        if (all) return source;
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < selected.length; i++) {
            if (!selected[i]) continue;
            int first = i;
            while (i + 1 < selected.length && selected[i + 1]) i++;
            result.append(source, segments.get(first).start, segments.get(i).end);
        }
        return result.toString();
    }

    private static boolean isWord(int cp) {
        return Character.isLetter(cp) && Character.UnicodeScript.of(cp) != Character.UnicodeScript.HAN;
    }

    private static boolean hasEmojiExtension(String text, int offset) {
        int next = offset + Character.charCount(text.codePointAt(offset));
        return next < text.length() && (text.codePointAt(next) == 0xfe0f
                || text.codePointAt(next) == 0x20e3);
    }

    private static int clusterEnd(String text, int start) {
        int first = text.codePointAt(start);
        int end = start + Character.charCount(first);
        if (first >= 0x1f1e6 && first <= 0x1f1ff && end < text.length()) {
            int next = text.codePointAt(end);
            if (next >= 0x1f1e6 && next <= 0x1f1ff) end += Character.charCount(next);
        }
        while (end < text.length()) {
            int cp = text.codePointAt(end);
            int type = Character.getType(cp);
            if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK || cp >= 0x1f3fb && cp <= 0x1f3ff
                    || cp >= 0xe0020 && cp <= 0xe007f) {
                end += Character.charCount(cp);
            } else if (cp == 0x200d && end + 1 < text.length()) {
                end++;
                end += Character.charCount(text.codePointAt(end));
            } else {
                break;
            }
        }
        return end;
    }

    private static boolean unmatchedCloser(String text, int start, int end) {
        char last = text.charAt(end - 1);
        char open = last == ')' ? '(' : last == ']' ? '[' : last == '}' ? '{' : 0;
        if (open == 0) return false;
        int balance = 0;
        for (int i = start; i < end; i++) {
            if (text.charAt(i) == open) balance++;
            else if (text.charAt(i) == last) balance--;
        }
        return balance < 0;
    }

    private static void validate(String source) {
        if (source == null || source.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("Text exceeds selection limit");
        }
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i >= source.length() || !Character.isLowSurrogate(source.charAt(i))) {
                    throw new IllegalArgumentException("Unpaired surrogate");
                }
            } else if (Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException("Unpaired surrogate");
            }
        }
    }
}
