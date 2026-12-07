package org.pocketworkstation.pckeyboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class PinyinComposition {
    static final int PAGE_SIZE = 9;
    private final StringBuilder spelling = new StringBuilder();
    private List<PinyinEngine.Candidate> candidates = Collections.emptyList();
    private int page;

    String text() { return spelling.toString(); }
    boolean isEmpty() { return spelling.length() == 0; }
    int page() { return page; }
    int size() { return candidates.size(); }
    List<PinyinEngine.Candidate> candidates() { return candidates; }

    boolean append(int code) {
        char letter = Character.toLowerCase((char) code);
        if (spelling.length() >= PinyinEngine.MAX_INPUT_LENGTH) return false;
        if (letter == '\'') {
            if (isEmpty() || spelling.charAt(spelling.length() - 1) == '\'') return false;
        } else if (letter < 'a' || letter > 'z') {
            return false;
        }
        spelling.append(letter);
        invalidateCandidates();
        return true;
    }

    boolean delete() {
        if (isEmpty()) return false;
        spelling.deleteCharAt(spelling.length() - 1);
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
        invalidateCandidates();
    }

    private void invalidateCandidates() {
        candidates = Collections.emptyList();
        page = 0;
    }
}
