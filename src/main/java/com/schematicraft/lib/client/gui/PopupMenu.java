package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.PopupList;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.util.List;

final class PopupMenu {
    record Row(String label, int color, Runnable pick) {}

    private static final int SCROLLBAR_W = 4;
    private static final int ABOVE_WIDGETS = 300;

    private final int left;
    private final int right;
    private final List<Row> rows;
    private final PopupList list;

    PopupMenu(int left, int right, int anchorTop, int anchorBottom, int screenHeight,
              List<Row> rows, int selected) {
        this.left = left;
        this.right = right;
        this.rows = rows;
        this.list = new PopupList(anchorTop, anchorBottom, screenHeight,
                rows.size(), selected);
    }

    int rowAt(double mouseX, double mouseY) {
        return mouseX >= left && mouseX < right ? list.rowAt(mouseY) : -1;
    }

    void hover(double mouseX, double mouseY) {
        list.highlight(rowAt(mouseX, mouseY));
    }

    void scroll(int step) {
        list.scroll(step);
    }

    void pick(int row) {
        rows.get(row).pick().run();
    }

    void moveHighlight(int keyCode) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_UP -> list.move(-1);
            case GLFW.GLFW_KEY_DOWN -> list.move(1);
            case GLFW.GLFW_KEY_PAGE_UP -> list.move(-list.visibleRows());
            case GLFW.GLFW_KEY_PAGE_DOWN -> list.move(list.visibleRows());
            default -> { }
        }
    }

    int highlighted() {
        return list.highlighted();
    }

    String highlightedLabel() {
        return rows.get(list.highlighted()).label();
    }

    void render(GuiGraphics graphics, Font font) {
        int bottom = list.top() + list.height();
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, ABOVE_WIDGETS);
        graphics.fill(left, list.top(), right, bottom, GuiColors.BOTTOM_BAR_BG);
        graphics.renderOutline(left, list.top(), right - left, list.height(),
                GuiColors.BORDER_SEPARATOR);

        int textRight = right - 4 - (list.maxFirstRow() > 0 ? SCROLLBAR_W : 0);
        for (int row = list.firstRow(); row < list.firstRow() + list.visibleRows(); row++) {
            int y = list.rowTop(row);
            if (row == list.highlighted()) {
                graphics.fill(left + 1, y, right - 1, y + PopupList.ROW_H,
                        GuiColors.TILE_HOVER_BG);
            }
            graphics.drawString(font,
                    font.plainSubstrByWidth(rows.get(row).label(), textRight - left - 4),
                    left + 4, y + 3, rows.get(row).color(), false);
        }
        renderScrollbar(graphics, bottom);
        graphics.flush();
        graphics.pose().popPose();
    }

    private void renderScrollbar(GuiGraphics graphics, int bottom) {
        if (list.maxFirstRow() == 0) return;
        int x = right - 1 - SCROLLBAR_W;
        int top = list.top() + 1;
        int track = bottom - 1 - top;
        int thumb = Math.max(SCROLLBAR_W, track * list.visibleRows() / rows.size());
        int thumbY = top + (track - thumb) * list.firstRow() / list.maxFirstRow();
        graphics.fill(x, top, right - 1, bottom - 1, GuiColors.SCROLLBAR_TRACK);
        graphics.fill(x, thumbY, right - 1, thumbY + thumb, GuiColors.SCROLLBAR_THUMB);
    }
}
