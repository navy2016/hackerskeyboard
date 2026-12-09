package org.pocketworkstation.pckeyboard;

final class TextStripLayout {
    final int[] starts;
    final int[] ends;
    final int width;

    TextStripLayout(int[] widths, int gap, int padding) {
        starts = new int[widths.length];
        ends = new int[widths.length];
        int x = padding;
        for (int i = 0; i < widths.length; i++) {
            starts[i] = x;
            ends[i] = x + widths[i];
            x = ends[i] + gap;
        }
        width = widths.length == 0 ? padding * 2 : x - gap + padding;
    }

    int first(int scroll) {
        int low = 0, high = ends.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (ends[middle] <= scroll) low = middle + 1; else high = middle;
        }
        return low;
    }

    int end(int right) {
        int low = 0, high = starts.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (starts[middle] < right) low = middle + 1; else high = middle;
        }
        return low;
    }
}
