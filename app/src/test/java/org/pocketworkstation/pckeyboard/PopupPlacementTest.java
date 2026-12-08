package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import org.junit.Test;

public class PopupPlacementTest {
    @Test public void portraitAndLandscapeClampWindowsAndFollowComma() {
        for (int screen : new int[]{320, 1080, 1920}) {
            int width = Math.min(90, (screen - 32) / 7);
            int popup = width * 7 + 32;
            for (int source = 0; source <= screen; source++) {
                PopupPlacement p = PopupPlacement.calculate(screen, popup, 16, width, 48, 13, source);
                assertTrue(p.windowX >= 0);
                assertTrue(p.windowX + popup <= screen);
                assertEquals(1, Math.abs(p.textToolsColumn - p.settingsColumn));
                assertTrue(p.settingsColumn >= 0 && p.settingsColumn < 7);
                int center = p.windowX + 16 + p.textToolsColumn * width + width / 2;
                for (int column = 0; column < 7; column++) {
                    int other = p.windowX + 16 + column * width + width / 2;
                    assertTrue(Math.abs(source - center) <= Math.abs(source - other) + 1);
                }
            }
            assertEquals(0, PopupPlacement.calculate(screen, popup, 16, width, 48, 13, 0).textToolsColumn);
            assertEquals(6, PopupPlacement.calculate(screen, popup, 16, width, 48, 13, screen).textToolsColumn);
        }
    }

    @Test public void allSymbolCountsPreserveRowOrderAndSeparateToolsFromBlankCells() {
        for (int count = 1; count <= 13; count++) {
            for (int source : new int[]{0, 60, 140, 250, 360}) {
                PopupPlacement p = PopupPlacement.calculate(360, 312, 16, 40, 48, count, source);
                int symbolRows = (count + 6) / 7;
                assertEquals((symbolRows + 1) * 48, p.height());
                for (int index = 0; index < count; index++) {
                    assertEquals(index % 7 * 40, p.keyX(index));
                    assertEquals(index / 7 * 48, p.keyY(index));
                }
                assertEquals(symbolRows * 48, p.keyY(count));
                assertEquals(symbolRows * 48, p.keyY(count + 1));
                for (int row = 0; row <= symbolRows; row++) {
                    for (int column = 0; column < 7; column++) {
                        int expected = row < symbolRows ? (row * 7 + column < count ? row * 7 + column : -1)
                                : column == p.textToolsColumn ? count : column == p.settingsColumn ? count + 1 : -1;
                        for (int dx : new int[]{0, 20, 39}) {
                            for (int dy : new int[]{0, 24, 47}) {
                                assertEquals(expected, p.keyIndexAt(column * 40 + dx, row * 48 + dy));
                            }
                        }
                    }
                }
                assertEquals(-1, p.keyIndexAt(-1, 120));
                assertEquals(-1, p.keyIndexAt(280, 120));
                assertEquals(-1, p.keyIndexAt(20, -1));
                assertEquals(-1, p.keyIndexAt(20, (symbolRows + 1) * 48));
            }
        }
    }

    @Test public void initialDownAndUpSelectToolsAndRelativeMovementReachesEveryKey() {
        for (int screen : new int[]{320, 1920}) {
            for (int source : new int[]{0, screen / 2, screen}) {
                PopupPlacement p = PopupPlacement.calculate(screen, 312, 16, 40, 48, 13, source);
                for (int originX : new int[]{-64, 0, 170}) {
                    for (int originY : new int[]{-220, 0, 100}) {
                        int initialX = source + 11;
                        int initialY = 287;
                        int targetX = p.keyX(13) + 20;
                        int targetY = p.keyY(13) + 24;
                        int offsetX = PopupPlacement.gestureOffset(originX, targetX, initialX);
                        int offsetY = PopupPlacement.gestureOffset(originY, targetY, initialY);
                        for (int event = 0; event < 2; event++) {
                            assertEquals(13, p.keyIndexAt(
                                    PopupPlacement.translate(initialX, originX, offsetX),
                                    PopupPlacement.translate(initialY, originY, offsetY)));
                        }
                        for (int key = 0; key < 15; key++) {
                            int dx = p.keyX(key) + 20 - targetX;
                            int dy = p.keyY(key) + 24 - targetY;
                            assertEquals(key, p.keyIndexAt(
                                    PopupPlacement.translate(initialX + dx, originX, offsetX),
                                    PopupPlacement.translate(initialY + dy, originY, offsetY)));
                        }
                        assertEquals(initialX - originX, PopupPlacement.translate(initialX, originX, 0));
                        assertEquals(initialY - originY, PopupPlacement.translate(initialY, originY, 0));
                    }
                }
            }
        }
    }

    @Test public void invalidGeometryIsRejectedWithoutTruncatingSymbols() {
        assertThrows(IllegalArgumentException.class,
                () -> PopupPlacement.calculate(300, 312, 16, 40, 48, 13, 0));
        assertThrows(IllegalArgumentException.class,
                () -> PopupPlacement.calculate(360, 312, 16, 40, 48, 14, 0));
        assertThrows(IllegalArgumentException.class,
                () -> PopupPlacement.calculate(360, 312, 16, 40, 48, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> PopupPlacement.calculate(360, 312, 40, 40, 48, 13, 0));
    }
}
