package org.pocketworkstation.pckeyboard;

enum PinyinCandidateStrip {
    HIDDEN, EMPTY, COMPOSING;

    static final String PREFERENCE = "pref_pinyin_strip_always";
    static final String ACTION = "toggle_pinyin_strip";

    static PinyinCandidateStrip resolve(boolean active, boolean keyboardOpen, boolean toolsOpen,
                                        boolean alwaysShow, boolean composing) {
        if (!active || !keyboardOpen || toolsOpen) return HIDDEN;
        if (composing) return COMPOSING;
        return alwaysShow ? EMPTY : HIDDEN;
    }
}
