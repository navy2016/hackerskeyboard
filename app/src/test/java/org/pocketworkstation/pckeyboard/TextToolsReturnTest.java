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

    private TextToolsReturn insertionRequest() {
        TextToolsReturn request = new TextToolsReturn();
        request.prepare("token", "example.editor", 12, 1, 100);
        request.rememberInsertionPoint(new LiveTextSelection.Snapshot("sample text", 0, 6, 6));
        return request;
    }

    @Test public void insertionWaitsForExplicitReturnAndIsConsumedOnlyOnce() {
        TextToolsReturn request = insertionRequest();
        assertTrue(request.stageInsert("token", "虚构短语", 101));
        assertTrue(request.hasInsert());
        assertFalse(request.returningInsert());
        assertFalse(request.matches("example.editor", 12, 1, 102));
        assertTrue(request.request("token", 103));
        assertTrue(request.returningInsert());
        assertFalse(request.request("token", 104));
        assertFalse(request.stageInsert("token", "replacement", 104));
        LiveTextSelection.Snapshot snapshot = new LiveTextSelection.Snapshot("sample text", 0, 6, 6);
        assertEquals("虚构短语", request.consumeInsert("example.editor", 12, 1, snapshot, 105));
        assertNull(request.consumeInsert("example.editor", 12, 1, snapshot, 106));
        assertFalse(request.request("token", 107));
    }

    @Test public void changedTextCursorSelectionOffsetOrMissingSnapshotDiscardsInsertion() {
        for (LiveTextSelection.Snapshot current : new LiveTextSelection.Snapshot[] {
                null, new LiveTextSelection.Snapshot("changed text", 0, 6, 6),
                new LiveTextSelection.Snapshot("sample text", 0, 7, 7),
                new LiveTextSelection.Snapshot("sample text", 0, 6, 7),
                new LiveTextSelection.Snapshot("sample text", 1, 6, 6)}) {
            TextToolsReturn request = insertionRequest();
            assertTrue(request.stageInsert("token", "fictional", 101));
            assertTrue(request.request("token", 102));
            assertNull(request.consumeInsert("example.editor", 12, 1, current, 103));
            assertFalse(request.hasInsert());
            assertFalse(request.request("token", 104));
        }
    }

    @Test public void wrongEditorAndExpiredDeliveryCannotReceiveInsertion() {
        LiveTextSelection.Snapshot snapshot = new LiveTextSelection.Snapshot("sample text", 0, 6, 6);
        for (int kind = 0; kind < 4; kind++) {
            TextToolsReturn request = insertionRequest();
            request.stageInsert("token", "fictional", 101);
            request.request("token", 102);
            assertNull(request.consumeInsert(kind == 0 ? "different.app" : "example.editor",
                    kind == 1 ? 13 : 12, kind == 2 ? 129 : 1, snapshot, kind == 3 ? 10102 : 103));
            assertFalse(request.hasInsert());
        }
    }

    @Test public void cancelledReplacedAndUnsupportedRequestsNeverKeepPayloads() {
        TextToolsReturn request = insertionRequest();
        assertFalse(request.stageInsert("wrong", "fictional", 101));
        assertFalse(request.stageInsert("token", " ", 101));
        assertFalse(request.stageInsert("token", "x".repeat(8193), 101));
        assertFalse(request.stageInsert("token", "\ud800", 101));
        assertTrue(request.stageInsert("token", "fictional", 101));
        assertFalse(request.cancelInsert("old-token"));
        assertTrue(request.cancelInsert("token"));
        assertFalse(request.hasInsert());
        request.prepare("new", "example.editor", 13, 1, 200);
        assertFalse(request.stageInsert("new", "fictional", 201));
        assertTrue(request.request("new", 202));
        assertTrue(request.matches("example.editor", 13, 1, 203));
        request = insertionRequest();
        request.stageInsert("token", "fictional", 101);
        request.prepare("new", "example.editor", 14, 1, 200);
        assertFalse(request.hasInsert());
        assertFalse(request.cancelInsert("token"));
    }

    @Test public void mismatchCanBeDistinguishedFromMissingOriginalEditor() {
        TextToolsReturn request = new TextToolsReturn();
        request.prepare("token", "example.editor", 12, 1, 100);
        assertTrue(request.hasRequest());
        assertFalse(request.matches("other.editor", 12, 1, 101));
        request.clear();
        assertFalse(request.hasRequest());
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
