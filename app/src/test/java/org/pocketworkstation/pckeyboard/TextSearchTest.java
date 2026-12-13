package org.pocketworkstation.pckeyboard;

import org.junit.Test;
import static org.junit.Assert.*;

public class TextSearchTest {
    @Test public void matchesMixedCaseChineseAndEmojiWithoutChangingOriginal() {
        String text = "Hello 世界 😀";
        assertTrue(TextSearch.matches(text, "hello"));
        assertTrue(TextSearch.matches(text, " 世 "));
        assertTrue(TextSearch.matches(text, "😀"));
        assertFalse(TextSearch.matches(text, "missing"));
        assertTrue(TextSearch.matches(text, ""));
        assertEquals("Hello 世界 😀", text);
    }
    @Test public void normalizedMatcherPreservesLocaleIndependentCaseBehavior() {
        assertTrue(TextSearch.matches("Hello 世界 😀", "HELLO"));
        assertTrue(TextSearch.matches("Istanbul", "i"));
        assertFalse(TextSearch.matches("Istanbul", "İ"));
        assertFalse(TextSearch.matches(null, ""));
    }

    @Test public void queryBoundsDoNotSplitSurrogatePair() {
        assertEquals("", TextSearch.query(null));
        assertEquals(256, TextSearch.query("x".repeat(400)).length());
        assertEquals(255, TextSearch.query("x".repeat(255) + "😀").length());
    }
}
