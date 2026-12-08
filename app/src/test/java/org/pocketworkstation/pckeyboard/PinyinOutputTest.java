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
    @Test public void characterBasedTerminalUsesInternalCompositionBeforeOneChineseCommit() {
        int type = android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        assertTrue(InputPrivacy.allowsPinyin(type));
        boolean internal = InputPrivacy.internalComposition(type);
        Editor editor = new Editor();
        PinyinOutput.preview(editor, internal, "n");
        PinyinOutput.preview(editor, internal, "ni");
        assertTrue(editor.events.isEmpty());
        PinyinOutput.choose(editor, internal, "你", "hao");
        PinyinOutput.preview(editor, internal, "ha");
        PinyinOutput.cancel(editor, internal);
        PinyinOutput.finish(editor, internal, "ha", false);
        assertEquals(Arrays.asList("commit:你"), editor.events);
    }

    @Test public void shuangpinTerminalCompositionNeverLeaksRawCodesAcrossSelectionOrCancellation() {
        for (int inputType : new int[] {0, 0x00080090}) {
            assertTrue(InputPrivacy.allowsPinyin(inputType));
            boolean internal = InputPrivacy.internalComposition(inputType);
            Editor editor = new Editor();
            PinyinOutput.preview(editor, internal, "l");
            PinyinOutput.preview(editor, internal, "l;");
            PinyinOutput.preview(editor, internal, "l;ni");
            PinyinOutput.choose(editor, internal, "灵", "ni");
            PinyinOutput.preview(editor, internal, "n");
            PinyinOutput.cancel(editor, internal);
            PinyinOutput.finish(editor, internal, "n", false);
            assertEquals(Arrays.asList("commit:灵"), editor.events);
        }
        assertFalse(InputPrivacy.allowsPinyin(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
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
