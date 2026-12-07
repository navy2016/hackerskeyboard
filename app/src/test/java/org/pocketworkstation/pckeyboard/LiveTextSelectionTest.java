package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import org.junit.Test;

public class LiveTextSelectionTest {
    private static final class Editor implements LiveTextSelection.Editor {
        String text;
        int cursor;
        int end;
        int offset;
        boolean readable = true;
        boolean writable = true;
        boolean transform;
        int writes;
        Runnable callback;

        Editor(String text, int cursor) { this.text = text; this.cursor = cursor; this.end = cursor; }
        @Override public LiveTextSelection.Snapshot snapshot() {
            return readable ? new LiveTextSelection.Snapshot(text, offset, cursor, end) : null;
        }
        @Override public boolean replace(int start, int end, String replacement) {
            if (!writable) return false;
            writes++;
            text = text.substring(0, start - offset) + replacement + text.substring(end - offset);
            cursor = this.end = start + replacement.length();
            if (transform) text += "external";
            if (callback != null) callback.run();
            return true;
        }
    }

    @Test public void selectDeselectReplacesOnlyOwnedText() {
        Editor editor = new Editor("before|after", 7);
        LiveTextSelection selection = new LiveTextSelection();
        assertTrue(selection.begin(editor));
        assertTrue(selection.update("你好"));
        assertEquals("before|你好after", editor.text);
        assertTrue(selection.update("你"));
        assertEquals("before|你after", editor.text);
        assertTrue(selection.update(""));
        assertEquals("before|after", editor.text);
        assertTrue(selection.update("hello world"));
        assertTrue(selection.update("world"));
        assertEquals("before|worldafter", editor.text);
    }

    @Test public void externalCursorMovementStopsUndo() {
        Editor editor = new Editor("original", 8);
        LiveTextSelection selection = new LiveTextSelection();
        assertTrue(selection.begin(editor));
        assertTrue(selection.update("abc"));
        editor.cursor = editor.end = 0;
        assertFalse(selection.update(""));
        assertEquals("originalabc", editor.text);
        assertEquals(1, editor.writes);
    }

    @Test public void changesOutsideOwnedTextAlsoStopUndo() {
        Editor editor = new Editor("left right", 4);
        LiveTextSelection selection = new LiveTextSelection();
        assertTrue(selection.begin(editor));
        assertTrue(selection.update("abc"));
        editor.text = "LEFTabc right";
        assertFalse(selection.update(""));
        assertEquals("LEFTabc right", editor.text);
    }

    @Test public void selectionChangesAreCheckedWithoutTrustingDelayedCallbackOffsets() {
        Editor editor = new Editor("", 0);
        LiveTextSelection selection = new LiveTextSelection();
        editor.callback = selection::verify;
        assertTrue(selection.begin(editor));
        assertTrue(selection.update("abc"));
        selection.verify();
        assertTrue(selection.update("abcdef"));
        editor.cursor = 0;
        editor.end = 3;
        selection.verify();
        editor.cursor = editor.end = 6;
        assertFalse(selection.update(""));
        assertEquals("abcdef", editor.text);
    }

    @Test public void beginRejectsExistingSelectionAndUnsupportedSnapshot() {
        LiveTextSelection selection = new LiveTextSelection();
        Editor editor = new Editor("original", 0);
        editor.end = 8;
        assertFalse(selection.begin(editor));
        editor.end = 0;
        editor.readable = false;
        assertFalse(selection.begin(editor));
        assertEquals(0, editor.writes);
    }

    @Test public void readFailureOrRejectedWriteDoesNotDeleteAnything() {
        Editor editor = new Editor("text", 4);
        LiveTextSelection selection = new LiveTextSelection();
        assertTrue(selection.begin(editor));
        editor.writable = false;
        assertFalse(selection.update("other"));
        assertEquals("text", editor.text);
        assertTrue(selection.begin(editor));
        editor.readable = false;
        assertFalse(selection.update("anything"));
        assertEquals("text", editor.text);
    }

    @Test public void transformedHostTextInvalidatesFurtherUndo() {
        Editor editor = new Editor("", 0);
        LiveTextSelection selection = new LiveTextSelection();
        assertTrue(selection.begin(editor));
        editor.transform = true;
        assertFalse(selection.update("abc"));
        assertFalse(selection.update(""));
        assertEquals("abcexternal", editor.text);
    }

    @Test public void endPreservesTextAndNewEntryHasSeparateOwnership() {
        Editor editor = new Editor("prefix", 6);
        LiveTextSelection selection = new LiveTextSelection();
        assertTrue(selection.begin(editor));
        assertTrue(selection.update("first"));
        selection.end();
        assertFalse(selection.update(""));
        assertTrue(selection.begin(editor));
        assertTrue(selection.update("second"));
        assertTrue(selection.update(""));
        assertEquals("prefixfirst", editor.text);
    }

    @Test public void supplementaryCharactersAndOffsetsStayIntact() {
        Editor editor = new Editor("你好|尾", 103);
        editor.offset = 100;
        LiveTextSelection selection = new LiveTextSelection();
        assertTrue(selection.begin(editor));
        assertTrue(selection.update("😀hello"));
        assertEquals("你好|😀hello尾", editor.text);
        assertTrue(selection.update("😀"));
        assertEquals("你好|😀尾", editor.text);
        assertTrue(selection.update(""));
        assertEquals("你好|尾", editor.text);
    }

    @Test public void boundsAndInvalidUnicodeAreRejected() {
        LiveTextSelection selection = new LiveTextSelection();
        Editor editor = new Editor("😀", 1);
        assertFalse(selection.begin(editor));
        editor.cursor = editor.end = 2;
        assertTrue(selection.begin(editor));
        assertFalse(selection.update("\ud800"));
        assertFalse(selection.update("x".repeat(8193)));
        assertEquals("😀", editor.text);
        assertTrue(selection.update(""));
        assertEquals(0, editor.writes);
        assertFalse(selection.begin(new Editor("x".repeat(32769), 0)));
    }

    @Test public void temporaryPostWriteReadFailureKeepsOwnedTransaction() {
        Editor editor = new Editor("", 0);
        LiveTextSelection selection = new LiveTextSelection();
        assertTrue(selection.begin(editor));
        editor.callback = () -> editor.readable = false;
        assertTrue(selection.update("abc"));
        assertEquals("abc", editor.text);
        assertFalse(selection.update(""));
        editor.readable = true;
        assertTrue(selection.update(""));
        assertEquals("", editor.text);
    }

    @Test public void unchangedSelectionDoesNotWriteAgain() {
        Editor editor = new Editor("", 0);
        LiveTextSelection selection = new LiveTextSelection();
        assertTrue(selection.begin(editor));
        assertTrue(selection.update("hello"));
        assertTrue(selection.update("hello"));
        assertEquals(1, editor.writes);
    }
}
