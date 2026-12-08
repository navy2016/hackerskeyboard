package org.pocketworkstation.pckeyboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PinyinOutputTest {
    static class Editor implements PinyinOutput.Editor {
        final List<String> events = new ArrayList<>();
        public void composing(String text) { events.add("composing:" + text); }
        public void commit(String text) { events.add("commit:" + text); }
        public void finish() { events.add("finish"); }
    }
    @Test public void terminalLettersBackspaceAndCancellationNeverWriteRawSpelling() {
        Editor editor = new Editor();
        PinyinOutput.preview(editor, true, "n");
        PinyinOutput.preview(editor, true, "ni");
        PinyinOutput.preview(editor, true, "n");
        PinyinOutput.preview(editor, true, "");
        PinyinOutput.cancel(editor, true);
        assertTrue(editor.events.isEmpty());
    }
    @Test public void terminalCandidateCommitsChineseOnceAndKeepsRemainderInsideIme() {
        Editor editor = new Editor();
        PinyinOutput.choose(editor, true, "你", "hao");
        assertEquals(Arrays.asList("commit:你"), editor.events);
    }
    @Test public void terminalModeSwitchOrShortcutDiscardsSpellingUnlessExplicitlyConfirmed() {
        Editor editor = new Editor();
        PinyinOutput.finish(editor, true, "ni", false);
        assertTrue(editor.events.isEmpty());
        PinyinOutput.finish(editor, true, "ni", true);
        assertEquals(Arrays.asList("commit:ni"), editor.events);
    }
    @Test public void ordinaryEditorsKeepCompositionReplacement() {
        Editor editor = new Editor();
        PinyinOutput.preview(editor, false, "nihao");
        PinyinOutput.choose(editor, false, "你", "hao");
        assertEquals(Arrays.asList("composing:nihao", "commit:你", "finish", "composing:hao"), editor.events);
        editor.events.clear();
        PinyinOutput.cancel(editor, false);
        assertEquals(Arrays.asList("commit:", "finish"), editor.events);
    }
}
