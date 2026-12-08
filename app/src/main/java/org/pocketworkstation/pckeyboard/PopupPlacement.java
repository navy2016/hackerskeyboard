package org.pocketworkstation.pckeyboard;

final class PopupPlacement {
    final int windowX;
    final int textToolsColumn;
    final int settingsColumn;
    final int keyWidth;
    final int keyHeight;
    final int symbolCount;
    private final int toolsSlot;
    private final int settingsSlot;

    private PopupPlacement(int windowX, int preferredColumn, int keyWidth, int keyHeight, int count) {
        this.windowX = windowX;
        this.keyWidth = keyWidth;
        this.keyHeight = keyHeight;
        symbolCount = count;
        int slots = count + 2;
        int row = (slots - 1) / PopupSymbols.COLUMNS;
        int cells = slots - row * PopupSymbols.COLUMNS;
        if (cells < 2) { row--; cells = PopupSymbols.COLUMNS; }
        int column = Math.max(0, Math.min(cells - 1, preferredColumn));
        int neighbour = column == cells - 1 ? column - 1 : column + 1;
        textToolsColumn = column;
        settingsColumn = neighbour;
        toolsSlot = row * PopupSymbols.COLUMNS + column;
        settingsSlot = row * PopupSymbols.COLUMNS + neighbour;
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

    private int slot(int index) {
        if (index < 0 || index > symbolCount + 1) throw new IllegalArgumentException("Invalid key");
        if (index == symbolCount) return toolsSlot;
        if (index == symbolCount + 1) return settingsSlot;
        int position = index;
        int first = Math.min(toolsSlot, settingsSlot);
        int second = Math.max(toolsSlot, settingsSlot);
        if (position >= first) position++;
        if (position >= second) position++;
        return position;
    }

    int keyX(int index) { return slot(index) % PopupSymbols.COLUMNS * keyWidth; }
    int keyY(int index) { return slot(index) / PopupSymbols.COLUMNS * keyHeight; }
    int height() { return ((symbolCount + 2 + PopupSymbols.COLUMNS - 1) / PopupSymbols.COLUMNS) * keyHeight; }

    int keyIndexAt(int x, int y) {
        if (x < 0 || x >= PopupSymbols.COLUMNS * keyWidth || y < 0 || y >= height()) return -1;
        int cell = y / keyHeight * PopupSymbols.COLUMNS + x / keyWidth;
        if (cell >= symbolCount + 2) return -1;
        if (cell == toolsSlot) return symbolCount;
        if (cell == settingsSlot) return symbolCount + 1;
        return cell - (cell > toolsSlot ? 1 : 0) - (cell > settingsSlot ? 1 : 0);
    }

    static int gestureOffset(int origin, int target, int initialPointer) {
        return origin + target - initialPointer;
    }
    static int translate(int pointer, int origin, int gestureOffset) {
        return pointer - origin + gestureOffset;
    }
}
