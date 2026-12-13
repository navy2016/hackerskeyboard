package org.pocketworkstation.pckeyboard;

final class TextToolsReturn {
    private static final long MAX_AGE = 10 * 60 * 1000L;
    private String token;
    private String packageName;
    private int fieldId;
    private int inputType;
    private long started;
    private boolean returning;
    private long requestedAt;
    private String pendingText;
    private LiveTextSelection.Snapshot insertionSnapshot;

    void prepare(String token, String packageName, int fieldId, int inputType, long now) {
        clear();
        if (token == null || token.isEmpty() || packageName == null || packageName.isEmpty()
                || fieldId <= 0 || now < 0) return;
        this.token = token;
        this.packageName = packageName;
        this.fieldId = fieldId;
        this.inputType = inputType;
        started = now;
        returning = false;
    }

    void rememberInsertionPoint(LiveTextSelection.Snapshot snapshot) {
        insertionSnapshot = snapshot != null && snapshot.valid() ? snapshot : null;
    }

    boolean stageInsert(String supplied, String text, long now) {
        if (!valid(now) || !token.equals(supplied) || returning || insertionSnapshot == null) return false;
        try { QuickTextStore.validateText(text); }
        catch (java.io.IOException e) { return false; }
        pendingText = text;
        return true;
    }

    boolean request(String supplied, long now) {
        if (!valid(now) || !token.equals(supplied) || returning) return false;
        returning = true;
        requestedAt = now;
        return true;
    }

    boolean hasInsert() { return pendingText != null; }
    boolean returningInsert() { return returning && pendingText != null; }
    boolean hasRequest() { return token != null; }

    boolean cancelInsert(String supplied) {
        if (pendingText == null || token == null || !token.equals(supplied)) return false;
        clear();
        return true;
    }

    String consumeInsert(String currentPackage, int currentField, int currentType,
            LiveTextSelection.Snapshot current, long now) {
        String text = pendingText;
        boolean verified = matches(currentPackage, currentField, currentType, now)
                && current != null && current.valid() && insertionSnapshot != null
                && current.offset == insertionSnapshot.offset && current.start == insertionSnapshot.start
                && current.end == insertionSnapshot.end && current.text.equals(insertionSnapshot.text);
        clear();
        return verified ? text : null;
    }

    boolean matches(String currentPackage, int currentField, int currentType, long now) {
        return valid(now) && returning && packageName.equals(currentPackage)
                && fieldId == currentField && inputType == currentType;
    }

    void cancel(String supplied) {
        if (token != null && token.equals(supplied)) clear();
    }

    void clear() {
        token = null;
        packageName = null;
        returning = false;
        pendingText = null;
        insertionSnapshot = null;
    }

    private boolean valid(long now) {
        if (token == null || packageName == null) return false;
        if (now < started || now - started > MAX_AGE
                || (returning && pendingText != null && (now < requestedAt || now - requestedAt >= 10000))) {
            clear();
            return false;
        }
        return true;
    }
}
