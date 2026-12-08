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
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ClipboardHistoryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void recentHundredPersistDeduplicateAndReturnIndependentSnapshots() throws Exception {
        File directory = temporary.newFolder();
        ClipboardHistory history = new ClipboardHistory(directory, ClipboardHistory.DEFAULT_LIMIT);
        assertEquals(100, ClipboardHistory.DEFAULT_LIMIT);
        for (int i = 0; i < 105; i++) history.remember("clip " + i);
        ClipboardHistory restarted = new ClipboardHistory(directory, ClipboardHistory.DEFAULT_LIMIT);
        List<String> entries = restarted.list();
        assertEquals(100, entries.size());
        assertEquals("clip 104", entries.get(0));
        assertEquals("clip 5", entries.get(99));
        restarted.remember("clip 10");
        assertEquals(100, history.list().size());
        assertEquals("clip 10", history.list().get(0));
        assertEquals("clip 104", history.list().get(1));
        assertEquals(100, new HashSet<>(history.list()).size());
        entries.clear();
        assertEquals(100, restarted.list().size());
        assertArrayEquals(new String[] {"clipboard.bin"}, directory.list());
    }

    @Test public void unicodeNewlinesAndMaximumLengthRoundTrip() throws Exception {
        File directory = temporary.newFolder();
        ClipboardHistory history = new ClipboardHistory(directory, 3);
        String unicode = "你好\n第二行 😀 \t";
        String maximum = "中".repeat(QuickTextStore.MAX_TEXT_LENGTH - 2) + "😀";
        history.remember(unicode);
        history.remember(maximum);
        assertEquals(Arrays.asList(maximum, unicode), new ClipboardHistory(directory, 3).list());
    }

    @Test public void invalidTextNeverChangesExistingHistory() throws Exception {
        File directory = temporary.newFolder();
        ClipboardHistory history = new ClipboardHistory(directory, 3);
        history.remember("keep");
        File file = new File(directory, "clipboard.bin");
        byte[] original = Files.readAllBytes(file.toPath());
        for (String text : Arrays.asList("", " \n\t ", "\u3000", "\u00a0", null,
                "x".repeat(QuickTextStore.MAX_TEXT_LENGTH + 1), "\ud800", "\udc00")) {
            assertThrows(IOException.class, () -> history.remember(text));
            assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        }
    }

    @Test public void limitIncreaseAndDecreaseOnlyTrimOnExplicitRequestOrRemember() throws Exception {
        File directory = temporary.newFolder();
        File file = new File(directory, "clipboard.bin");
        ClipboardHistory higher = new ClipboardHistory(directory, 4);
        higher.remember("oldest");
        higher.remember("middle");
        higher.remember("newest");
        byte[] original = Files.readAllBytes(file.toPath());
        ClipboardHistory lower = new ClipboardHistory(directory, 1);
        assertEquals(Arrays.asList("newest"), lower.list());
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        assertEquals(Arrays.asList("newest", "middle", "oldest"), higher.list());
        lower.trimToLimit();
        assertEquals(Arrays.asList("newest"), higher.list());
        higher.remember("second");
        higher.remember("third");
        lower.remember("second");
        assertEquals(Arrays.asList("second"), higher.list());
        higher.remember("fourth");
        lower.remember("fifth");
        assertEquals(Arrays.asList("fifth"), higher.list());
    }

    @Test public void deletingAtLowerLimitPreservesAllOtherStoredEntries() throws Exception {
        File directory = temporary.newFolder();
        ClipboardHistory higher = new ClipboardHistory(directory, 5);
        for (String text : Arrays.asList("a", "b", "c", "d")) higher.remember(text);
        ClipboardHistory lower = new ClipboardHistory(directory, 1);
        lower.delete("d");
        assertEquals(Arrays.asList("c"), lower.list());
        assertEquals(Arrays.asList("c", "b", "a"), higher.list());
        lower.delete("a");
        assertEquals(Arrays.asList("c", "b"), higher.list());
        File file = new File(directory, "clipboard.bin");
        byte[] original = Files.readAllBytes(file.toPath());
        lower.delete("missing");
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        lower.clear();
        assertTrue(higher.list().isEmpty());
        assertTrue(new ClipboardHistory(directory, 1).list().isEmpty());
    }

    @Test public void configurableLimitAcceptsEndpointsAndRejectsOutsideRange() throws Exception {
        File directory = temporary.newFolder();
        assertEquals(1000, ClipboardHistory.HARD_LIMIT);
        assertTrue(new ClipboardHistory(directory, 1).list().isEmpty());
        assertTrue(new ClipboardHistory(directory, 1000).list().isEmpty());
        for (int limit : new int[] {Integer.MIN_VALUE, -1, 0, 1001, Integer.MAX_VALUE}) {
            assertThrows(IllegalArgumentException.class, () -> new ClipboardHistory(directory, limit));
        }
        assertThrows(IllegalArgumentException.class, () -> new ClipboardHistory(null, 1));
    }

    @Test public void thousandRecordsReadAtAnyLimitAndRememberEvictsOldest() throws Exception {
        File directory = temporary.newFolder();
        File file = new File(directory, "clipboard.bin");
        byte[][] texts = new byte[1000][];
        for (int i = 0; i < texts.length; i++) {
            texts[i] = ("clip " + i).getBytes(StandardCharsets.UTF_8);
        }
        byte[] original = record(0x434C5048, 1, 1000, texts);
        Files.write(file.toPath(), original);
        ClipboardHistory full = new ClipboardHistory(directory, 1000);
        assertEquals(1000, full.list().size());
        assertEquals(Arrays.asList("clip 0"), new ClipboardHistory(directory, 1).list());
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        full.remember("new");
        assertEquals(1000, full.list().size());
        assertEquals("new", full.list().get(0));
        assertEquals("clip 998", full.list().get(999));
        assertFalse(full.list().contains("clip 999"));
    }

    @Test public void instancesObserveEveryMutationWithoutStaleCopies() throws Exception {
        File directory = temporary.newFolder();
        ClipboardHistory one = new ClipboardHistory(directory, 5);
        ClipboardHistory two = new ClipboardHistory(directory, 5);
        one.remember("one");
        two.remember("two");
        assertEquals(Arrays.asList("two", "one"), one.list());
        one.delete("one");
        two.remember("three");
        assertEquals(Arrays.asList("three", "two"), one.list());
        two.clear();
        assertTrue(one.list().isEmpty());
    }

    @Test public void concurrentInstancesKeepBothWritersRecords() throws Exception {
        File directory = temporary.newFolder();
        ClipboardHistory one = new ClipboardHistory(directory, 100);
        ClipboardHistory two = new ClipboardHistory(directory, 100);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService writers = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = writers.submit(() -> {
                start.await();
                for (int i = 0; i < 10; i++) one.remember("one " + i);
                return null;
            });
            Future<?> second = writers.submit(() -> {
                start.await();
                for (int i = 0; i < 10; i++) two.remember("two " + i);
                return null;
            });
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
            List<String> entries = one.list();
            assertEquals(20, entries.size());
            for (int i = 0; i < 10; i++) {
                assertTrue(entries.contains("one " + i));
                assertTrue(entries.contains("two " + i));
            }
        } finally {
            writers.shutdownNow();
        }
    }

    @Test public void missingHistoryReadsAndTrimsWithoutCreatingFiles() throws Exception {
        File directory = new File(temporary.newFolder(), "history");
        ClipboardHistory history = new ClipboardHistory(directory, 100);
        assertTrue(history.list().isEmpty());
        history.trimToLimit();
        history.delete("missing");
        assertFalse(directory.exists());
    }

    @Test public void everyTruncationIsRejectedAndNeverOverwritten() throws Exception {
        File directory = temporary.newFolder();
        ClipboardHistory history = new ClipboardHistory(directory, 100);
        history.remember("你好\nclipboard 😀");
        File file = new File(directory, "clipboard.bin");
        byte[] original = Files.readAllBytes(file.toPath());
        for (int size = 0; size < original.length; size++) {
            byte[] truncated = Arrays.copyOf(original, size);
            Files.write(file.toPath(), truncated);
            assertRejectedWithoutReplacement(history, file, truncated);
        }
    }

    @Test public void badHeadersLengthsEncodingAndDuplicateRecordsAreRejected() throws Exception {
        File directory = temporary.newFolder();
        ClipboardHistory history = new ClipboardHistory(directory, 1);
        File file = new File(directory, "clipboard.bin");
        byte[] text = {65};
        byte[][] invalid = {
            record(0, 1, 1, text),
            record(0x51545854, 1, 1, text),
            record(0x434C5048, 2, 1, text),
            record(0x434C5048, 1, -1),
            record(0x434C5048, 1, 1001),
            record(0x434C5048, 1, 1, new byte[0]),
            record(0x434C5048, 1, 1, new byte[] {(byte) 0xc3, 0x28}),
            record(0x434C5048, 1, 1, new byte[] {(byte) 0xed, (byte) 0xa0, (byte) 0x80}),
            record(0x434C5048, 1, 1, new byte[] {32}),
            record(0x434C5048, 1, 2, text, text),
            record(0x434C5048, 1, 1, new byte[QuickTextStore.MAX_TEXT_LENGTH + 1]),
            record(0x434C5048, 1, 2, text, new byte[] {(byte) 0xff}),
            record(0x434C5048, 1, 0, text)
        };
        for (byte[] bytes : invalid) {
            Files.write(file.toPath(), bytes);
            assertRejectedWithoutReplacement(history, file, bytes);
        }
        for (byte lengthByte : new byte[] {0x7f, (byte) 0xff}) {
            byte[] oversizedLength = record(0x434C5048, 1, 1, text);
            Arrays.fill(oversizedLength, 12, 16, lengthByte);
            Files.write(file.toPath(), oversizedLength);
            assertRejectedWithoutReplacement(history, file, oversizedLength);
        }
        byte[] trailing = Arrays.copyOf(record(0x434C5048, 1, 1, text), 18);
        Files.write(file.toPath(), trailing);
        assertRejectedWithoutReplacement(history, file, trailing);
    }

    @Test public void aggregateByteLimitKeepsLastValidHistory() throws Exception {
        File directory = temporary.newFolder();
        File file = new File(directory, "clipboard.bin");
        ClipboardHistory history = new ClipboardHistory(directory, 1000);
        int count = (QuickTextStore.MAX_FILE_BYTES - 12)
                / (4 + QuickTextStore.MAX_TEXT_LENGTH * 3);
        try (DataOutputStream output = new DataOutputStream(Files.newOutputStream(file.toPath()))) {
            output.writeInt(0x434C5048);
            output.writeInt(1);
            output.writeInt(count);
            for (int i = 0; i < count; i++) {
                String prefix = Integer.toString(i);
                byte[] text = (prefix + "中".repeat(QuickTextStore.MAX_TEXT_LENGTH - prefix.length()))
                        .getBytes(StandardCharsets.UTF_8);
                output.writeInt(text.length);
                output.write(text);
            }
        }
        byte[] original = Files.readAllBytes(file.toPath());
        assertThrows(IOException.class,
                () -> history.remember("中".repeat(QuickTextStore.MAX_TEXT_LENGTH)));
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        assertEquals(count, history.list().size());
        assertTrue(file.length() <= QuickTextStore.MAX_FILE_BYTES);
    }

    @Test public void oversizedFileIsRejectedWithoutReadingItsContents() throws Exception {
        File directory = temporary.newFolder();
        File file = new File(directory, "clipboard.bin");
        try (RandomAccessFile output = new RandomAccessFile(file, "rw")) {
            output.setLength(QuickTextStore.MAX_FILE_BYTES + 1L);
        }
        ClipboardHistory history = new ClipboardHistory(directory, 100);
        assertThrows(IOException.class, history::list);
        assertThrows(IOException.class, () -> history.remember("new"));
        assertThrows(IOException.class, () -> history.delete("old"));
        assertThrows(IOException.class, history::clear);
        assertThrows(IOException.class, history::trimToLimit);
        assertEquals(QuickTextStore.MAX_FILE_BYTES + 1L, file.length());
    }

    @Test public void phraseAndClipboardFilesAreIndependent() throws Exception {
        File directory = temporary.newFolder();
        QuickTextStore phrases = new QuickTextStore(directory);
        ClipboardHistory history = new ClipboardHistory(directory, 100);
        phrases.add("phrase");
        File phraseFile = new File(directory, "phrases.bin");
        byte[] original = Files.readAllBytes(phraseFile.toPath());
        history.remember("clipboard");
        history.clear();
        assertArrayEquals(original, Files.readAllBytes(phraseFile.toPath()));
        assertEquals("phrase", phrases.list().get(0).text);
        File clipboardFile = new File(directory, "clipboard.bin");
        Files.write(clipboardFile.toPath(), original);
        assertRejectedWithoutReplacement(history, clipboardFile, original);
    }

    @Test public void failedDirectoryCreationDoesNotReplaceExistingFile() throws Exception {
        File parent = temporary.newFile();
        byte[] original = {1, 2, 3};
        Files.write(parent.toPath(), original);
        ClipboardHistory history = new ClipboardHistory(new File(parent, "history"), 100);
        assertThrows(IOException.class, () -> history.remember("new"));
        assertArrayEquals(original, Files.readAllBytes(parent.toPath()));
    }

    @Test public void batchDeletionPreservesNewAndHiddenRecordsAfterRestart() throws Exception {
        File directory = temporary.newFolder();
        ClipboardHistory history = new ClipboardHistory(directory, 5);
        for (String text : Arrays.asList("old", "Aa", "BB", "selected")) history.remember(text);
        ClipboardHistory limited = new ClipboardHistory(directory, 1);
        history.remember("new");
        assertEquals(2, limited.deleteAll(new HashSet<>(Arrays.asList("Aa", "selected", "missing"))));
        assertEquals(Arrays.asList("new", "BB", "old"), new ClipboardHistory(directory, 5).list());
    }

    private static void assertRejectedWithoutReplacement(ClipboardHistory history, File file,
            byte[] expected) throws Exception {
        assertThrows(IOException.class, history::list);
        assertThrows(IOException.class, () -> history.remember("new"));
        assertThrows(IOException.class, () -> history.delete("old"));
        assertThrows(IOException.class, history::clear);
        assertThrows(IOException.class, history::trimToLimit);
        assertThrows(IOException.class, () -> history.deleteAll(java.util.Collections.singleton("old")));
        assertArrayEquals(expected, Files.readAllBytes(file.toPath()));
    }

    private static byte[] record(int magic, int version, int count, byte[]... texts) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(magic);
            output.writeInt(version);
            output.writeInt(count);
            for (byte[] text : texts) {
                output.writeInt(text.length);
                output.write(text);
            }
        }
        return bytes.toByteArray();
    }
}
