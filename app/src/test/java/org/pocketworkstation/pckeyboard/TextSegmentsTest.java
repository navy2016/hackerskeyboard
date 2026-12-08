package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class TextSegmentsTest {
    @Test public void mixedChineseLatinAndNumbersKeepOriginalSpans() {
        String source = "  星河 hello 2048，世界！";
        assertEquals(Arrays.asList("星", "河", "hello", "2048", "，", "世", "界", "！"), texts(source));
        List<TextSegments.Segment> segments = TextSegments.split(source);
        assertEquals(2, segments.get(0).start);
        assertEquals(3, segments.get(0).end);
        assertEquals(source.length(), segments.get(segments.size() - 1).end);
    }

    @Test public void urlsAndEmailStayWholeBesideChinesePunctuation() {
        String source = "看 https://example.test/a?q=12&lang=zh，邮件 demo+note@example.test。www.example.test/path";
        assertEquals(Arrays.asList("看", "https://example.test/a?q=12&lang=zh", "，", "邮", "件",
                "demo+note@example.test", "。", "www.example.test/path"), texts(source));
    }

    @Test public void balancedUrlParenthesesAreKeptButOutsidePunctuationIsSeparate() {
        assertEquals(Arrays.asList("(", "https://example.test/a_(b)", ")", "."),
                texts("(https://example.test/a_(b))."));
        assertEquals(Arrays.asList("https://example.test/中文", "！"),
                texts("https://example.test/中文！"));
    }

    @Test public void combiningMarksAndSupplementaryChineseAreNotBroken() {
        assertEquals(Arrays.asList("Cafe\u0301", "\ud840\udc00", "文"), texts("Cafe\u0301 \ud840\udc00文"));
    }

    @Test public void emojiSkinTonesFamiliesFlagsAndKeycapsStayWhole() {
        String family = "👩‍👩‍👧‍👦";
        String toned = "👍🏽";
        String flag = "🇨🇳";
        String keycap = "1️⃣";
        assertEquals(Arrays.asList("😀", family, toned, flag, keycap, "23", "🏳️‍🌈"),
                texts("😀" + family + toned + flag + keycap + "23🏳️‍🌈"));
        assertEquals(Arrays.asList("12", "3️⃣", "4"), texts("123️⃣4"));
    }

    @Test public void forwardAndReverseRangesSelectSameInclusiveSpan() {
        assertArrayEquals(new boolean[]{false, true, true, true, false}, TextSegments.range(5, 1, 3));
        assertArrayEquals(TextSegments.range(5, 1, 3), TextSegments.range(5, 3, 1));
        assertArrayEquals(new boolean[]{false, true, false}, TextSegments.range(3, 1, 1));
    }

    @Test public void forwardAndReverseDragsSelectAndPreserveOutsideState() {
        boolean[] before = {true, false, false, false, false, true};
        boolean[] expected = {true, true, true, true, false, true};
        assertArrayEquals(expected, TextSegments.dragSelection(before, 1, 3));
        assertArrayEquals(expected, TextSegments.dragSelection(before, 3, 1));
        assertArrayEquals(new boolean[]{true, false, true, false, false, true},
                TextSegments.dragSelection(before, 2, 2));
    }

    @Test public void forwardAndReverseDragsDeselectAndPreserveOutsideState() {
        boolean[] before = {true, true, false, true, false, true};
        boolean[] expected = {true, false, false, false, false, true};
        assertArrayEquals(expected, TextSegments.dragSelection(before, 1, 3));
        assertArrayEquals(expected, TextSegments.dragSelection(before, 3, 1));
        assertArrayEquals(new boolean[]{true, false, false, true, false, true},
                TextSegments.dragSelection(before, 1, 1));
    }

    @Test public void dragDirectionUsesOriginalAnchorAndDoesNotMutateInput() {
        boolean[] before = {true, false, true, false, true};
        boolean[] original = before.clone();
        boolean[] expanded = TextSegments.dragSelection(before, 1, 4);
        assertArrayEquals(new boolean[]{true, true, true, true, true}, expanded);
        assertArrayEquals(new boolean[]{true, true, true, false, true},
                TextSegments.dragSelection(before, 1, 2));
        assertArrayEquals(new boolean[]{true, false, false, false, false},
                TextSegments.dragSelection(before, 4, 1));
        assertArrayEquals(original, before);
        assertNotSame(before, expanded);
        expanded[0] = false;
        assertArrayEquals(original, before);
    }

    @Test public void invalidDragSelectionsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> TextSegments.dragSelection(null, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.dragSelection(new boolean[0], 0, 0));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.dragSelection(new boolean[257], 0, 1));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.dragSelection(new boolean[2], -1, 1));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.dragSelection(new boolean[2], 0, -1));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.dragSelection(new boolean[2], 2, 1));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.dragSelection(new boolean[2], 0, 2));
        boolean[] full = TextSegments.dragSelection(new boolean[256], 0, 255);
        for (boolean value : full) assertTrue(value);
    }

    @Test public void adjacentSelectionsPreserveOriginalWhitespaceAndPunctuation() {
        String source = "start 中，\t\n文 end";
        List<TextSegments.Segment> segments = TextSegments.split(source);
        assertEquals("中，\t\n文", TextSegments.selectedText(source, segments, TextSegments.range(5, 1, 3)));
        assertEquals("start 中", TextSegments.selectedText(source, segments, TextSegments.range(5, 0, 1)));
    }

    @Test public void selectedEnglishRangeKeepsTabsNewlinesAndRepeatedSpaces() {
        String source = "outside alpha  \t beta\n gamma outside";
        List<TextSegments.Segment> segments = TextSegments.split(source);
        assertEquals("alpha  \t beta\n gamma", TextSegments.selectedText(source, segments,
                TextSegments.range(5, 1, 3)));
    }

    @Test public void selectAllPreservesLeadingTrailingAndUnicodeSpaces() {
        String source = "\u3000 hello\t世 界\n\u00a0";
        List<TextSegments.Segment> segments = TextSegments.split(source);
        assertEquals(source, TextSegments.selectedText(source, segments,
                TextSegments.range(segments.size(), 0, segments.size() - 1)));
    }

    @Test public void disjointSelectionDoesNotIncludeUnselectedTextOrInventSpaces() {
        String source = "alpha, beta 中";
        List<TextSegments.Segment> segments = TextSegments.split(source);
        assertEquals("alpha中", TextSegments.selectedText(source, segments,
                new boolean[]{true, false, false, true}));
        assertEquals("", TextSegments.selectedText(source, segments, new boolean[segments.size()]));
    }

    @Test public void segmentLimitMergesEntireRemainderWithoutLosingTail() {
        String source = "中".repeat(260) + "\t tail 😀\n";
        List<TextSegments.Segment> segments = TextSegments.split(source);
        assertEquals(TextSegments.MAX_SEGMENTS, segments.size());
        TextSegments.Segment last = segments.get(segments.size() - 1);
        assertEquals(255, last.start);
        assertEquals(source.length(), last.end);
        assertEquals("中".repeat(5) + "\t tail 😀\n", last.text(source));
        assertEquals(source, TextSegments.selectedText(source, segments,
                TextSegments.range(segments.size(), 0, segments.size() - 1)));
    }

    @Test public void mergeBoundaryDoesNotSplitSurrogateOrEmojiSequence() {
        String source = "文".repeat(255) + "👩‍💻 tail";
        List<TextSegments.Segment> segments = TextSegments.split(source);
        assertEquals(256, segments.size());
        assertEquals("👩‍💻 tail", segments.get(255).text(source));
    }

    @Test public void lengthLimitAllowsExactBoundaryAndRejectsOversizedInputInFull() {
        String source = "x".repeat(8190) + "😀";
        List<TextSegments.Segment> segments = TextSegments.split(source);
        assertEquals(2, segments.size());
        assertEquals(8192, segments.get(1).end);
        assertEquals(source, TextSegments.selectedText(source, segments, new boolean[]{true, true}));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.split(source + "x"));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.split("中".repeat(8193)));
    }

    @Test public void invalidUnicodeAndSelectionBoundsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> TextSegments.split("\ud800"));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.split("a\udc00"));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.split(null));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.range(2, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.range(2, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.range(257, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> TextSegments.selectedText("ab",
                TextSegments.split("ab"), new boolean[0]));
    }

    @Test public void emptyAndWhitespaceOnlyTextProduceNoChips() {
        assertTrue(TextSegments.split("").isEmpty());
        assertTrue(TextSegments.split(" \t\n\u3000\u00a0").isEmpty());
        assertEquals("", TextSegments.selectedText("", TextSegments.split(""), new boolean[0]));
    }

    private static List<String> texts(String source) {
        List<String> result = new ArrayList<>();
        for (TextSegments.Segment segment : TextSegments.split(source)) result.add(segment.text(source));
        return result;
    }
}
