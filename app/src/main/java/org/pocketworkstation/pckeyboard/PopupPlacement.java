package org.pocketworkstation.pckeyboard;

final class PopupPlacement {
    final int windowX;
    final int textToolsColumn;
    final int settingsColumn;
    final int keyWidth;
    final int keyHeight;
    final int symbolCount;

    private PopupPlacement(int windowX, int textToolsColumn, int keyWidth, int keyHeight,
            int symbolCount) {
        this.windowX = windowX;
        this.textToolsColumn = textToolsColumn;
        settingsColumn = textToolsColumn == PopupSymbols.COLUMNS - 1
                ? textToolsColumn - 1 : textToolsColumn + 1;
        this.keyWidth = keyWidth;
        this.keyHeight = keyHeight;
        this.symbolCount = symbolCount;
    }

    static PopupPlacement calculate(int windowWidth, int popupWidth, int contentLeft,
            int keyWidth, int keyHeight, int symbolCount, int sourceX) {
        if (windowWidth < popupWidth || popupWidth <= 0 || keyWidth <= 0 || keyHeight <= 0
                || contentLeft < 0 || contentLeft + PopupSymbols.COLUMNS * keyWidth > popupWidth
                || symbolCount < 1 || symbolCount >= PopupSymbols.MAX_SLOTS) {
            throw new IllegalArgumentException("Invalid popup geometry");
        }
        int x = Math.max(0, Math.min(windowWidth - popupWidth, sourceX - popupWidth / 2));
        int column = Math.max(0, Math.min(PopupSymbols.COLUMNS - 1,
                Math.floorDiv(sourceX - x - contentLeft, keyWidth)));
        return new PopupPlacement(x, column, keyWidth, keyHeight, symbolCount);
    }

    int keyX(int index) {
        int column = index < symbolCount ? index % PopupSymbols.COLUMNS
                : index == symbolCount ? textToolsColumn : settingsColumn;
        return column * keyWidth;
    }

    int symbolRows() {
        return PopupSymbols.rows(symbolCount);
    }

    int keyY(int index) {
        return (index < symbolCount ? index / PopupSymbols.COLUMNS : symbolRows()) * keyHeight;
    }

    int height() {
        return (symbolRows() + 1) * keyHeight;
    }

    int keyIndexAt(int x, int y) {
        if (x < 0 || x >= PopupSymbols.COLUMNS * keyWidth || y < 0 || y >= height()) return -1;
        int column = x / keyWidth;
        int row = y / keyHeight;
        if (row < symbolRows()) {
            int index = row * PopupSymbols.COLUMNS + column;
            return index < symbolCount ? index : -1;
        }
        if (column == textToolsColumn) return symbolCount;
        return column == settingsColumn ? symbolCount + 1 : -1;
    }

    static int gestureOffset(int origin, int target, int initialPointer) {
        return origin + target - initialPointer;
    }

    static int translate(int pointer, int origin, int gestureOffset) {
        return pointer - origin + gestureOffset;
    }
}
