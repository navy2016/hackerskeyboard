package org.pocketworkstation.pckeyboard;

import android.text.InputType;
import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.pocketworkstation.pckeyboard.PinyinCandidateStrip.*;

public class PinyinCandidateStripTest {
    @Test public void togglingDuringCompositionOnlyChangesIdleVisibility() {
        assertEquals(HIDDEN, resolve(true, true, false, false, false));
        assertEquals(EMPTY, resolve(true, true, false, true, false));
        assertEquals(COMPOSING, resolve(true, true, false, true, true));
        assertEquals(COMPOSING, resolve(true, true, false, false, true));
        assertEquals(HIDDEN, resolve(true, true, false, false, false));
    }

    @Test public void selectionAndBackspaceLeaveNoStaleCandidatesInPinnedStrip() {
        for (ShuangpinScheme scheme : ShuangpinScheme.values()) {
            PinyinComposition composition = new PinyinComposition();
            composition.setScheme(scheme);
            for (char key : "nini".toCharArray()) assertTrue(composition.append(key));
            composition.update(Arrays.asList(new PinyinEngine.Candidate("你", 2)));
            assertEquals("你", composition.choose(0));
            assertEquals("ni", composition.text());
            assertEquals(COMPOSING, resolve(true, true, false, true, !composition.isEmpty()));
            composition.update(Arrays.asList(new PinyinEngine.Candidate("你", 2)));
            assertEquals("你", composition.choose(0));
            assertEquals(0, composition.size());
            assertEquals(EMPTY, resolve(true, true, false, true, !composition.isEmpty()));
            composition.append('n');
            composition.update(Arrays.asList(new PinyinEngine.Candidate("你", 1)));
            composition.delete();
            assertEquals(0, composition.size());
            assertEquals(EMPTY, resolve(true, true, false, true, !composition.isEmpty()));
            assertEquals(HIDDEN, resolve(true, true, false, false, !composition.isEmpty()));
        }
    }

    @Test public void keyboardAndToolsLifecycleOverridePinnedChoice() {
        for (boolean composing : new boolean[]{true, false}) {
            assertEquals(HIDDEN, resolve(false, true, false, true, composing));
            PinyinCandidateStrip state = resolve(true, false, false, true, composing);
            assertEquals(SUSPENDED, state);
            assertFalse(state.shouldUpdateWindowVisibility());
            assertEquals(HIDDEN, resolve(true, true, true, true, composing));
        }
        assertEquals(EMPTY, resolve(true, true, false, true, false));
    }

    @Test public void hideCallbackSuspendsVisibilityRequestsThenPinnedStripRestoresAsEmpty() {
        for (ShuangpinScheme scheme : ShuangpinScheme.values()) {
            PinyinComposition composition = new PinyinComposition();
            composition.setScheme(scheme);
            for (int cycle = 0; cycle < 20; cycle++) {
                assertEquals(EMPTY, resolve(true, true, false, true, !composition.isEmpty()));
                if (cycle % 2 == 0) {
                    composition.append('n');
                    composition.append('i');
                    composition.update(Arrays.asList(new PinyinEngine.Candidate("你", 2)));
                    assertEquals(COMPOSING, resolve(true, true, false, true, !composition.isEmpty()));
                }
                assertFalse(resolve(true, false, false, true, !composition.isEmpty()).shouldUpdateWindowVisibility());
                if (cycle % 4 < 2) composition.clear();
                else assertEquals(cycle % 2 == 0 ? "ni" : "", composition.takeRaw());
                assertEquals(0, composition.size());
                assertTrue(composition.isEmpty());
                assertSame(scheme, composition.scheme());
                assertEquals(SUSPENDED, resolve(true, false, false, true, !composition.isEmpty()));
                assertEquals(EMPTY, resolve(true, true, false, true, !composition.isEmpty()));
            }
        }
    }

    @Test public void automaticModeNeverPinsAfterCompositionWhenKeyboardIsRestored() {
        PinyinComposition composition = new PinyinComposition();
        composition.append('n');
        assertEquals(SUSPENDED, resolve(true, false, false, false, !composition.isEmpty()));
        composition.clear();
        PinyinCandidateStrip restored = resolve(true, true, false, false, !composition.isEmpty());
        assertEquals(HIDDEN, restored);
        assertTrue(restored.shouldUpdateWindowVisibility());
        assertFalse(restored.isVisible());
    }

    @Test public void losingConnectionOrClosingToolsCannotRequestAnotherHideDuringFinish() {
        for (boolean pinned : new boolean[]{true, false}) {
            for (boolean composing : new boolean[]{true, false}) {
                for (boolean blocked : new boolean[]{true, false}) {
                    PinyinCandidateStrip closing = resolve(true, false, blocked, pinned, composing);
                    assertEquals(SUSPENDED, closing);
                    assertFalse(closing.shouldUpdateWindowVisibility());
                    assertFalse(closing.isVisible());
                }
            }
        }
    }

    @Test public void onlyActivePinyinOrToolsChangesMayRequestCandidateVisibility() {
        for (PinyinCandidateStrip state : PinyinCandidateStrip.values()) {
            assertEquals(state != SUSPENDED, state.shouldUpdateWindowVisibility());
        }
        assertEquals(HIDDEN, resolve(true, true, true, true, false));
        assertTrue(HIDDEN.shouldUpdateWindowVisibility());
    }

    @Test public void privateAndStructuredEditorsStayHiddenButTerminalsAllowManualPinyin() {
        for (int type : new int[]{InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD}) {
            assertEquals(HIDDEN, resolve(InputPrivacy.allowsPinyin(type), true, false, true, false));
        }
        for (int type : new int[]{0, 0x00080090}) {
            assertEquals(EMPTY, resolve(InputPrivacy.allowsPinyin(type), true, false, true, false));
            assertTrue(InputPrivacy.internalComposition(type));
        }
    }
}
