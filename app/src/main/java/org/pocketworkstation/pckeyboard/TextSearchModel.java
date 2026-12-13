package org.pocketworkstation.pckeyboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class TextSearchModel {
    static final class Record {
        final long id;
        final String text;
        final boolean clipboard;
        final String normalizedText;

        Record(long id, String text, boolean clipboard) {
            this.id = id;
            this.text = text;
            this.clipboard = clipboard;
            normalizedText = TextSearch.normalize(text);
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Record)) return false;
            Record record = (Record) other;
            return clipboard == record.clipboard && (clipboard ? text.equals(record.text) : id == record.id);
        }

        @Override public int hashCode() { return clipboard ? text.hashCode() : Long.hashCode(id); }
    }

    private List<Record> records = Collections.emptyList();
    private final Set<Record> selected = new HashSet<>();
    private String query = "";
    private boolean clipboard;
    private List<Record> cachedMatches;

    void filter(boolean clipboard, String query) {
        String normalized = TextSearch.query(query);
        boolean changed = this.clipboard != clipboard || !this.query.equals(normalized);
        if (changed) selected.clear();
        this.clipboard = clipboard;
        this.query = normalized;
        if (changed) cachedMatches = null;
    }

    void replace(List<Record> records) {
        this.records = new ArrayList<>(records);
        cachedMatches = null;
        selected.retainAll(matches());
    }

    List<Record> matches() {
        if (cachedMatches == null) {
            String normalizedQuery = TextSearch.normalize(query);
            List<Record> result = new ArrayList<>();
            for (Record record : records) {
                if (record.clipboard == clipboard
                        && TextSearch.matchesNormalized(record.normalizedText, normalizedQuery)) result.add(record);
            }
            cachedMatches = Collections.unmodifiableList(result);
        }
        return cachedMatches;
    }

    void toggle(Record record) {
        if (!matches().contains(record)) return;
        if (!selected.remove(record)) selected.add(record);
    }

    void selectAll() { selected.addAll(matches()); }
    void clearSelection() { selected.clear(); }
    boolean selected(Record record) { return selected.contains(record); }
    int selectedCount() { return selected.size(); }

    List<Record> selection() {
        List<Record> result = new ArrayList<>();
        for (Record record : matches()) if (selected.contains(record)) result.add(record);
        return Collections.unmodifiableList(result);
    }
}
