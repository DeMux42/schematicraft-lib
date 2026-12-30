package com.schematicraft.lib.core;

public final class PopupList {
    public static final int ROW_H = 14;
    private static final int MAX_ROWS = 8;
    private static final int BORDER = 1;
    private static final int MARGIN = 4;

    private final int rows;
    private final int visibleRows;
    private final int top;
    private int firstRow;
    private int highlighted;

    public PopupList(int anchorTop, int anchorBottom, int screenHeight, int rows, int selected) {
        int below = screenHeight - MARGIN - anchorBottom;
        int above = anchorTop - MARGIN;
        int wanted = heightOf(Math.min(rows, MAX_ROWS));
        boolean opensDown = below >= wanted || below >= above;
        int fitting = ((opensDown ? below : above) - BORDER * 2) / ROW_H;
        this.rows = rows;
        this.visibleRows = Math.max(1, Math.min(fitting, Math.min(rows, MAX_ROWS)));
        this.top = opensDown ? anchorBottom : anchorTop - heightOf(visibleRows);
        move(selected);
    }

    private static int heightOf(int rowCount) {
        return rowCount * ROW_H + BORDER * 2;
    }

    public int top() { return top; }
    public int height() { return heightOf(visibleRows); }
    public int firstRow() { return firstRow; }
    public int visibleRows() { return visibleRows; }
    public int highlighted() { return highlighted; }
    public int maxFirstRow() { return rows - visibleRows; }

    public int rowTop(int row) {
        return top + BORDER + (row - firstRow) * ROW_H;
    }

    public void move(int step) {
        highlighted = Math.max(0, Math.min(rows - 1, highlighted + step));
        firstRow = Math.max(highlighted - visibleRows + 1, Math.min(firstRow, highlighted));
    }

    public void scroll(int step) {
        firstRow = Math.max(0, Math.min(maxFirstRow(), firstRow + step));
    }

    public int rowAt(double y) {
        double offset = y - top - BORDER;
        if (offset < 0 || offset >= visibleRows * ROW_H) return -1;
        return firstRow + (int) offset / ROW_H;
    }

    public void highlight(int row) {
        if (row >= 0) highlighted = row;
    }
}
