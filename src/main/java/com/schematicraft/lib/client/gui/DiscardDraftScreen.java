package com.schematicraft.lib.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

final class DiscardDraftScreen extends DialogScreen {
    private static final int BUTTON_W = 100;
    private static final int BUTTON_H = 20;

    private final Runnable keep;
    private final Runnable discard;
    private Button keepButton;

    DiscardDraftScreen(Runnable keep, Runnable discard) {
        super(Component.literal(Words.DISCARD_QUESTION));
        this.keep = keep;
        this.discard = discard;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int y = this.height / 2;
        keepButton = this.addRenderableWidget(
                Button.builder(Component.literal(Words.KEEP_DRAFT), b -> keep.run())
                        .bounds(centerX - BUTTON_W - 2, y, BUTTON_W, BUTTON_H).build());
        this.addRenderableWidget(
                Button.builder(Component.literal(Words.DISCARD), b -> discard.run())
                        .bounds(centerX + 2, y, BUTTON_W, BUTTON_H).build());
    }

    @Override
    protected void setInitialFocus() {
        this.setInitialFocus(keepButton);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, GuiColors.SCREEN_BG);
        graphics.drawCenteredString(this.font, this.title, this.width / 2,
                this.height / 2 - 20, GuiColors.TEXT_PRIMARY);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    boolean handleKey(int keyCode) {
        if (keyCode != GLFW.GLFW_KEY_ESCAPE) return false;
        keep.run();
        return true;
    }
}
