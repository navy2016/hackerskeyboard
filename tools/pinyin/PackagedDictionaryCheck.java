package org.pocketworkstation.pckeyboard;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class PackagedDictionaryCheck {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected APK path");
        byte[] packaged;
        try (ZipFile apk = new ZipFile(args[0])) {
            ZipEntry entry = apk.getEntry("assets/pinyin/dictionary.pydict");
            if (entry == null) throw new IllegalStateException("APK is missing the runtime pinyin asset");
            if (entry.getSize() <= 0 || entry.getSize() > 8 * 1024 * 1024) {
                throw new IllegalStateException("Unexpected packaged dictionary size");
            }
            try (java.io.InputStream input = apk.getInputStream(entry)) {
                packaged = input.readAllBytes();
            }
        }
        byte[] source = Files.readAllBytes(Path.of("app/src/main/assets/pinyin/dictionary.pydict"));
        if (!Arrays.equals(source, packaged)) {
            throw new IllegalStateException("Android packaging changed dictionary content");
        }
        if (packaged.length < 2 || (packaged[0] & 255) != 0x1f || (packaged[1] & 255) != 0x8b) {
            throw new IllegalStateException("Packaged dictionary lost its gzip header");
        }
        PinyinEngine engine = PinyinEngine.load(new ByteArrayInputStream(packaged));
        check(engine, "nihao", "你好");
        check(engine, "zhongguo", "中国");
        check(engine, "xi'an", "西安");
        check(engine, "nv", "女");
        for (ShuangpinScheme scheme : ShuangpinScheme.values()) {
            if (scheme == ShuangpinScheme.FULL) continue;
            long started = System.nanoTime();
            PinyinEngine view = engine.forScheme(scheme);
            String hello = scheme.encode("ni") + scheme.encode("hao");
            check(view, hello, "你好");
            check(view, scheme.encode("zhong") + scheme.encode("guo"), "中国");
            check(view, scheme.encode("xi") + "'" + scheme.encode("an"), "西安");
            check(view, scheme.encode("nv"), "女");
            check(view, scheme.encode("shuang").repeat(32), "双".repeat(32));
            if (view.suggest(hello, 64).stream().noneMatch(c -> c.text.equals("你") && c.consumed == 2)) {
                throw new IllegalStateException("Wrong raw-key partial consumption: " + scheme);
            }
            long elapsed = (System.nanoTime() - started) / 1000000;
            if (elapsed > 5000) throw new IllegalStateException("Unbounded scheme index/query time: " + scheme);
            System.out.println("Packaged " + scheme + " dictionary verified, index and queries ms=" + elapsed);
        }
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(packaged);
        StringBuilder hex = new StringBuilder();
        for (byte value : digest) hex.append(String.format("%02x", value & 255));
        System.out.println("Packaged pinyin dictionary verified: " + hex);
        System.out.println("APK dictionary loads successfully and produces Chinese candidates");
    }

    private static void check(PinyinEngine engine, String input, String expected) {
        List<PinyinEngine.Candidate> candidates = engine.suggest(input, 64);
        for (PinyinEngine.Candidate candidate : candidates) {
            if (candidate.text.equals(expected) && candidate.consumed == input.length()) return;
        }
        throw new IllegalStateException("Packaged dictionary failed known candidate: " + input);
    }
}
