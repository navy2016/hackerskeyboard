package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import org.junit.Test;

public class PinyinCandidateHeightTest {
    @Test public void arrowVisibilityDoesNotChangeStablePinyinHeight() {
        assertEquals(48, PinyinCandidateHeight.stableHeight(42, 48));
        assertEquals(48, PinyinCandidateHeight.stableHeight(38, 48));
        assertEquals(64, PinyinCandidateHeight.stableHeight(64, 48));
    }

    @Test public void invalidHeightsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> PinyinCandidateHeight.stableHeight(0, 48));
        assertThrows(IllegalArgumentException.class, () -> PinyinCandidateHeight.stableHeight(42, 0));
    }
}
