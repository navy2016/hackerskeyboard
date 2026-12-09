package org.pocketworkstation.pckeyboard;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;

public class TextStripLayoutTest {
    @Test public void longStripOnlyMaterializesTheViewportAndStillReachesEveryFragment() {
        int[] widths = new int[TextSegments.MAX_SEGMENTS];
        Arrays.fill(widths, 40);
        TextStripLayout layout = new TextStripLayout(widths, 6, 4);
        boolean[] visited = new boolean[widths.length];
        for (int scroll = 0; scroll < layout.width; scroll += 120) {
            int first = layout.first(Math.max(0, scroll - 48));
            int end = layout.end(scroll + 360 + 48);
            assertTrue(end - first <= 11);
            for (int i = first; i < end; i++) visited[i] = true;
        }
        for (boolean value : visited) assertTrue(value);
        assertEquals(256, layout.end(layout.width));
    }

    @Test public void mixedWidthsPaddingGapsAndExactEdgesHaveNoPhantomChips() {
        TextStripLayout layout = new TextStripLayout(new int[]{40, 260, 63}, 6, 4);
        assertArrayEquals(new int[]{4, 50, 316}, layout.starts);
        assertArrayEquals(new int[]{44, 310, 379}, layout.ends);
        assertEquals(383, layout.width);
        assertEquals(0, layout.first(43));
        assertEquals(1, layout.first(44));
        assertEquals(1, layout.end(50));
        assertEquals(2, layout.end(51));
        assertEquals(3, layout.first(379));
        assertEquals(3, layout.end(1000));
        TextStripLayout empty = new TextStripLayout(new int[0], 6, 4);
        assertEquals(0, empty.first(0));
        assertEquals(0, empty.end(360));
    }

    @Test public void viewportIndicesAlwaysMapBackToCompleteUnicodeFragments() {
        String source = "虚构".repeat(200) + " 😀 https://example.invalid/item";
        List<TextSegments.Segment> parts = TextSegments.split(source);
        assertEquals(TextSegments.MAX_SEGMENTS, parts.size());
        int[] widths = new int[parts.size()];
        Arrays.fill(widths, 40);
        widths[widths.length - 1] = 260;
        TextStripLayout layout = new TextStripLayout(widths, 6, 4);
        int last = layout.end(layout.width) - 1;
        assertEquals(source.substring(parts.get(last).start), parts.get(last).text(source));
        boolean[] all = new boolean[parts.size()];
        Arrays.fill(all, true);
        assertEquals(source, TextSegments.selectedText(source, parts, all));
    }
}
