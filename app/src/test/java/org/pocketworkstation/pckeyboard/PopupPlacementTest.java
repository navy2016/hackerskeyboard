package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import org.junit.Test;

public class PopupPlacementTest {
    @Test public void portraitAndLandscapeKeepAllKeysInsideCompactGrid() {
        for (int screen : new int[]{320, 1080, 1920}) {
            int width = Math.min(90, (screen - 32) / 7);
            int popup = width * 7 + 32;
            for (int count = 1; count <= 13; count++) {
                for (int source : new int[]{0, screen / 3, screen / 2, screen}) {
                    PopupPlacement p = PopupPlacement.calculate(screen, popup, 16, width, 48, count, source);
                    assertTrue(p.windowX >= 0);
                    assertTrue(p.windowX + popup <= screen);
                    assertEquals(1, Math.abs(p.textToolsColumn - p.settingsColumn));
                    assertEquals(((count + 8) / 7) * 48, p.height());
                    int previous = -1;
                    for (int i = 0; i < count + 2; i++) {
                        assertEquals(i, p.keyIndexAt(p.keyX(i) + width / 2, p.keyY(i) + 24));
                        int slot = p.keyY(i) / 48 * 7 + p.keyX(i) / width;
                        if (i < count) { assertTrue(slot > previous); previous = slot; }
                    }
                    for (int slot = 0; slot < (p.height() / 48) * 7; slot++) {
                        int key = p.keyIndexAt(slot % 7 * width, slot / 7 * 48);
                        assertEquals(slot < count + 2, key >= 0);
                    }
                }
            }
        }
    }

    @Test public void defaultTwelveSymbolsAndToolsFitTwoRows() {
        PopupPlacement p = PopupPlacement.calculate(360, 312, 16, 40, 48, 12, 100);
        assertEquals(96, p.height());
        assertEquals(48, p.keyY(12));
        assertTrue(p.keyX(12) != p.keyX(13));
    }

    @Test public void defaultAnchorAndRelativeMovementReachEveryKey() {
        for (int count = 1; count <= 13; count++) {
            PopupPlacement p = PopupPlacement.calculate(360, 312, 16, 40, 48, count, 180);
            for (int origin : new int[]{-200, 0, 100}) {
                int x = 180, y = 400;
                int targetX = p.keyX(count) + 20, targetY = p.keyY(count) + 24;
                int ox = PopupPlacement.gestureOffset(origin, targetX, x);
                int oy = PopupPlacement.gestureOffset(origin, targetY, y);
                assertEquals(count, p.keyIndexAt(PopupPlacement.translate(x, origin, ox),
                        PopupPlacement.translate(y, origin, oy)));
                for (int key = 0; key < count + 2; key++) {
                    assertEquals(key, p.keyIndexAt(
                            PopupPlacement.translate(x + p.keyX(key) + 20 - targetX, origin, ox),
                            PopupPlacement.translate(y + p.keyY(key) + 24 - targetY, origin, oy)));
                }
            }
        }
    }

    @Test public void invalidGeometryIsRejectedAndBlankAreasAreNotKeys() {
        assertThrows(IllegalArgumentException.class, () -> PopupPlacement.calculate(300, 312, 16, 40, 48, 13, 0));
        assertThrows(IllegalArgumentException.class, () -> PopupPlacement.calculate(360, 312, 16, 40, 48, 14, 0));
        assertThrows(IllegalArgumentException.class, () -> PopupPlacement.calculate(360, 312, 16, 40, 48, 0, 0));
        PopupPlacement p = PopupPlacement.calculate(360, 312, 16, 40, 48, 1, 180);
        assertEquals(-1, p.keyIndexAt(-1, 0));
        assertEquals(-1, p.keyIndexAt(279, 47));
        assertEquals(-1, p.keyIndexAt(0, 48));
    }
}
