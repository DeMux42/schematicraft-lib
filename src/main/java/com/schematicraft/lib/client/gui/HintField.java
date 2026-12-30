package com.schematicraft.lib.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

final class HintField extends EditBox {
    private static final int TEXT_INSET = 4;
    private static final int TEXT_H = 8;

    private final Font font;

    HintField(Font font, int x, int y, int width, int height, Component hint) {
        super(font, x, y, width, height, hint);
        this.font = font;
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        if (!getValue().isEmpty()) return;
        graphics.drawString(font, getMessage(), getX() + TEXT_INSET,
                getY() + (getHeight() - TEXT_H) / 2, GuiColors.SEARCH_HINT, false);
    }
}
