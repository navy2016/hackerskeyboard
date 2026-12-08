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

public final class ClipboardHistory {
    public static final int DEFAULT_LIMIT = 100;
    public static final int HARD_LIMIT = 1000;
    private static final int MAGIC = 0x434C5048;
    private static final int VERSION = 1;
    private static final Object LOCK = new Object();
    private final File directory;
    private final File file;
    private final int maxEntries;

    public ClipboardHistory(File directory, int maxEntries) {
        if (directory == null) throw new IllegalArgumentException("Missing directory");
        if (maxEntries < 1 || maxEntries > HARD_LIMIT) {
            throw new IllegalArgumentException("Invalid clipboard limit");
        }
        this.directory = directory;
        this.maxEntries = maxEntries;
        file = new File(directory, "clipboard.bin");
    }

    public List<String> list() throws IOException {
        synchronized (LOCK) {
            List<String> entries = read();
            return new ArrayList<>(entries.subList(0, Math.min(entries.size(), maxEntries)));
        }
    }

    public void remember(String text) throws IOException {
        synchronized (LOCK) {
            List<String> entries = read();
            QuickTextStore.validateText(text);
            entries.remove(text);
            entries.add(0, text);
            trim(entries);
            write(entries);
        }
    }

    public void delete(String text) throws IOException {
        synchronized (LOCK) {
            List<String> entries = read();
            if (entries.remove(text)) write(entries);
        }
    }

    public int deleteAll(Set<String> texts) throws IOException {
        synchronized (LOCK) {
            List<String> entries = read();
            int before = entries.size();
            entries.removeAll(texts);
            int removed = before - entries.size();
            if (removed > 0) write(entries);
            return removed;
        }
    }

    public void clear() throws IOException {
        synchronized (LOCK) {
            List<String> entries = read();
            entries.clear();
            write(entries);
        }
    }

    public void trimToLimit() throws IOException {
        synchronized (LOCK) {
            List<String> entries = read();
            if (entries.size() > maxEntries) {
                trim(entries);
                write(entries);
            }
        }
    }

    private void trim(List<String> entries) {
        if (entries.size() > maxEntries) entries.subList(maxEntries, entries.size()).clear();
    }

    private List<String> read() throws IOException {
        List<String> entries = new ArrayList<>();
        if (!file.exists()) {
            if (directory.exists() && (!directory.isDirectory() || !directory.canRead())) {
                throw new IOException("Cannot read clipboard directory");
            }
            return entries;
        }
        long size = file.length();
        if (!file.isFile() || size < 12 || size > QuickTextStore.MAX_FILE_BYTES) {
            throw new IOException("Invalid clipboard file size");
        }
        try (DataInputStream input = new DataInputStream(new FileInputStream(file))) {
            if (input.readInt() != MAGIC || input.readInt() != VERSION) {
                throw new IOException("Unsupported clipboard file");
            }
            int count = input.readInt();
            if (count < 0 || count > HARD_LIMIT) {
                throw new IOException("Invalid clipboard header");
            }
            long remaining = size - 12;
            Set<String> unique = new HashSet<>();
            for (int i = 0; i < count; i++) {
                if (remaining < 4) throw new IOException("Truncated clipboard record");
                int length = input.readInt();
                remaining -= 4;
                if (length < 1 || length > QuickTextStore.MAX_TEXT_LENGTH * 4
                        || length > remaining) {
                    throw new IOException("Invalid clipboard record");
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
                    throw new IOException("Invalid clipboard encoding", e);
                }
                QuickTextStore.validateText(text);
                if (!unique.add(text)) throw new IOException("Duplicate clipboard record");
                entries.add(text);
            }
            if (remaining != 0 || input.read() != -1) {
                throw new IOException("Unexpected clipboard data");
            }
        }
        return entries;
    }

    private void write(List<String> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(MAGIC);
            output.writeInt(VERSION);
            output.writeInt(entries.size());
            for (String entry : entries) {
                byte[] text = entry.getBytes(StandardCharsets.UTF_8);
                if (bytes.size() + 4L + text.length > QuickTextStore.MAX_FILE_BYTES) {
                    throw new IOException("Clipboard file limit exceeded");
                }
                output.writeInt(text.length);
                output.write(text);
            }
        }
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create clipboard directory");
        }
        File temporary = File.createTempFile("clipboard-", ".tmp", directory);
        try {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                bytes.writeTo(output);
                output.getFD().sync();
            }
            if (!temporary.renameTo(file)) throw new IOException("Cannot replace clipboard file");
        } finally {
            if (temporary.exists()) temporary.delete();
        }
    }
}
