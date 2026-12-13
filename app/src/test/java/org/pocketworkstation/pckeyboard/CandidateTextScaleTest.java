package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import org.junit.Test;

public class CandidateTextScaleTest {
    @Test public void recomputesExpectedTextSizesForPreferenceChanges() {
        assertEquals(12, CandidateTextScale.scaledSize(24, 0.5f), 0);
        assertEquals(24, CandidateTextScale.scaledSize(24, 1), 0);
        assertEquals(36, CandidateTextScale.scaledSize(24, 1.5f), 0);
    }

    @Test public void rejectsNonFiniteAndNonPositiveMetrics() {
        for (float value : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> CandidateTextScale.scaledSize(20, value));
            assertThrows(IllegalArgumentException.class, () -> CandidateTextScale.scaledSize(value, 1));
        }
    }
}
