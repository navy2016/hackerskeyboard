package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import org.junit.Test;

public class NotificationActionsTest {
    @Test public void onlyTheTwoPendingIntentActionsAreAccepted() {
        assertTrue(NotificationActions.accepts(NotificationReceiver.ACTION_SHOW));
        assertTrue(NotificationActions.accepts(NotificationReceiver.ACTION_SETTINGS));
        assertFalse(NotificationActions.accepts(null));
        assertFalse(NotificationActions.accepts("org.pocketworkstation.pckeyboard.UNKNOWN"));
    }
}
