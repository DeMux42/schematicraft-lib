package com.schematicraft.lib.core;

public final class PopupListCheck {
    private static final Checks CHECKS = new Checks("PopupListCheck");
    private static final int BUNDLE_TOP = 120;
    private static final int BUNDLE_BOTTOM = 138;

    public static void main(String[] args) {
        for (int height : new int[] {180, 240, 480}) staysOnScreen(height);
        opensDownWhenItFits();
        followsTheKeyboard();
        CHECKS.finish();
    }

    private static PopupList popup(int height, int rows, int selected) {
        return new PopupList(BUNDLE_TOP, BUNDLE_BOTTOM, height, rows, selected);
    }

    private static void staysOnScreen(int height) {
        String at = " at " + height + " high";
        PopupList list = popup(height, 20, 19);
        CHECKS.eq("the top is visible" + at, true, list.top() >= 0);
        CHECKS.eq("the bottom is visible" + at, true, list.top() + list.height() <= height);
        CHECKS.eq("the button stays uncovered" + at, true,
                list.top() >= BUNDLE_BOTTOM || list.top() + list.height() <= BUNDLE_TOP);
        CHECKS.eq("the chosen row is in view" + at, 19,
                list.firstRow() + list.visibleRows() - 1);
        CHECKS.eq("the chosen row is highlighted" + at, 19, list.highlighted());
        for (int row = list.firstRow(); row < 20; row++) {
            CHECKS.eq("row " + row + " is clicked where it is drawn" + at, row,
                    list.rowAt(list.rowTop(row)));
        }
        CHECKS.eq("above the list is outside" + at, -1, list.rowAt(list.top() - 1));
        CHECKS.eq("below the list is outside" + at, -1,
                list.rowAt(list.top() + list.height()));
    }

    private static void opensDownWhenItFits() {
        PopupList list = popup(240, 3, 0);
        CHECKS.eq("a short list opens under its button", BUNDLE_BOTTOM, list.top());
        CHECKS.eq("a short list shows every row", 3, list.visibleRows());
        CHECKS.eq("a short list has no scrollbar", 0, list.maxFirstRow());
    }

    private static void followsTheKeyboard() {
        PopupList list = popup(240, 20, 0);
        list.move(-1);
        CHECKS.eq("the first row is the top", 0, list.highlighted());
        for (int i = 0; i < 30; i++) list.move(1);
        CHECKS.eq("the last row is the end", 19, list.highlighted());
        CHECKS.eq("the list scrolls along", list.maxFirstRow(), list.firstRow());
        list.scroll(-100);
        CHECKS.eq("the wheel stops at the top", 0, list.firstRow());
        list.highlight(-1);
        CHECKS.eq("pointing outside keeps the row", 19, list.highlighted());
    }
}
