package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PopupSymbolsTest {
    @Test public void preservesTypedOrderAndDuplicates() {
        assertEquals(Arrays.asList("！", "？", "，", "！", "。"), PopupSymbols.parse("！？，！。", false));
        assertEquals(Arrays.asList("?", "!", ";", ","), PopupSymbols.resolve("?!;,", true, true));
    }

    @Test public void commaReservesFirstCellAndPeriodCanUseAllFourteen() {
        assertEquals(13, PopupSymbols.parse("!".repeat(13), true).size());
        assertThrows(IllegalArgumentException.class, () -> PopupSymbols.parse("!".repeat(14), true));
        assertEquals(14, PopupSymbols.parse("!".repeat(14), false).size());
        assertThrows(IllegalArgumentException.class, () -> PopupSymbols.parse("!".repeat(15), false));
        assertEquals(1, PopupSymbols.rows(7));
        assertEquals(2, PopupSymbols.rows(8));
        assertEquals(2, PopupSymbols.rows(14));
        assertThrows(IllegalArgumentException.class, () -> PopupSymbols.rows(15));
    }

    @Test public void supplementarySymbolOccupiesOnlyOneCell() {
        assertEquals(Arrays.asList("☆", "😀", "。"), PopupSymbols.parse("☆😀。", false));
        assertEquals(13, PopupSymbols.parse("😀".repeat(13), true).size());
    }

    @Test public void rejectsInvalidAndInvisibleInputsWithoutTruncating() {
        for (String value : new String[]{"a", "中", "1", "! ?", "\n", "\u3000", "\u00a0",
                "\u200b", "\ud800", "\udc00", "\u0301", "\ufe0f", "\ue000"}) {
            assertThrows(value, IllegalArgumentException.class, () -> PopupSymbols.parse(value, false));
        }
    }

    @Test public void emptyRestoresContextDefaultsAndBadStoredDataIsSafe() {
        assertTrue(PopupSymbols.parse("", false).isEmpty());
        for (boolean comma : new boolean[]{true, false}) {
            for (boolean chinese : new boolean[]{true, false}) {
                List<String> defaults = PopupSymbols.resolve("", comma, chinese);
                assertEquals(comma ? 13 : 14, defaults.size());
                assertEquals(defaults, PopupSymbols.resolve("bad setting", comma, chinese));
            }
        }
        assertEquals("，", PopupSymbols.resolve("", true, true).get(0));
        assertEquals(",", PopupSymbols.resolve("", true, false).get(0));
    }
}
