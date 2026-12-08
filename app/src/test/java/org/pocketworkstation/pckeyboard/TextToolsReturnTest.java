package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import org.junit.Test;

public class TextToolsReturnTest {
    @Test public void onlyExplicitReturnToOriginalEditorMatches() {
        TextToolsReturn request = new TextToolsReturn();
        request.prepare("token", "example.editor", 12, 1, 100);
        assertFalse(request.matches("example.editor", 12, 1, 101));
        assertFalse(request.request("wrong", 101));
        assertTrue(request.request("token", 102));
        assertFalse(request.matches("example.other", 12, 1, 103));
        assertFalse(request.matches("example.editor", 13, 1, 103));
        assertFalse(request.matches("example.editor", 12, 129, 103));
        assertTrue(request.matches("example.editor", 12, 1, 103));
        request.clear();
        assertFalse(request.matches("example.editor", 12, 1, 104));
    }

    @Test public void editorTokensDoNotInterfereWithNewRequests() {
        TextToolsReturn request = new TextToolsReturn();
        request.prepare("old", "editor", 1, 1, 0);
        request.prepare("new", "editor", 2, 1, 10);
        request.cancel("old");
        assertFalse(request.request("old", 11));
        assertTrue(request.request("new", 12));
        assertTrue(request.matches("editor", 2, 1, 13));
        request.cancel("new");
        assertFalse(request.matches("editor", 2, 1, 14));
    }

    @Test public void missingEditorIdentityNeverReopensAnotherField() {
        TextToolsReturn request = new TextToolsReturn();
        for (int field : new int[]{0, -1}) {
            request.prepare("token", "same.app", field, 1, 100);
            assertFalse(request.request("token", 101));
            assertFalse(request.matches("same.app", field, 1, 102));
        }
        request.prepare("token", null, 1, 1, 100);
        assertFalse(request.request("token", 101));
        request.prepare("token", "same.app", 1, 1, -1);
        assertFalse(request.request("token", 0));
    }

    @Test public void expiredOrRestartedStateNeverReopensPanel() {
        TextToolsReturn request = new TextToolsReturn();
        assertFalse(request.request("missing", 0));
        request.prepare("token", "editor", 1, 1, 100);
        assertFalse(request.request("token", 600101));
        request.prepare("token", "editor", 1, 1, 100);
        assertFalse(request.request("token", 99));
        request.prepare("token", "editor", 1, 1, 100);
        assertTrue(request.request("token", 101));
        assertFalse(request.matches("editor", 1, 1, 600101));
    }
}
