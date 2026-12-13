package org.pocketworkstation.pckeyboard;

enum PinyinCandidateStrip {
    SUSPENDED, HIDDEN, EMPTY, COMPOSING;

    static final String PREFERENCE = "pref_pinyin_strip_always";
    static final String ACTION = "toggle_pinyin_strip";

    boolean isVisible() { return this == EMPTY || this == COMPOSING; }
    boolean shouldUpdateWindowVisibility() { return this != SUSPENDED; }

    static PinyinCandidateStrip resolve(boolean active, boolean keyboardOpen, boolean toolsOpen,
                                        boolean alwaysShow, boolean composing) {
        if (!active || toolsOpen) return HIDDEN;
        // A window hide callback must not issue another visibility request.
        if (!keyboardOpen) return SUSPENDED;
        if (composing) return COMPOSING;
        return alwaysShow ? EMPTY : HIDDEN;
    }
}
