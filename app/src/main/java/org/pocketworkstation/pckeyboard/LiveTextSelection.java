package org.pocketworkstation.pckeyboard;

final class LiveTextSelection {
    static final int MAX_SNAPSHOT = 32768;
    static final int MAX_INSERTED = 8192;

    interface Editor {
        Snapshot snapshot();
        boolean replace(int start, int end, String text);
    }

    static final class Snapshot {
        final String text;
        final int offset;
        final int start;
        final int end;

        Snapshot(String text, int offset, int start, int end) {
            this.text = text;
            this.offset = offset;
            this.start = start;
            this.end = end;
        }

        boolean valid() {
            return text != null && text.length() <= MAX_SNAPSHOT && offset >= 0
                    && offset <= Integer.MAX_VALUE - text.length()
                    && start >= offset && end >= offset
                    && start <= offset + text.length() && end <= offset + text.length();
        }
    }

    private Editor editor;
    private Snapshot expected;
    private int anchor;
    private String inserted = "";
    private boolean writing;

    boolean begin(Editor target) {
        end();
        Snapshot snapshot = target == null ? null : target.snapshot();
        if (snapshot == null || !snapshot.valid() || snapshot.start != snapshot.end) return false;
        int relative = snapshot.start - snapshot.offset;
        if (relative > 0 && relative < snapshot.text.length()
                && Character.isHighSurrogate(snapshot.text.charAt(relative - 1))
                && Character.isLowSurrogate(snapshot.text.charAt(relative))) return false;
        editor = target;
        expected = snapshot;
        anchor = snapshot.start;
        return true;
    }

    boolean update(String text) {
        if (editor == null || text == null || text.length() > MAX_INSERTED || !validUnicode(text)) return false;
        Snapshot current = editor.snapshot();
        if (current == null) return false;
        if (!matches(current)) {
            end();
            return false;
        }
        if (text.equals(inserted)) return true;
        int relative = anchor - expected.offset;
        String nextText = expected.text.substring(0, relative) + text
                + expected.text.substring(relative + inserted.length());
        if (nextText.length() > MAX_SNAPSHOT || expected.offset > Integer.MAX_VALUE - nextText.length()) return false;
        Snapshot next = new Snapshot(nextText, expected.offset, anchor + text.length(), anchor + text.length());
        Editor target = editor;
        boolean success;
        writing = true;
        try {
            success = target.replace(anchor, anchor + inserted.length(), text);
        } finally {
            writing = false;
        }
        if (!success) {
            end();
            return false;
        }
        expected = next;
        inserted = text;
        if (editor != target) {
            end();
            return false;
        }
        Snapshot after = target.snapshot();
        if (after == null) return true;
        if (!matches(after)) {
            end();
            return false;
        }
        return true;
    }

    void verify() {
        if (writing || editor == null) return;
        Snapshot current = editor.snapshot();
        if (current != null && !matches(current)) end();
    }

    void end() {
        editor = null;
        expected = null;
        inserted = "";
    }

    private boolean matches(Snapshot current) {
        return expected != null && current != null && current.valid()
                && expected.offset == current.offset && expected.start == current.start
                && expected.end == current.end && expected.text.equals(current.text);
    }

    private static boolean validUnicode(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i >= value.length() || !Character.isLowSurrogate(value.charAt(i))) return false;
            } else if (Character.isLowSurrogate(c)) return false;
        }
        return true;
    }
}
