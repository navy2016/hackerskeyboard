package org.pocketworkstation.pckeyboard;

final class PinyinOutput {
    interface Editor {
        void composing(String value);
        void commit(String value);
        void finish();
    }

    static void preview(Editor editor, boolean internal, String spelling) {
        if (internal) return;
        if (spelling.isEmpty()) { editor.commit(""); editor.finish(); }
        else editor.composing(spelling);
    }

    static void choose(Editor editor, boolean internal, String word, String remaining) {
        editor.commit(word);
        if (!internal) {
            editor.finish();
            if (!remaining.isEmpty()) editor.composing(remaining);
        }
    }

    static void finish(Editor editor, boolean internal, String spelling, boolean explicit) {
        if (internal && !explicit) return;
        editor.commit(spelling);
        if (!internal) editor.finish();
    }

    static void cancel(Editor editor, boolean internal) {
        if (!internal) { editor.commit(""); editor.finish(); }
    }
}
