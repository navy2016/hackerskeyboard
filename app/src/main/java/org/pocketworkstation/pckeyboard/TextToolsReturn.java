package org.pocketworkstation.pckeyboard;

final class TextToolsReturn {
    private static final long MAX_AGE = 10 * 60 * 1000L;
    private String token;
    private String packageName;
    private int fieldId;
    private int inputType;
    private long started;
    private boolean returning;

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

    boolean request(String supplied, long now) {
        if (!valid(now) || !token.equals(supplied)) return false;
        returning = true;
        return true;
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
    }

    private boolean valid(long now) {
        if (token == null || packageName == null) return false;
        if (now < started || now - started > MAX_AGE) {
            clear();
            return false;
        }
        return true;
    }
}
