package org.pocketworkstation.pckeyboard;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class QuickTextStore {
    public static final int MAX_ENTRIES = 50;
    public static final int MAX_TEXT_LENGTH = 8192;
    public static final int MAX_FILE_BYTES = 16 * 1024 * 1024;
    public static final int MAX_CLIPBOARD_ENTRIES = 100;
    private static final int HARD_LIMIT = 1000;
    private static final int MAGIC = 0x51545854;
    private static final int VERSION = 1;
    private static final Object LOCK = new Object();
    private static final List<String> CLIPBOARD = new ArrayList<>();
    private final File directory;
    private final File file;
    private final int maxEntries;

    public static final class Entry {
        public final long id;
        public final String text;

        private Entry(long id, String text) {
            this.id = id;
            this.text = text;
        }
    }

    private static final class State {
        long nextId = 1;
        final List<Entry> entries = new ArrayList<>();
    }

    public QuickTextStore(File directory) {
        this(directory, MAX_ENTRIES);
    }

    public QuickTextStore(File directory, int maxEntries) {
        if (directory == null) throw new IllegalArgumentException("Missing directory");
        if (maxEntries < 1 || maxEntries > HARD_LIMIT) {
            throw new IllegalArgumentException("Invalid phrase limit");
        }
        this.directory = directory;
        this.maxEntries = maxEntries;
        file = new File(directory, "phrases.bin");
    }

    public List<Entry> list() throws IOException {
        synchronized (LOCK) {
            return new ArrayList<>(read().entries);
        }
    }

    public long add(String text) throws IOException {
        synchronized (LOCK) {
            State state = read();
            validateText(text);
            if (state.entries.size() >= maxEntries || state.nextId == Long.MAX_VALUE) {
                throw new IOException("Phrase limit exceeded");
            }
            long id = state.nextId++;
            state.entries.add(0, new Entry(id, text));
            write(state);
            return id;
        }
    }

    public static final class BatchResult {
        public final int added;
        public final int duplicates;

        BatchResult(int added, int duplicates) {
            this.added = added;
            this.duplicates = duplicates;
        }
    }

    public static final class CapacityException extends IOException {
        CapacityException() { super("Phrase limit exceeded"); }
    }

    public BatchResult addAll(List<String> texts) throws IOException {
        synchronized (LOCK) {
            State state = read();
            Set<String> known = new HashSet<>();
            for (Entry entry : state.entries) known.add(entry.text);
            List<String> additions = new ArrayList<>();
            int duplicates = 0;
            for (String text : texts) {
                validateText(text);
                if (known.add(text)) additions.add(text); else duplicates++;
            }
            if (!additions.isEmpty() && (state.entries.size() + additions.size() > maxEntries
                    || state.nextId > Long.MAX_VALUE - additions.size())) throw new CapacityException();
            if (!additions.isEmpty()) {
                List<Entry> newEntries = new ArrayList<>(additions.size());
                for (String text : additions) newEntries.add(new Entry(state.nextId++, text));
                state.entries.addAll(0, newEntries);
                write(state);
            }
            return new BatchResult(additions.size(), duplicates);
        }
    }

    public int deleteAll(Set<Long> ids) throws IOException {
        synchronized (LOCK) {
            State state = read();
            int before = state.entries.size();
            state.entries.removeIf(entry -> ids.contains(entry.id));
            int removed = before - state.entries.size();
            if (removed > 0) write(state);
            return removed;
        }
    }

    public void update(long id, String text) throws IOException {
        synchronized (LOCK) {
            State state = read();
            validateText(text);
            int index = indexOf(state, id);
            if (index < 0) throw new IOException("Phrase no longer exists");
            state.entries.set(index, new Entry(id, text));
            write(state);
        }
    }

    public void delete(long id) throws IOException {
        synchronized (LOCK) {
            State state = read();
            int index = indexOf(state, id);
            if (index < 0) throw new IOException("Phrase no longer exists");
            state.entries.remove(index);
            write(state);
        }
    }

    public void clear() throws IOException {
        synchronized (LOCK) {
            State state = read();
            state.entries.clear();
            write(state);
        }
    }

    public static void validateText(String text) throws IOException {
        if (text == null || text.length() > MAX_TEXT_LENGTH) {
            throw new IOException("Empty or oversized phrase");
        }
        boolean hasText = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c)) hasText = true;
            if (Character.isHighSurrogate(c)) {
                if (++i >= text.length() || !Character.isLowSurrogate(text.charAt(i))) {
                    throw new IOException("Invalid Unicode phrase");
                }
            } else if (Character.isLowSurrogate(c)) {
                throw new IOException("Invalid Unicode phrase");
            }
        }
        if (!hasText) throw new IOException("Empty phrase");
    }

    public static void rememberClipboard(String text) throws IOException {
        rememberClipboard(text, MAX_CLIPBOARD_ENTRIES);
    }

    public static void rememberClipboard(String text, int limit) throws IOException {
        if (limit < 1 || limit > HARD_LIMIT) throw new IOException("Invalid clipboard limit");
        validateText(text);
        synchronized (LOCK) {
            CLIPBOARD.remove(text);
            CLIPBOARD.add(0, text);
            while (CLIPBOARD.size() > limit) {
                CLIPBOARD.remove(CLIPBOARD.size() - 1);
            }
        }
    }

    public static List<String> clipboard() {
        synchronized (LOCK) {
            return new ArrayList<>(CLIPBOARD);
        }
    }

    public static void deleteClipboard(String text) {
        synchronized (LOCK) {
            CLIPBOARD.remove(text);
        }
    }

    public static void deleteClipboardAll(Set<String> texts) {
        synchronized (LOCK) {
            CLIPBOARD.removeAll(texts);
        }
    }

    public static void clearClipboard() {
        synchronized (LOCK) {
            CLIPBOARD.clear();
        }
    }

    private static int indexOf(State state, long id) {
        for (int i = 0; i < state.entries.size(); i++) {
            if (state.entries.get(i).id == id) return i;
        }
        return -1;
    }

    private State read() throws IOException {
        State state = new State();
        if (!file.exists()) {
            if (directory.exists() && (!directory.isDirectory() || !directory.canRead())) {
                throw new IOException("Cannot read phrase directory");
            }
            return state;
        }
        long size = file.length();
        if (!file.isFile() || size < 20 || size > MAX_FILE_BYTES) {
            throw new IOException("Invalid phrase file size");
        }
        try (DataInputStream input = new DataInputStream(new FileInputStream(file))) {
            if (input.readInt() != MAGIC || input.readInt() != VERSION) {
                throw new IOException("Unsupported phrase file");
            }
            state.nextId = input.readLong();
            int count = input.readInt();
            if (state.nextId < 1 || count < 0 || count > HARD_LIMIT) {
                throw new IOException("Invalid phrase header");
            }
            long remaining = size - 20;
            Set<Long> ids = new HashSet<>();
            for (int i = 0; i < count; i++) {
                if (remaining < 12) throw new IOException("Truncated phrase record");
                long id = input.readLong();
                int length = input.readInt();
                remaining -= 12;
                if (id < 1 || id >= state.nextId || !ids.add(id)
                        || length < 1 || length > MAX_TEXT_LENGTH * 4 || length > remaining) {
                    throw new IOException("Invalid phrase record");
                }
                byte[] bytes = new byte[length];
                input.readFully(bytes);
                remaining -= length;
                String text;
                try {
                    text = StandardCharsets.UTF_8.newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(bytes)).toString();
                } catch (CharacterCodingException e) {
                    throw new IOException("Invalid phrase encoding", e);
                }
                validateText(text);
                state.entries.add(new Entry(id, text));
            }
            if (remaining != 0 || input.read() != -1) {
                throw new IOException("Unexpected phrase data");
            }
        }
        return state;
    }

    private void write(State state) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(MAGIC);
            output.writeInt(VERSION);
            output.writeLong(state.nextId);
            output.writeInt(state.entries.size());
            for (Entry entry : state.entries) {
                byte[] text = entry.text.getBytes(StandardCharsets.UTF_8);
                if (bytes.size() + 12L + text.length > MAX_FILE_BYTES) {
                    throw new IOException("Phrase file limit exceeded");
                }
                output.writeLong(entry.id);
                output.writeInt(text.length);
                output.write(text);
            }
        }
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create phrase directory");
        }
        File temporary = File.createTempFile("phrases-", ".tmp", directory);
        try {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                bytes.writeTo(output);
                output.getFD().sync();
            }
            if (!temporary.renameTo(file)) throw new IOException("Cannot replace phrase file");
        } finally {
            if (temporary.exists()) temporary.delete();
        }
    }
}
