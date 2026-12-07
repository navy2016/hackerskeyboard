package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.junit.Test;

public class PinyinEngineTest {
    private static final String SMALL_DICTIONARY =
            "ni\t你\t1000\n"
            + "ni\t尼\t10\n"
            + "hao\t好\t800\n"
            + "ni'hao\t你好\t500\n"
            + "zhong'guo\t中国\t900\n"
            + "xian\t先\t1000\n"
            + "xi'an\t西安\t200\n"
            + "nv\t女\t100\n"
            + "lv\t绿\t100\n";

    private static byte[] realAsset() throws IOException {
        Path asset = Path.of("src/main/assets/pinyin/dictionary.tsv.gz");
        if (!Files.isRegularFile(asset)) {
            asset = Path.of("app/src/main/assets/pinyin/dictionary.tsv.gz");
        }
        return Files.readAllBytes(asset);
    }

    private static PinyinEngine smallEngine() throws IOException {
        return PinyinEngine.load(new ByteArrayInputStream(gzip(
                SMALL_DICTIONARY.getBytes(StandardCharsets.UTF_8))));
    }

    private static byte[] gzip(byte[] bytes) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (GZIPOutputStream stream = new GZIPOutputStream(output)) {
            stream.write(bytes);
        }
        return output.toByteArray();
    }

    private static boolean contains(List<PinyinEngine.Candidate> candidates,
            String text, int consumed) {
        for (PinyinEngine.Candidate candidate : candidates) {
            if (candidate.text.equals(text) && candidate.consumed == consumed) return true;
        }
        return false;
    }

    private static void rejects(byte[] compressed) throws Exception {
        try {
            PinyinEngine.load(new ByteArrayInputStream(compressed));
            fail("Expected IOException for malformed dictionary");
        } catch (IOException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test public void exactWordsFollowFrequencyAndPreserveConsumption() throws Exception {
        PinyinEngine engine = smallEngine();
        assertEquals("你", engine.suggest("ni", 64).get(0).text);
        assertEquals("你好", engine.suggest("nihao", 64).get(0).text);
        assertTrue(contains(engine.suggest("nihao", 64), "你好", 5));
        assertTrue(contains(engine.suggest("zhongguo", 64), "中国", 8));
        assertEquals("尼", engine.suggest("ni", 64).get(1).text);
    }

    @Test public void apostrophesDisambiguateSyllablesAndCountAsInput() throws Exception {
        PinyinEngine engine = smallEngine();
        assertEquals("先", engine.suggest("xian", 64).get(0).text);
        List<PinyinEngine.Candidate> separated = engine.suggest("xi'an", 64);
        assertTrue(contains(separated, "西安", 5));
        assertFalse(contains(separated, "先", 5));
        assertTrue(contains(engine.suggest("ni'hao", 64), "你好", 6));
        assertTrue(contains(engine.suggest("ni'hao", 64), "你", 3));
        assertTrue(contains(engine.suggest("ni'", 64), "你", 3));
        assertTrue(contains(engine.suggest("xi'an'", 64), "西安", 6));
    }

    @Test public void vRepresentsUmlautAndPrefixesCanComplete() throws Exception {
        PinyinEngine engine = smallEngine();
        assertTrue(contains(engine.suggest("nv", 64), "女", 2));
        assertTrue(contains(engine.suggest("lv", 64), "绿", 2));
        assertTrue(contains(engine.suggest("niha", 64), "你好", 4));
        assertTrue(contains(engine.suggest("ni'ha", 64), "你好", 5));
        assertTrue(contains(engine.suggest("nihaozhongg", 64), "你好中国", 11));
    }

    @Test public void beamComposesWordsAndOffersSelectableFirstSegments() throws Exception {
        PinyinEngine engine = smallEngine();
        List<PinyinEngine.Candidate> candidates = engine.suggest("nihaozhongguo", 64);
        assertEquals("你好中国", candidates.get(0).text);
        assertTrue(contains(candidates, "你好中国", 13));
        assertTrue(contains(candidates, "你好", 5));
        assertTrue(contains(candidates, "你", 2));
        List<PinyinEngine.Candidate> separated = engine.suggest("ni'hao'zhongguo", 64);
        assertTrue(contains(separated, "你好中国", 15));
        assertTrue(contains(separated, "你好", 7));
        assertTrue(contains(separated, "你", 3));
    }

    @Test public void invalidInputAndNonpositiveLimitsAreEmpty() throws Exception {
        PinyinEngine engine = smallEngine();
        for (String invalid : new String[]{null, "", "'", "'ni", "ni''hao", "ni hao",
                "Nihao", "ni3hao", "nü", "你好", "ni/hao", "ni\nhao", "a".repeat(65)}) {
            assertTrue(String.valueOf(invalid), engine.suggest(invalid, 64).isEmpty());
        }
        assertTrue(engine.suggest("ni", 0).isEmpty());
        assertTrue(engine.suggest("ni", -1).isEmpty());
        assertTrue(engine.suggest("zzzzzz", 64).isEmpty());
        assertEquals(1, engine.suggest("ni", 1).size());
    }

    @Test(timeout = 5000) public void longCompositionAndResultsStayBounded() throws Exception {
        PinyinEngine engine = smallEngine();
        String input = "ni".repeat(32);
        List<PinyinEngine.Candidate> candidates = engine.suggest(input, Integer.MAX_VALUE);
        assertTrue(contains(candidates, "你".repeat(32), PinyinEngine.MAX_INPUT_LENGTH));
        assertTrue(candidates.size() <= 64);
        for (PinyinEngine.Candidate candidate : candidates) {
            assertTrue(candidate.consumed > 0 && candidate.consumed <= input.length());
        }
        StringBuilder dictionary = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            dictionary.append("ni\t").append((char) (0x4e00 + i)).append('\t')
                    .append(i + 1).append('\n');
        }
        PinyinEngine many = PinyinEngine.load(new ByteArrayInputStream(gzip(
                dictionary.toString().getBytes(StandardCharsets.UTF_8))));
        assertEquals(64, many.suggest("ni", 1000).size());
        assertEquals(String.valueOf((char) (0x4e00 + 99)), many.suggest("ni", 64).get(0).text);
    }

    @Test public void dictionariesAreStrictAndBounded() throws Exception {
        for (String invalid : new String[]{"", "\n", "ni\t你\n", "ni\t你\t1\textra\n",
                "'ni\t你\t1\n", "ni'\t你\t1\n", "ni''hao\t你好\t1\n",
                "abcdefg\t你\t1\n", "nü\t女\t1\n", "ni\t\t1\n",
                "ni\t你 好\t1\n", "ni\t你\r\t1\n", "ni\t你\tNaN\n",
                "ni\t你\tInfinity\n", "ni\t你\t-1\n", "ni\t你\t0\n",
                "ni\t你\t1e3\n", "ni\t你\t1000000000001\n",
                "ni\t" + "你".repeat(33) + "\t1\n", "a".repeat(513)}) {
            rejects(gzip(invalid.getBytes(StandardCharsets.UTF_8)));
        }
        rejects(gzip(new byte[]{(byte) 0xc3, (byte) 0x28}));
        rejects(new byte[]{1, 2, 3});
        byte[] truncated = gzip(SMALL_DICTIONARY.getBytes(StandardCharsets.UTF_8));
        rejects(java.util.Arrays.copyOf(truncated, truncated.length - 4));
        byte[] corrupt = gzip(SMALL_DICTIONARY.getBytes(StandardCharsets.UTF_8));
        corrupt[corrupt.length - 8] ^= 1;
        rejects(corrupt);
        rejects(gzip("ni\t你\t1\n".repeat(100001).getBytes(StandardCharsets.UTF_8)));
        try {
            PinyinEngine.load(null);
            fail("Null dictionary must fail");
        } catch (IOException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test public void oversizedGzipHeaderIsRejectedBeforeDecompression() throws Exception {
        byte[] header = new byte[8 * 1024 * 1024 + 1];
        java.util.Arrays.fill(header, (byte) 'a');
        byte[] fixed = new byte[]{0x1f, (byte) 0x8b, 8, 8, 0, 0, 0, 0, 0, 0};
        System.arraycopy(fixed, 0, header, 0, fixed.length);
        header[header.length - 1] = 0;
        try {
            PinyinEngine.load(new ByteArrayInputStream(header));
            fail("Oversized gzip filename must fail");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("too large"));
        }
    }

    @Test public void loaderClosesOwnedStreamOnSuccessAndFailure() throws Exception {
        TrackingInputStream good = new TrackingInputStream(gzip(
                SMALL_DICTIONARY.getBytes(StandardCharsets.UTF_8)));
        PinyinEngine.load(good);
        assertTrue(good.closed);
        TrackingInputStream bad = new TrackingInputStream(new byte[]{0});
        try {
            PinyinEngine.load(bad);
            fail("Malformed gzip must fail");
        } catch (IOException expected) {
            assertTrue(bad.closed);
        }
    }

    @Test(timeout = 5000) public void realAssetShortAndMaximumInputBudget() throws Exception {
        PinyinEngine engine = PinyinEngine.load(new ByteArrayInputStream(realAsset()));
        for (char letter = 'a'; letter <= 'z'; letter++) {
            List<PinyinEngine.Candidate> candidates = engine.suggest(String.valueOf(letter), 64);
            assertTrue(candidates.size() <= 64);
            for (PinyinEngine.Candidate candidate : candidates) {
                assertEquals(1, candidate.consumed);
            }
        }
        for (String input : new String[]{"ni".repeat(32), "a".repeat(64),
                "shi".repeat(21) + "s", "zhongguo".repeat(8)}) {
            List<PinyinEngine.Candidate> candidates = engine.suggest(input, 64);
            assertTrue(candidates.size() <= 64);
            for (PinyinEngine.Candidate candidate : candidates) {
                assertTrue(candidate.consumed > 0 && candidate.consumed <= 64);
            }
        }
    }

    @Test(timeout = 5000) public void realAssetHasPinnedContentAndUsefulCandidates() throws Exception {
        byte[] bytes = realAsset();
        byte[] uncompressed;
        try (InputStream stream = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            uncompressed = stream.readAllBytes();
        }
        assertEquals(55320, new String(uncompressed, StandardCharsets.UTF_8).lines().count());
        StringBuilder digest = new StringBuilder();
        for (byte value : MessageDigest.getInstance("SHA-256").digest(uncompressed)) {
            digest.append(String.format("%02x", value & 0xff));
        }
        assertEquals("eac2bbf2062c30854d05e55a5d4cac3d26a2e18c1ddd5b9dc453f7c54cf5bc58",
                digest.toString());
        PinyinEngine engine = PinyinEngine.load(new ByteArrayInputStream(bytes));
        assertEquals("你好", engine.suggest("nihao", 64).get(0).text);
        assertEquals("中国", engine.suggest("zhongguo", 64).get(0).text);
        assertTrue(contains(engine.suggest("xian", 64), "先", 4));
        assertTrue(contains(engine.suggest("xi'an", 64), "西安", 5));
        assertFalse(contains(engine.suggest("xi'an", 64), "先", 5));
        assertTrue(contains(engine.suggest("nv", 64), "女", 2));
        assertTrue(contains(engine.suggest("lv", 64), "绿", 2));
        assertTrue(contains(engine.suggest("niha", 64), "你好", 4));
        assertTrue(contains(engine.suggest("nihaozhongguo", 64), "你好中国", 13));
        assertTrue(contains(engine.suggest("ni'hao'zhongguo", 64), "你好", 7));
    }

    private static final class TrackingInputStream extends ByteArrayInputStream {
        boolean closed;

        TrackingInputStream(byte[] bytes) {
            super(bytes);
        }

        @Override public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
