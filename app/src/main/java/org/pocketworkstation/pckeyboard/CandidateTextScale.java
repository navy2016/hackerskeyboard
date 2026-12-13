package org.pocketworkstation.pckeyboard;

final class CandidateTextScale {
    private CandidateTextScale() { }

    static float scaledSize(float baseSize, float scale) {
        if (!Float.isFinite(baseSize) || baseSize <= 0 || !Float.isFinite(scale) || scale <= 0) {
            throw new IllegalArgumentException("Invalid candidate text size");
        }
        float result = baseSize * scale;
        if (!Float.isFinite(result) || result <= 0) throw new IllegalArgumentException("Invalid candidate text size");
        return result;
    }
}
