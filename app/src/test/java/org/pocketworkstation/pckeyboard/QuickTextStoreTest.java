package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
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
        assertEquals("你好\n第二行 😀", restarted.list().get(0).text);
        restarted.update(first, "changed\n正文");
        assertEquals("changed\n正文", store.list().get(0).text);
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

    @Test public void aggregateByteLimitKeepsLastValidFile() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore store = new QuickTextStore(directory);
        String text = "中".repeat(QuickTextStore.MAX_TEXT_LENGTH);
        File file = new File(directory, "phrases.bin");
        for (int i = 0; i < 42; i++) store.add(text);
        byte[] original = Files.readAllBytes(file.toPath());
        assertThrows(IOException.class, () -> store.add(text));
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        assertEquals(42, store.list().size());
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
            record(0x51545854, 1, 2, 51, 1, new byte[] {65}),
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
        for (int i = 0; i < 25; i++) QuickTextStore.rememberClipboard("clip " + i);
        assertEquals(20, QuickTextStore.clipboard().size());
        assertEquals("clip 24", QuickTextStore.clipboard().get(0));
        QuickTextStore.rememberClipboard("clip 10");
        assertEquals(20, QuickTextStore.clipboard().size());
        assertEquals("clip 10", QuickTextStore.clipboard().get(0));
        QuickTextStore.clipboard().clear();
        assertEquals(20, QuickTextStore.clipboard().size());
        QuickTextStore.deleteClipboard("clip 10");
        assertEquals(19, QuickTextStore.clipboard().size());
        assertThrows(IOException.class,
                () -> QuickTextStore.rememberClipboard("x".repeat(8193)));
        QuickTextStore store = new QuickTextStore(temporary.newFolder());
        assertTrue(store.list().isEmpty());
        QuickTextStore.clearClipboard();
        assertTrue(QuickTextStore.clipboard().isEmpty());
    }

    private static void assertRejectedWithoutReplacement(QuickTextStore store, File file,
            byte[] expected) throws Exception {
        assertThrows(IOException.class, store::list);
        assertThrows(IOException.class, () -> store.add("new"));
        assertThrows(IOException.class, () -> store.update(1, "new"));
        assertThrows(IOException.class, () -> store.delete(1));
        assertThrows(IOException.class, store::clear);
        assertArrayEquals(expected, Files.readAllBytes(file.toPath()));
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
