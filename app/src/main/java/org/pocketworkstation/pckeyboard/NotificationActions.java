package org.pocketworkstation.pckeyboard;

final class NotificationActions {
    private NotificationActions() { }

    static boolean accepts(String action) {
        return NotificationReceiver.ACTION_SHOW.equals(action)
                || NotificationReceiver.ACTION_SETTINGS.equals(action);
    }
}
