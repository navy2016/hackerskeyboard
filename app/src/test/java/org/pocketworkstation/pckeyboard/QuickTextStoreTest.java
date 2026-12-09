package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class QuickTextStoreTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @After public void clearClipboard() {
        QuickTextStore.clearClipboard();
    }

    @Test public void addEditDeleteClearAndRestartPreserveIdsAndText() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore store = new QuickTextStore(directory);
        long first = store.add("你好\n第二行 😀");
        long second = store.add(" second ");
        QuickTextStore restarted = new QuickTextStore(directory);
        assertEquals(second, restarted.list().get(0).id);
        assertEquals("你好\n第二行 😀", restarted.list().get(1).text);
        restarted.update(first, "changed\n正文");
        assertEquals(second, store.list().get(0).id);
        assertEquals("changed\n正文", store.list().get(1).text);
        store.delete(second);
        assertEquals(first, restarted.list().get(0).id);
        restarted.clear();
        assertTrue(store.list().isEmpty());
        assertTrue(store.add("new") > second);
    }

    @Test public void instancesReadLatestDataBeforeEveryMutation() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore one = new QuickTextStore(directory);
        QuickTextStore two = new QuickTextStore(directory);
        long first = one.add("one");
        long second = two.add("two");
        assertEquals(2, one.list().size());
        one.delete(first);
        assertThrows(IOException.class, () -> two.update(first, "stale"));
        assertEquals(second, two.list().get(0).id);
        List<QuickTextStore.Entry> snapshot = two.list();
        snapshot.clear();
        assertEquals(1, one.list().size());
    }

    @Test public void textLimitsAndInvalidUnicodeRejectWithoutChangingFile() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore store = new QuickTextStore(directory);
        long id = store.add("x".repeat(QuickTextStore.MAX_TEXT_LENGTH));
        File file = new File(directory, "phrases.bin");
        byte[] original = Files.readAllBytes(file.toPath());
        for (String text : Arrays.asList("", " \n\t ", "\u3000", "\u00a0", null,
                "x".repeat(QuickTextStore.MAX_TEXT_LENGTH + 1), "\ud800", "\udc00")) {
            assertThrows(IOException.class, () -> store.add(text));
            assertThrows(IOException.class, () -> store.update(id, text));
            assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        }
    }

    @Test public void entryLimitRejectsFiftyFirstButAllowsEditingAndReplacement() throws Exception {
        QuickTextStore store = new QuickTextStore(temporary.newFolder());
        long first = store.add("first");
        for (int i = 1; i < QuickTextStore.MAX_ENTRIES; i++) store.add("phrase " + i);
        assertThrows(IOException.class, () -> store.add("overflow"));
        store.update(first, "edited");
        assertEquals(QuickTextStore.MAX_ENTRIES, store.list().size());
        store.delete(first);
        store.add("replacement");
        assertEquals(QuickTextStore.MAX_ENTRIES, store.list().size());
    }

    @Test public void legacyVersionOnePreservesUnicodeIdsAndSequence() throws Exception {
        File directory = temporary.newFolder();
        File file = new File(directory, "phrases.bin");
        String text = "旧短语\n第二行 😀";
        byte[] legacy = record(0x51545854, 1, 8, 1, 7,
                text.getBytes(StandardCharsets.UTF_8));
        Files.write(file.toPath(), legacy);
        QuickTextStore store = new QuickTextStore(directory, 1);
        assertEquals(7, store.list().get(0).id);
        assertEquals(text, store.list().get(0).text);
        assertArrayEquals(legacy, Files.readAllBytes(file.toPath()));
        store.update(7, "编辑 😀");
        assertEquals("编辑 😀", new QuickTextStore(directory).list().get(0).text);
        assertEquals(8, new QuickTextStore(directory, 2).add("next"));
    }

    @Test public void changedLimitsPreserveExistingPhrasesAndOnlyRestrictAdds() throws Exception {
        File directory = temporary.newFolder();
        File file = new File(directory, "phrases.bin");
        QuickTextStore lower = new QuickTextStore(directory, 1);
        long first = lower.add("first");
        assertThrows(IOException.class, () -> lower.add("overflow"));
        QuickTextStore higher = new QuickTextStore(directory, 3);
        long second = higher.add("second");
        long third = higher.add("third");
        byte[] original = Files.readAllBytes(file.toPath());
        assertEquals(3, lower.list().size());
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        assertThrows(IOException.class, () -> lower.add("overflow"));
        lower.update(second, "edited");
        lower.delete(first);
        assertEquals(2, higher.list().size());
        assertEquals(third, higher.list().get(0).id);
        assertEquals("edited", higher.list().get(1).text);
        assertThrows(IOException.class, () -> lower.add("overflow"));
        lower.delete(third);
        assertThrows(IOException.class, () -> lower.add("still full"));
        lower.delete(second);
        assertTrue(lower.add("replacement") > third);
    }

    @Test public void configurableLimitAcceptsEndpointsAndRejectsOutsideRange() throws Exception {
        File directory = temporary.newFolder();
        assertEquals(50, QuickTextStore.MAX_ENTRIES);
        assertTrue(new QuickTextStore(directory, 1).list().isEmpty());
        assertTrue(new QuickTextStore(directory, 1000).list().isEmpty());
        for (int limit : new int[] {Integer.MIN_VALUE, -1, 0, 1001, Integer.MAX_VALUE}) {
            assertThrows(IllegalArgumentException.class, () -> new QuickTextStore(directory, limit));
        }
        assertThrows(IllegalArgumentException.class, () -> new QuickTextStore(null, 1));
    }

    @Test public void hardLimitCanBeReadEditedAndReducedByDefaultInstance() throws Exception {
        File directory = temporary.newFolder();
        File file = new File(directory, "phrases.bin");
        writePhrases(file, 1000, "短语 😀");
        QuickTextStore full = new QuickTextStore(directory, 1000);
        QuickTextStore defaults = new QuickTextStore(directory);
        assertEquals(1000, defaults.list().size());
        assertThrows(IOException.class, () -> full.add("overflow"));
        defaults.update(1000, "edited");
        defaults.delete(1);
        assertEquals(999, full.list().size());
        assertEquals(1001, full.add("replacement"));
        assertEquals(1000, defaults.list().size());
    }

    @Test public void aggregateByteLimitKeepsLastValidFile() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore store = new QuickTextStore(directory, 1000);
        String text = "中".repeat(QuickTextStore.MAX_TEXT_LENGTH);
        File file = new File(directory, "phrases.bin");
        assertEquals(16 * 1024 * 1024, QuickTextStore.MAX_FILE_BYTES);
        int count = (QuickTextStore.MAX_FILE_BYTES - 20)
                / (12 + text.getBytes(StandardCharsets.UTF_8).length);
        writePhrases(file, count, text);
        byte[] original = Files.readAllBytes(file.toPath());
        assertThrows(IOException.class, () -> store.add(text));
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        assertEquals(count, store.list().size());
        assertTrue(file.length() <= QuickTextStore.MAX_FILE_BYTES);
    }

    @Test public void everyTruncationIsRejectedAndNeverOverwritten() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore store = new QuickTextStore(directory);
        store.add("你好\nphrase");
        File file = new File(directory, "phrases.bin");
        byte[] original = Files.readAllBytes(file.toPath());
        for (int size = 0; size < original.length; size++) {
            byte[] truncated = Arrays.copyOf(original, size);
            Files.write(file.toPath(), truncated);
            assertRejectedWithoutReplacement(store, file, truncated);
        }
    }

    @Test public void badVersionCountsLengthsIdsAndEncodingAreRejected() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore store = new QuickTextStore(directory);
        File file = new File(directory, "phrases.bin");
        byte[][] invalid = {
            record(0, 1, 2, 1, 1, new byte[] {65}),
            record(0x51545854, 2, 2, 1, 1, new byte[] {65}),
            record(0x51545854, 1, 0, 1, 1, new byte[] {65}),
            record(0x51545854, 1, 2, -1, 1, new byte[] {65}),
            record(0x51545854, 1, 2, 1001, 1, new byte[] {65}),
            record(0x51545854, 1, 2, 1, 0, new byte[] {65}),
            record(0x51545854, 1, 2, 1, 2, new byte[] {65}),
            record(0x51545854, 1, 2, 1, 1, new byte[] {(byte) 0xc3, 0x28}),
            record(0x51545854, 1, 2, 1, 1, new byte[0]),
            record(0x51545854, 1, 2, 0, 1, new byte[] {65})
        };
        for (byte[] bytes : invalid) {
            Files.write(file.toPath(), bytes);
            assertRejectedWithoutReplacement(store, file, bytes);
        }
        byte[] oversizedLength = record(0x51545854, 1, 2, 1, 1, new byte[] {65});
        Arrays.fill(oversizedLength, 28, 32, (byte) 0x7f);
        Files.write(file.toPath(), oversizedLength);
        assertRejectedWithoutReplacement(store, file, oversizedLength);
    }

    @Test public void duplicateIdsAndTrailingBytesAreRejected() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore store = new QuickTextStore(directory);
        store.add("a");
        store.add("b");
        File file = new File(directory, "phrases.bin");
        byte[] bytes = Files.readAllBytes(file.toPath());
        System.arraycopy(bytes, 20, bytes, 33, 8);
        Files.write(file.toPath(), bytes);
        assertRejectedWithoutReplacement(store, file, bytes);
        byte[] trailing = Arrays.copyOf(record(0x51545854, 1, 2, 1, 1,
                new byte[] {65}), 34);
        Files.write(file.toPath(), trailing);
        assertRejectedWithoutReplacement(store, file, trailing);
    }

    @Test public void oversizedFileIsRejectedWithoutAllocatingItsContents() throws Exception {
        File directory = temporary.newFolder();
        File file = new File(directory, "phrases.bin");
        try (RandomAccessFile output = new RandomAccessFile(file, "rw")) {
            output.setLength(QuickTextStore.MAX_FILE_BYTES + 1L);
        }
        QuickTextStore store = new QuickTextStore(directory);
        assertThrows(IOException.class, store::list);
        assertThrows(IOException.class, () -> store.add("new"));
        assertEquals(QuickTextStore.MAX_FILE_BYTES + 1L, file.length());
    }

    @Test public void failedDirectoryCreationDoesNotReplaceExistingFile() throws Exception {
        File parent = temporary.newFile();
        byte[] original = {1, 2, 3};
        Files.write(parent.toPath(), original);
        QuickTextStore store = new QuickTextStore(new File(parent, "quick-text"));
        assertThrows(IOException.class, () -> store.add("new"));
        assertArrayEquals(original, Files.readAllBytes(parent.toPath()));
    }

    @Test public void clipboardDeduplicatesCapsAndNeverPersists() throws Exception {
        QuickTextStore.clearClipboard();
        assertEquals(100, QuickTextStore.MAX_CLIPBOARD_ENTRIES);
        for (int i = 0; i < 105; i++) QuickTextStore.rememberClipboard("clip " + i);
        assertEquals(100, QuickTextStore.clipboard().size());
        assertEquals("clip 104", QuickTextStore.clipboard().get(0));
        assertEquals("clip 5", QuickTextStore.clipboard().get(99));
        QuickTextStore.rememberClipboard("clip 10");
        assertEquals(100, QuickTextStore.clipboard().size());
        assertEquals("clip 10", QuickTextStore.clipboard().get(0));
        QuickTextStore.clipboard().clear();
        assertEquals(100, QuickTextStore.clipboard().size());
        QuickTextStore.deleteClipboard("clip 10");
        assertEquals(99, QuickTextStore.clipboard().size());
        assertThrows(IOException.class,
                () -> QuickTextStore.rememberClipboard("x".repeat(8193)));
        QuickTextStore store = new QuickTextStore(temporary.newFolder());
        assertTrue(store.list().isEmpty());
        QuickTextStore.clearClipboard();
        assertTrue(QuickTextStore.clipboard().isEmpty());
    }

    @Test public void batchDeduplicatesPreflightsAndDeletesStableIdsAtomically() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore store = new QuickTextStore(directory, 3);
        long first = store.add("existing");
        QuickTextStore.BatchResult result = store.addAll(Arrays.asList("existing", "new", "new"));
        assertEquals(1, result.added);
        assertEquals(2, result.duplicates);
        File file = new File(directory, "phrases.bin");
        byte[] before = Files.readAllBytes(file.toPath());
        assertThrows(QuickTextStore.CapacityException.class, () -> store.addAll(Arrays.asList("third", "fourth")));
        assertThrows(IOException.class, () -> store.addAll(Arrays.asList("third", "\ud800")));
        assertArrayEquals(before, Files.readAllBytes(file.toPath()));
        long latest = new QuickTextStore(directory, 3).add("concurrent");
        assertEquals(1, store.deleteAll(new java.util.HashSet<>(Arrays.asList(first, 999L))));
        assertEquals(latest, store.list().get(0).id);
        QuickTextStore lowered = new QuickTextStore(directory, 1);
        assertEquals(0, lowered.addAll(Arrays.asList("new", "concurrent")).added);
        assertEquals(2, new QuickTextStore(directory).list().size());
    }

    @Test public void newBatchKeepsInputOrderAheadOfLegacyRecordsAfterRestart() throws Exception {
        File directory = temporary.newFolder();
        writePhrases(new File(directory, "phrases.bin"), 2, "旧记录");
        QuickTextStore store = new QuickTextStore(directory);
        QuickTextStore.BatchResult result = store.addAll(Arrays.asList("短语甲", "旧记录", "短语乙", "短语甲", "短语丙"));
        assertEquals(3, result.added);
        assertEquals(2, result.duplicates);
        assertEquals(6L, store.add("最新短语"));
        List<QuickTextStore.Entry> entries = new QuickTextStore(directory).list();
        assertEquals(Arrays.asList(6L, 3L, 4L, 5L, 1L, 2L), entries.stream().map(entry -> entry.id).toList());
        assertEquals(Arrays.asList("最新短语", "短语甲", "短语乙", "短语丙", "旧记录", "旧记录"),
                entries.stream().map(entry -> entry.text).toList());
    }

    private static void assertRejectedWithoutReplacement(QuickTextStore store, File file,
            byte[] expected) throws Exception {
        assertThrows(IOException.class, store::list);
        assertThrows(IOException.class, () -> store.add("new"));
        assertThrows(IOException.class, () -> store.update(1, "new"));
        assertThrows(IOException.class, () -> store.delete(1));
        assertThrows(IOException.class, store::clear);
        assertThrows(IOException.class, () -> store.addAll(Arrays.asList("batch")));
        assertThrows(IOException.class, () -> store.deleteAll(java.util.Collections.singleton(1L)));
        assertArrayEquals(expected, Files.readAllBytes(file.toPath()));
    }

    private static void writePhrases(File file, int count, String text) throws Exception {
        byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
        try (DataOutputStream output = new DataOutputStream(Files.newOutputStream(file.toPath()))) {
            output.writeInt(0x51545854);
            output.writeInt(1);
            output.writeLong(count + 1L);
            output.writeInt(count);
            for (int i = 0; i < count; i++) {
                output.writeLong(i + 1L);
                output.writeInt(encoded.length);
                output.write(encoded);
            }
        }
    }

    private static byte[] record(int magic, int version, long nextId, int count, long id,
            byte[] text) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(magic);
            output.writeInt(version);
            output.writeLong(nextId);
            output.writeInt(count);
            output.writeLong(id);
            output.writeInt(text.length);
            output.write(text);
        }
        return bytes.toByteArray();
    }
}
