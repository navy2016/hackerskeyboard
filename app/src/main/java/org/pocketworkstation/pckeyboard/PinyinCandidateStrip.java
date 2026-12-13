package org.pocketworkstation.pckeyboard;

enum PinyinCandidateStrip {
    SUSPENDED, HIDDEN, EMPTY, COMPOSING;

    static final String PREFERENCE = "pref_pinyin_strip_always";
    static final String ACTION = "toggle_pinyin_strip";

    boolean isVisible() { return this == EMPTY || this == COMPOSING; }
    boolean shouldUpdateWindowVisibility() { return this != SUSPENDED; }

    static PinyinCandidateStrip resolve(boolean active, boolean keyboardOpen, boolean stripBlocked,
                                        boolean alwaysShow, boolean composing) {
        if (!active) return HIDDEN;
        // Even if the connection has gone away, hiding again can re-enter finishViews().
        if (!keyboardOpen) return SUSPENDED;
        if (stripBlocked) return HIDDEN;
        if (composing) return COMPOSING;
        return alwaysShow ? EMPTY : HIDDEN;
    }
}
