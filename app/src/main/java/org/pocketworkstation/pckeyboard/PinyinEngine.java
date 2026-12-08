package org.pocketworkstation.pckeyboard;

import java.io.BufferedReader;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

public final class PinyinEngine {
    public static final int MAX_INPUT_LENGTH = 64;
    private static final int MAX_RESULTS = 64;
    private static final int MAX_ENTRIES = 100000;
    private static final int MAX_LINE_LENGTH = 512;
    private static final int MAX_COMPRESSED_BYTES = 8 * 1024 * 1024;
    private static final int MAX_DECOMPRESSED_CHARS = 16 * 1024 * 1024;
    private static final int MAX_KEY_MATCHES = 2048;
    private static final int MAX_PREFIX_VISITS = 1000;
    private static final int BEAM_WIDTH = 12;
    private static final int MAX_OUTPUT_LENGTH = 128;
    private static final Comparator<Entry> ENTRY_ORDER = Comparator
            .comparing((Entry e) -> e.key)
            .thenComparing(Comparator.comparingDouble((Entry e) -> e.frequency).reversed())
            .thenComparing(e -> e.text)
            .thenComparingLong(e -> e.boundaries);
    private static final Comparator<Choice> CHOICE_ORDER = Comparator
            .comparingDouble((Choice c) -> c.score).reversed()
            .thenComparing(c -> c.text);
    private static final Comparator<Choice> PARTIAL_ORDER = Comparator
            .comparingInt((Choice c) -> c.end).reversed().thenComparing(CHOICE_ORDER);
    private static final Comparator<Entry> COMPLETION_ORDER = Comparator
            .comparingDouble((Entry e) -> e.completionScore).reversed()
            .thenComparing(e -> e.text);
    private final Entry[] entries;
    private final Map<String, Entry[]> shortPrefixes;
    private final double logTotalFrequency;
    private final int longestKey;
    private final ShuangpinScheme scheme;

    private PinyinEngine(Entry[] entries, double totalFrequency, int longestKey) {
        this(entries, totalFrequency, longestKey, ShuangpinScheme.FULL);
    }

    private PinyinEngine(Entry[] entries, double totalFrequency, int longestKey, ShuangpinScheme scheme) {
        this.scheme = scheme;
        this.entries = entries;
        this.logTotalFrequency = Math.log(totalFrequency);
        this.longestKey = longestKey;
        Map<String, List<Entry>> prefixes = new HashMap<>();
        for (Entry entry : entries) {
            for (int length = 1; length <= 2 && length < entry.key.length(); length++) {
                String prefix = entry.key.substring(0, length);
                List<Entry> choices = prefixes.get(prefix);
                if (choices == null) {
                    choices = new ArrayList<>();
                    prefixes.put(prefix, choices);
                }
                offerEntry(choices, entry, MAX_RESULTS);
            }
        }
        shortPrefixes = new HashMap<>();
        for (Map.Entry<String, List<Entry>> prefix : prefixes.entrySet()) {
            shortPrefixes.put(prefix.getKey(), prefix.getValue().toArray(new Entry[0]));
        }
    }

    public static PinyinEngine load(InputStream compressed) throws IOException {
        if (compressed == null) throw new IOException("Missing pinyin dictionary");
        List<Entry> loaded = new ArrayList<>();
        double total = 0;
        int longest = 0;
        int characters = 0;
        try (InputStream source = compressed;
                GZIPInputStream gzip = new GZIPInputStream(new LimitedInputStream(source));
                BufferedReader reader = new BufferedReader(new InputStreamReader(gzip,
                        StandardCharsets.UTF_8.newDecoder()
                                .onMalformedInput(CodingErrorAction.REPORT)
                                .onUnmappableCharacter(CodingErrorAction.REPORT)))) {
            StringBuilder line = new StringBuilder();
            int value;
            while ((value = reader.read()) != -1) {
                if (++characters > MAX_DECOMPRESSED_CHARS) {
                    throw new IOException("Pinyin dictionary is too large");
                }
                if (value == '\n') {
                    Entry entry = parseEntry(line.toString());
                    if (loaded.size() >= MAX_ENTRIES) {
                        throw new IOException("Too many pinyin entries");
                    }
                    loaded.add(entry);
                    total += entry.frequency;
                    longest = Math.max(longest, entry.key.length());
                    line.setLength(0);
                } else {
                    if (line.length() >= MAX_LINE_LENGTH) {
                        throw new IOException("Pinyin dictionary line is too long");
                    }
                    line.append((char) value);
                }
            }
            if (line.length() != 0) {
                Entry entry = parseEntry(line.toString());
                if (loaded.size() >= MAX_ENTRIES) throw new IOException("Too many pinyin entries");
                loaded.add(entry);
                total += entry.frequency;
                longest = Math.max(longest, entry.key.length());
            }
        }
        if (loaded.isEmpty()) throw new IOException("Empty pinyin dictionary");
        Entry[] entries = loaded.toArray(new Entry[0]);
        Arrays.sort(entries, ENTRY_ORDER);
        return new PinyinEngine(entries, total, longest);
    }

    public ShuangpinScheme scheme() { return scheme; }

    public PinyinEngine forScheme(ShuangpinScheme target) {
        if (target == scheme) return this;
        if (scheme != ShuangpinScheme.FULL) throw new IllegalStateException("Build views from full pinyin");
        Entry[] encoded = new Entry[entries.length];
        int longest = 0;
        double total = 0;
        for (int index = 0; index < entries.length; index++) {
            Entry entry = entries[index];
            StringBuilder key = new StringBuilder();
            long boundaries = 0;
            int start = 0;
            for (int end = 1; end <= entry.key.length(); end++) {
                if (end < entry.key.length() && (entry.boundaries & (1L << (end - 1))) == 0) continue;
                String code = target.encode(entry.key.substring(start, end));
                key.append(code);
                if (key.length() > MAX_INPUT_LENGTH) throw new IllegalArgumentException("Encoded dictionary key too long");
                if (end < entry.key.length()) boundaries |= 1L << (key.length() - 1);
                start = end;
            }
            encoded[index] = new Entry(key.toString(), entry.text, entry.frequency, boundaries);
            longest = Math.max(longest, key.length());
            total += entry.frequency;
        }
        Arrays.sort(encoded, ENTRY_ORDER);
        return new PinyinEngine(encoded, total, longest, target);
    }

    public List<Candidate> suggest(String rawInput, int limit) {
        Query query = scheme == ShuangpinScheme.FULL ? Query.parse(rawInput) : Query.parseDouble(rawInput, scheme);
        if (query == null || limit <= 0) return Collections.emptyList();
        limit = Math.min(limit, MAX_RESULTS);
        int length = query.key.length();
        List<Choice> exact = new ArrayList<>();
        for (Entry entry : matches(query, 0, length, MAX_RESULTS)) {
            offer(exact, new Choice(entry.text, length, entry.frequency), MAX_RESULTS, CHOICE_ORDER);
        }
        List<Choice> partial = new ArrayList<>();
        List<List<Choice>> beams = new ArrayList<>(length + 1);
        for (int i = 0; i <= length; i++) beams.add(new ArrayList<>());
        beams.get(0).add(new Choice("", 0, 0));
        for (int start = 0; start < length; start++) {
            if (beams.get(start).isEmpty()) continue;
            for (int end = start + 1; end <= Math.min(length, start + longestKey); end++) {
                List<Entry> matches = matches(query, start, end, BEAM_WIDTH);
                for (Entry entry : matches) {
                    double score = entry.logFrequency - logTotalFrequency - 0.5;
                    if (start == 0 && end < length) {
                        offer(partial, new Choice(entry.text, end, entry.frequency),
                                MAX_RESULTS, PARTIAL_ORDER);
                    }
                    for (Choice previous : beams.get(start)) {
                        if (previous.text.length() + entry.text.length() > MAX_OUTPUT_LENGTH) continue;
                        offer(beams.get(end), new Choice(previous.text + entry.text,
                                end, previous.score + score), BEAM_WIDTH, CHOICE_ORDER);
                    }
                }
            }
        }
        List<Choice> completions = new ArrayList<>();
        int visits = 0;
        for (int start = 0; start < length; start++) {
            if (beams.get(start).isEmpty() || length - start >= longestKey) continue;
            String prefix = query.key.substring(start);
            List<Entry> selected = new ArrayList<>();
            int selectionLimit = start == 0 ? MAX_RESULTS : BEAM_WIDTH;
            if (prefix.length() <= 2) {
                Entry[] indexed = shortPrefixes.get(prefix);
                if (indexed != null) {
                    for (Entry entry : indexed) {
                        if (compatible(query, entry, start, length, true)) {
                            offerEntry(selected, entry, selectionLimit);
                        }
                    }
                }
            } else {
                int index = lowerBound(prefix);
                for (; index < entries.length && entries[index].key.startsWith(prefix)
                        && visits < MAX_PREFIX_VISITS; index++, visits++) {
                    Entry entry = entries[index];
                    if (entry.key.length() > prefix.length()
                            && compatible(query, entry, start, length, true)) {
                        offerEntry(selected, entry, selectionLimit);
                    }
                }
            }
            for (Entry entry : selected) {
                double score = entry.completionScore - logTotalFrequency - 0.5 + prefix.length();
                for (Choice previous : beams.get(start)) {
                    if (previous.text.length() + entry.text.length() > MAX_OUTPUT_LENGTH) continue;
                    offer(completions, new Choice(previous.text + entry.text, length,
                            previous.score + score), MAX_RESULTS, CHOICE_ORDER);
                }
            }
        }
        List<Candidate> result = new ArrayList<>(limit);
        int fullLimit = partial.isEmpty() || limit < 4 ? limit : limit - Math.min(8, limit / 4);
        append(result, exact, query, fullLimit);
        append(result, beams.get(length), query, fullLimit);
        append(result, completions, query, fullLimit);
        append(result, partial, query, limit);
        append(result, exact, query, limit);
        append(result, beams.get(length), query, limit);
        append(result, completions, query, limit);
        return Collections.unmodifiableList(result);
    }

    private List<Entry> matches(Query query, int start, int end, int limit) {
        List<Entry> result = new ArrayList<>();
        if (!query.canEnd(end)) return result;
        String key = query.key.substring(start, end);
        int index = lowerBound(key);
        int visited = 0;
        while (index < entries.length && entries[index].key.equals(key)
                && visited++ < MAX_KEY_MATCHES && result.size() < limit) {
            Entry entry = entries[index++];
            if (compatible(query, entry, start, end, false)) result.add(entry);
        }
        return result;
    }

    private static boolean compatible(Query query, Entry entry, int start, int end,
            boolean completing) {
        int count = end - start;
        int checked = completing ? count : count - 1;
        long mask = checked == 64 ? -1L : (1L << checked) - 1;
        long required = (query.boundaries >>> start) & mask;
        return (required & ~entry.boundaries) == 0
                && (!query.doublePinyin || (entry.boundaries & mask & ~required) == 0);
    }

    private int lowerBound(String key) {
        int low = 0;
        int high = entries.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (entries[middle].key.compareTo(key) < 0) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    private static void offerEntry(List<Entry> choices, Entry entry, int limit) {
        int position = Collections.binarySearch(choices, entry, COMPLETION_ORDER);
        if (position < 0) position = -position - 1;
        if (position >= limit) return;
        choices.add(position, entry);
        if (choices.size() > limit) choices.remove(limit);
    }

    private static void offer(List<Choice> choices, Choice choice, int limit,
            Comparator<Choice> order) {
        for (int i = 0; i < choices.size(); i++) {
            Choice old = choices.get(i);
            if (old.end == choice.end && old.text.equals(choice.text)) {
                if (order.compare(old, choice) <= 0) return;
                choices.remove(i);
                break;
            }
        }
        int position = Collections.binarySearch(choices, choice, order);
        if (position < 0) position = -position - 1;
        if (position >= limit) return;
        choices.add(position, choice);
        if (choices.size() > limit) choices.remove(limit);
    }

    private static void append(List<Candidate> result, List<Choice> choices, Query query,
            int limit) {
        for (Choice choice : choices) {
            if (result.size() >= limit) break;
            int consumed = query.rawEnds[choice.end - 1];
            boolean duplicate = false;
            for (Candidate candidate : result) {
                if (candidate.consumed == consumed && candidate.text.equals(choice.text)) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) result.add(new Candidate(choice.text, consumed));
        }
    }

    private static Entry parseEntry(String line) throws IOException {
        String[] fields = line.split("\t", -1);
        if (fields.length != 3) throw new IOException("Invalid pinyin dictionary fields");
        String spelling = fields[0];
        Query query = Query.parse(spelling);
        if (query == null || spelling.endsWith("'")) {
            throw new IOException("Invalid dictionary spelling");
        }
        for (String syllable : spelling.split("'")) {
            if (syllable.length() > 6) throw new IOException("Invalid dictionary syllable");
        }
        String text = fields[1];
        if (text.isEmpty() || text.codePointCount(0, text.length()) > 32) {
            throw new IOException("Invalid dictionary text length");
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i)) || Character.isISOControl(text.charAt(i))) {
                throw new IOException("Invalid dictionary text");
            }
        }
        double frequency;
        try {
            if (!fields[2].matches("[0-9]+(?:\\.[0-9]+)?")) {
                throw new NumberFormatException();
            }
            frequency = Double.parseDouble(fields[2]);
        } catch (NumberFormatException exception) {
            throw new IOException("Invalid dictionary frequency", exception);
        }
        if (!Double.isFinite(frequency) || frequency <= 0 || frequency > 1e12) {
            throw new IOException("Dictionary frequency out of range");
        }
        return new Entry(query.key, text, frequency, query.boundaries);
    }

    public static final class Candidate {
        public final String text;
        public final int consumed;

        public Candidate(String text, int consumed) {
            this.text = text;
            this.consumed = consumed;
        }
    }

    private static final class LimitedInputStream extends FilterInputStream {
        private int remaining = MAX_COMPRESSED_BYTES;

        LimitedInputStream(InputStream source) {
            super(source);
        }

        @Override public int read() throws IOException {
            int value = in.read();
            if (value != -1 && --remaining < 0) {
                throw new IOException("Compressed pinyin dictionary is too large");
            }
            return value;
        }

        @Override public int read(byte[] buffer, int offset, int length) throws IOException {
            int count = in.read(buffer, offset, Math.min(length, remaining + 1));
            if (count > 0) {
                remaining -= count;
                if (remaining < 0) throw new IOException("Compressed pinyin dictionary is too large");
            }
            return count;
        }
    }

    private static final class Entry {
        final String key;
        final String text;
        final double frequency;
        final double logFrequency;
        final double completionScore;
        final long boundaries;

        Entry(String key, String text, double frequency, long boundaries) {
            this.key = key;
            this.text = text;
            this.frequency = frequency;
            this.logFrequency = Math.log(frequency);
            this.completionScore = logFrequency - key.length();
            this.boundaries = boundaries;
        }
    }

    private static final class Choice {
        final String text;
        final int end;
        final double score;

        Choice(String text, int end, double score) {
            this.text = text;
            this.end = end;
            this.score = score;
        }
    }

    private static final class Query {
        final String key;
        final long boundaries;
        final int[] rawEnds;
        final boolean doublePinyin;
        final long ends;

        Query(String key, long boundaries, int[] rawEnds) {
            this(key, boundaries, rawEnds, false, -1L);
        }

        Query(String key, long boundaries, int[] rawEnds, boolean doublePinyin, long ends) {
            this.key = key;
            this.boundaries = boundaries;
            this.rawEnds = rawEnds;
            this.doublePinyin = doublePinyin;
            this.ends = ends;
        }

        boolean canEnd(int end) { return (ends & (1L << (end - 1))) != 0; }

        static Query parseDouble(String raw, ShuangpinScheme scheme) {
            if (raw == null || raw.isEmpty() || raw.length() > MAX_INPUT_LENGTH) return null;
            StringBuilder key = new StringBuilder();
            int[] rawEnds = new int[raw.length()];
            long boundaries = 0, ends = 0;
            int segmentStart = 0;
            for (int next = 0; next <= raw.length(); next++) {
                if (next < raw.length() && raw.charAt(next) != '\'') continue;
                if (next == segmentStart) return null;
                String segment = raw.substring(segmentStart, next).toLowerCase(java.util.Locale.ROOT);
                boolean rare = ShuangpinScheme.syllabic(segment);
                if (next < raw.length() && segment.length() % 2 != 0 && !rare) return null;
                for (int i = 0; i < segment.length(); i++) {
                    char ch = segment.charAt(i);
                    if (ch < 'a' || ch > 'z') {
                        if (ch != ';' || scheme != ShuangpinScheme.MICROSOFT || i % 2 == 0) return null;
                    }
                    if (!rare && i % 2 == 1) ch = scheme.normalizeFinal(segment.charAt(i - 1), ch);
                    key.append(ch);
                    rawEnds[key.length() - 1] = segmentStart + i + 1;
                    if (!rare && i % 2 == 1) {
                        ends |= 1L << (key.length() - 1);
                        boundaries |= 1L << (key.length() - 1);
                    }
                }
                if (rare) ends |= 1L << (key.length() - 1);
                if (next < raw.length()) {
                    boundaries |= 1L << (key.length() - 1);
                    rawEnds[key.length() - 1] = next + 1;
                }
                segmentStart = next + 1;
                if (segmentStart == raw.length()) break;
            }
            return new Query(key.toString(), boundaries, rawEnds, true, ends);
        }

        static Query parse(String raw) {
            if (raw == null || raw.isEmpty() || raw.length() > MAX_INPUT_LENGTH) return null;
            StringBuilder key = new StringBuilder();
            int[] ends = new int[raw.length()];
            long boundaries = 0;
            boolean separator = true;
            for (int i = 0; i < raw.length(); i++) {
                char ch = raw.charAt(i);
                if (ch == '\'') {
                    if (separator) return null;
                    boundaries |= 1L << (key.length() - 1);
                    ends[key.length() - 1] = i + 1;
                    separator = true;
                } else if (ch >= 'a' && ch <= 'z') {
                    key.append(ch);
                    ends[key.length() - 1] = i + 1;
                    separator = false;
                } else {
                    return null;
                }
            }
            return new Query(key.toString(), boundaries, ends);
        }
    }
}
