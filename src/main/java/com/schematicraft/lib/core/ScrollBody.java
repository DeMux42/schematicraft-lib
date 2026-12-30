package com.schematicraft.lib.core;

public record ScrollBody(int headerTop, int top, int bottom, int footerTop, int maxScroll) {
    private static final int MARGIN = 10;
    private static final int GAP = 8;

    public static ScrollBody of(int screenHeight, int headerHeight, int footerHeight,
                                int contentHeight) {
        int total = headerHeight + contentHeight + GAP + footerHeight;
        int headerTop = Math.max(MARGIN, (screenHeight - total) / 2);
        int footerTop = Math.min(screenHeight - GAP - footerHeight, headerTop + total - footerHeight);
        int top = headerTop + headerHeight;
        int bottom = footerTop - GAP;
        return new ScrollBody(headerTop, top, bottom, footerTop,
                Math.max(0, contentHeight - (bottom - top)));
    }

    public int clamp(int offset) {
        return Math.max(0, Math.min(maxScroll, offset));
    }
}
