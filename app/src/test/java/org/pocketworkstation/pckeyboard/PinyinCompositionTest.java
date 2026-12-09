package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PinyinCompositionTest {
    private PinyinComposition spelling(String value) {
        PinyinComposition state = new PinyinComposition();
        for (char c : value.toCharArray()) assertTrue(state.append(c));
        return state;
    }

    @Test public void appendNormalizesCaseAndRejectsInvalidSeparators() {
        PinyinComposition state = new PinyinComposition();
        assertFalse(state.append('\''));
        assertTrue(state.append('N'));
        assertTrue(state.append('I'));
        assertTrue(state.append('\''));
        assertFalse(state.append('\''));
        assertFalse(state.append('1'));
        assertEquals("ni'", state.text());
    }

    @Test public void partialChoiceConsumesOnlyItsSpellingAndSeparator() {
        PinyinComposition state = spelling("ni'hao");
        state.update(Arrays.asList(new PinyinEngine.Candidate("你", 3)));
        assertEquals("你", state.choose(0));
        assertEquals("hao", state.text());
        assertEquals(0, state.size());
        state.update(Arrays.asList(new PinyinEngine.Candidate("好", 3)));
        assertEquals("好", state.choose(0));
        assertTrue(state.isEmpty());
    }

    @Test public void deletionInvalidatesCandidatesAndNeverDeletesCommittedText() {
        PinyinComposition state = spelling("ni");
        state.update(Arrays.asList(new PinyinEngine.Candidate("你", 2)));
        assertTrue(state.delete());
        assertEquals("n", state.text());
        assertEquals(0, state.size());
        assertTrue(state.delete());
        assertFalse(state.delete());
    }

    @Test public void pageSelectionAndBoundsAreStable() {
        PinyinComposition state = spelling("shi");
        List<PinyinEngine.Candidate> choices = new ArrayList<>();
        for (int i = 0; i < 22; i++) choices.add(new PinyinEngine.Candidate("词" + i, 3));
        state.update(choices);
        assertFalse(state.changePage(-1));
        assertTrue(state.changePage(1));
        assertEquals(1, state.page());
        assertTrue(state.changePage(1));
        assertFalse(state.changePage(1));
        assertNull(state.choose(22));
        assertEquals("词18", state.choose(state.page() * PinyinComposition.PAGE_SIZE));
        assertTrue(state.isEmpty());
        assertEquals(0, state.page());
    }

    @Test public void maximumInputDoesNotSilentlyLoseExistingSpelling() {
        PinyinComposition state = spelling("a".repeat(PinyinEngine.MAX_INPUT_LENGTH));
        assertFalse(state.append('b'));
        assertEquals("a".repeat(PinyinEngine.MAX_INPUT_LENGTH), state.takeRaw());
        assertTrue(state.isEmpty());
        assertTrue(state.append('b'));
        assertEquals("b", state.text());
    }

    @Test public void expandedChoicesCanSelectTheLastCandidateWithoutChangingPages() {
        PinyinComposition state = spelling("nihao");
        List<PinyinEngine.Candidate> choices = new ArrayList<>();
        for (int i = 0; i < 64; i++) choices.add(new PinyinEngine.Candidate("虚构候选" + i, 2));
        state.update(choices);
        assertEquals(0, state.page());
        assertEquals("虚构候选63", state.choose(63));
        assertEquals("hao", state.text());
        assertNull(state.choose(63));
    }

    @Test public void clearAndRawCommitCannotReuseStaleCandidates() {
        PinyinComposition state = spelling("nihao");
        state.update(Arrays.asList(new PinyinEngine.Candidate("你好", 5)));
        assertEquals("nihao", state.takeRaw());
        assertNull(state.choose(0));
        assertTrue(state.append('a'));
        state.clear();
        assertEquals("", state.text());
        assertEquals(0, state.size());
    }

    @Test public void schemeChangesWaitForTheEntireCompositionAndSpecialKeysRespectPosition() {
        PinyinComposition state = new PinyinComposition();
        state.setScheme(ShuangpinScheme.MICROSOFT);
        assertFalse(state.append(';'));
        assertTrue(state.append('L'));
        assertTrue(state.specialKey(';'));
        assertTrue(state.append(';'));
        assertFalse(state.append(';'));
        assertTrue(state.append('\''));
        assertTrue(state.append('n'));
        assertTrue(state.append('i'));
        state.setScheme(ShuangpinScheme.FLYPY);
        assertSame(ShuangpinScheme.MICROSOFT, state.scheme());
        state.update(Arrays.asList(new PinyinEngine.Candidate("灵", 3)));
        assertEquals("灵", state.choose(0));
        assertEquals("ni", state.text());
        assertSame(ShuangpinScheme.MICROSOFT, state.scheme());
        state.update(Arrays.asList(new PinyinEngine.Candidate("你", 2)));
        assertEquals("你", state.choose(0));
        assertSame(ShuangpinScheme.FLYPY, state.scheme());
        assertTrue(state.append('l'));
        assertFalse(state.append(';'));
        assertFalse(state.append('\''));
        state.setScheme(ShuangpinScheme.ZIRANMA);
        state.delete();
        assertSame(ShuangpinScheme.ZIRANMA, state.scheme());
        state.append('a');
        state.setScheme(ShuangpinScheme.FULL);
        state.clear();
        assertSame(ShuangpinScheme.FULL, state.scheme());
    }

    @Test public void rejectsCandidatesThatCannotConsumeCurrentComposition() {
        PinyinComposition state = spelling("ni");
        state.update(Arrays.asList(new PinyinEngine.Candidate("", 2),
                new PinyinEngine.Candidate("你", 0), new PinyinEngine.Candidate("你好", 5),
                new PinyinEngine.Candidate("你", 2)));
        assertEquals(1, state.size());
        assertEquals("你", state.choose(0));
    }
}
