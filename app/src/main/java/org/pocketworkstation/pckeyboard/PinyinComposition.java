package org.pocketworkstation.pckeyboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class PinyinComposition {
    static final int PAGE_SIZE = 9;
    private final StringBuilder spelling = new StringBuilder();
    private List<PinyinEngine.Candidate> candidates = Collections.emptyList();
    private int page;
    private ShuangpinScheme scheme = ShuangpinScheme.FULL;
    private ShuangpinScheme pending = ShuangpinScheme.FULL;

    ShuangpinScheme scheme() { return scheme; }
    void setScheme(ShuangpinScheme next) {
        pending = next;
        if (isEmpty()) scheme = next;
    }
    boolean specialKey(int code) { return scheme.specialKey(code, text()); }

    String text() { return spelling.toString(); }
    boolean isEmpty() { return spelling.length() == 0; }
    int page() { return page; }
    int size() { return candidates.size(); }
    List<PinyinEngine.Candidate> candidates() { return candidates; }

    boolean append(int code) {
        char letter = Character.toLowerCase((char) code);
        if (spelling.length() >= PinyinEngine.MAX_INPUT_LENGTH) return false;
        if (letter == '\'') {
            if (!scheme.separatorAllowed(text())) return false;
        } else if ((letter < 'a' || letter > 'z') && !specialKey(code)) {
            return false;
        }
        spelling.append(letter);
        invalidateCandidates();
        return true;
    }

    boolean delete() {
        if (isEmpty()) return false;
        spelling.deleteCharAt(spelling.length() - 1);
        if (isEmpty()) scheme = pending;
        invalidateCandidates();
        return true;
    }

    void update(List<PinyinEngine.Candidate> choices) {
        ArrayList<PinyinEngine.Candidate> valid = new ArrayList<>();
        for (PinyinEngine.Candidate choice : choices) {
            if (choice != null && !choice.text.isEmpty() && choice.consumed > 0
                    && choice.consumed <= spelling.length()) valid.add(choice);
            if (valid.size() == 64) break;
        }
        candidates = Collections.unmodifiableList(valid);
        page = 0;
    }

    boolean changePage(int direction) {
        int next = page + direction;
        if (next < 0 || next * PAGE_SIZE >= candidates.size()) return false;
        page = next;
        return true;
    }

    String choose(int index) {
        if (index < 0 || index >= candidates.size()) return null;
        PinyinEngine.Candidate choice = candidates.get(index);
        spelling.delete(0, choice.consumed);
        while (!isEmpty() && spelling.charAt(0) == '\'') spelling.deleteCharAt(0);
        if (isEmpty()) scheme = pending;
        invalidateCandidates();
        return choice.text;
    }

    String takeRaw() {
        String result = text();
        clear();
        return result;
    }

    void clear() {
        spelling.setLength(0);
        scheme = pending;
        invalidateCandidates();
    }

    private void invalidateCandidates() {
        candidates = Collections.emptyList();
        page = 0;
    }
}
