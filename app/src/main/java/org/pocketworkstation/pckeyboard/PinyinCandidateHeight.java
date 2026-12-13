package org.pocketworkstation.pckeyboard;

final class PinyinCandidateHeight {
    private PinyinCandidateHeight() { }

    static int stableHeight(int baseHeight, int minimumTouchHeight) {
        if (baseHeight <= 0 || minimumTouchHeight <= 0) {
            throw new IllegalArgumentException("Invalid candidate height");
        }
        return Math.max(baseHeight, minimumTouchHeight);
    }
}
