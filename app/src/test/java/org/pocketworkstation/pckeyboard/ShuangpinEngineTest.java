package org.pocketworkstation.pckeyboard;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPOutputStream;

public class ShuangpinEngineTest {
    private static PinyinEngine engine(String dictionary) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream output = new GZIPOutputStream(bytes)) {
            output.write(dictionary.getBytes(StandardCharsets.UTF_8));
        }
        return PinyinEngine.load(new ByteArrayInputStream(bytes.toByteArray()));
    }

    private static PinyinEngine small() throws Exception {
        return engine("ni\t你\t1000\nhao\t好\t800\nni'hao\t你好\t500\n"
                + "zhong'guo\t中国\t900\nxi'an\t西安\t200\nxian\t先\t1000\n"
                + "nv\t女\t100\nlv\t绿\t100\nlue\t略\t90\njue\t绝\t90\n"
                + "ju\t居\t80\nling\t灵\t80\nshuang\t双\t80\npin\t拼\t80\n"
                + "a\t啊\t50\nai\t爱\t50\nn\t嗯\t1\nm\t呒\t1\nng\t唔\t1\nhng\t哼\t1\n"
                + "lo\t咯\t2\nluo\t落\t80\n");
    }

    private static void contains(PinyinEngine engine, String input, String text, int consumed) {
        assertTrue(engine.scheme() + " " + input + " -> " + text + " / " + consumed,
                engine.suggest(input, 64).stream().anyMatch(c -> c.text.equals(text) && c.consumed == consumed));
    }

    @Test public void wordCompositionPartialChoicesAndSeparatorsConsumeRawKeys() throws Exception {
        PinyinEngine full = small();
        for (ShuangpinScheme scheme : ShuangpinScheme.values()) {
            if (scheme == ShuangpinScheme.FULL) continue;
            PinyinEngine view = full.forScheme(scheme);
            String hello = scheme.encode("ni") + scheme.encode("hao");
            String china = scheme.encode("zhong") + scheme.encode("guo");
            contains(view, hello, "你好", 4);
            contains(view, hello + china, "你好中国", 8);
            contains(view, hello + china, "你好", 4);
            contains(view, hello + china, "你", 2);
            contains(view, "ni'" + hello.substring(2), "你", 3);
            contains(view, "ni'" + hello.substring(2) + "'", "你好", 6);
            contains(view, hello.toUpperCase(java.util.Locale.ROOT), "你好", 4);
            contains(view, "n", "你", 1);
            contains(view, "ni" + hello.charAt(2), "你好", 3);
            contains(view, "lo", "落", 2);
            contains(view, "lo", "咯", 2);
            assertFalse(view.suggest(hello, 64).stream().anyMatch(c -> c.consumed == 1));
            PinyinComposition composition = new PinyinComposition();
            composition.setScheme(scheme);
            for (char c : (hello + china).toCharArray()) assertTrue(composition.append(c));
            composition.update(view.suggest(composition.text(), 64));
            int index = -1;
            for (int i = 0; i < composition.size(); i++) if (composition.candidates().get(i).text.equals("你好")
                    && composition.candidates().get(i).consumed == 4) index = i;
            assertTrue(index >= 0);
            assertEquals("你好", composition.choose(index));
            assertEquals(china, composition.text());
        }
        contains(full, "nihao", "你好", 5);
    }

    @Test public void independentReferenceSyllablesRetrieveTheirDictionaryEntries() throws Exception {
        StringBuilder dictionary = new StringBuilder();
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/shuangpin-reference.tsv"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\t");
                rows.add(fields);
                dictionary.append(fields[0]).append('\t').append((char) (0x4e00 + rows.size())).append("\t100\n");
            }
        }
        PinyinEngine full = engine(dictionary.toString());
        for (int layout = 1; layout <= 3; layout++) {
            PinyinEngine view = full.forScheme(ShuangpinScheme.values()[layout]);
            for (int row = 0; row < rows.size(); row++) {
                String syllable = rows.get(row)[0];
                String key = view.scheme().encode(syllable);
                contains(view, key, String.valueOf((char) (0x4e01 + row)), key.length());
            }
        }
    }

    @Test public void microsoftAliasesAndSemicolonsDoNotUseFullPinyinLengths() throws Exception {
        PinyinEngine view = small().forScheme(ShuangpinScheme.MICROSOFT);
        contains(view, "l;", "灵", 2);
        contains(view, "ly", "绿", 2);
        contains(view, "lv", "略", 2);
        contains(view, "lt", "略", 2);
        contains(view, "jt", "绝", 2);
        contains(view, "jv", "绝", 2);
        contains(view, "ju", "居", 2);
        contains(view, "jy", "居", 2);
        contains(view, "l;'ni", "灵你", 5);
        contains(view, "l;'ni", "灵", 3);
        contains(view, "n'ni", "嗯你", 4);
        contains(view, "hng", "哼", 3);
        for (String bad : new String[] {"'", "'ni", "ni''", "b'", ";", ";l", "ni;", "l;;", "ni3", "n i", "你", "a".repeat(65)}) {
            assertTrue(bad, view.suggest(bad, 64).isEmpty());
        }
        assertTrue(small().forScheme(ShuangpinScheme.FLYPY).suggest("l;", 64).isEmpty());
    }

    @Test(timeout = 10000) public void realDictionaryAndSixtyFourRawKeysStayBounded() throws Exception {
        Path asset = Path.of("src/main/assets/pinyin/dictionary.pydict");
        if (!Files.exists(asset)) asset = Path.of("app/src/main/assets/pinyin/dictionary.pydict");
        PinyinEngine full;
        try (java.io.InputStream input = Files.newInputStream(asset)) { full = PinyinEngine.load(input); }
        for (ShuangpinScheme scheme : ShuangpinScheme.values()) {
            if (scheme == ShuangpinScheme.FULL) continue;
            long start = System.nanoTime();
            PinyinEngine view = full.forScheme(scheme);
            contains(view, scheme.encode("ni") + scheme.encode("hao"), "你好", 4);
            contains(view, scheme.encode("zhong") + scheme.encode("guo"), "中国", 4);
            contains(view, scheme.encode("xi") + "'" + scheme.encode("an"), "西安", 5);
            contains(view, scheme.encode("nv"), "女", 2);
            String longInput = scheme.encode("shuang").repeat(32);
            contains(view, longInput, "双".repeat(32), 64);
            for (int repeat = 0; repeat < 10; repeat++) {
                for (String input : new String[] {"n", "b", "ni", longInput, longInput.substring(1)}) {
                    List<PinyinEngine.Candidate> results = view.suggest(input, Integer.MAX_VALUE);
                    assertTrue(results.size() <= 64);
                    for (PinyinEngine.Candidate candidate : results) {
                        assertTrue(candidate.consumed > 0 && candidate.consumed <= input.length());
                    }
                }
            }
            System.out.println(scheme + " index and queries ms=" + (System.nanoTime() - start) / 1000000);
        }
    }
}
