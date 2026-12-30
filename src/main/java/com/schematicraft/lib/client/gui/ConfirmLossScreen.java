package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.IngameDownload;
import com.schematicraft.lib.core.ScrollBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public class ConfirmLossScreen extends DialogScreen {
    private static final int TEXT_W = 300;
    private static final int SIDE_MARGIN = 10;
    private static final int LINE_H = 11;
    private static final int HEADER_H = 20;
    private static final int BUTTON_H = 20;
    private static final int SCROLLBAR_W = 4;

    private final Screen parent;
    private final IngameDownload.Loss loss;
    private final Runnable loadAnyway;

    private final List<FormattedCharSequence> notes = new ArrayList<>();
    private Button cancelButton;
    private ScrollBody body;
    private int scrolled;

    public ConfirmLossScreen(Screen parent, IngameDownload.Loss loss, Runnable loadAnyway) {
        super(Component.literal("Some of this build does not carry over"));
        this.parent = parent;
        this.loss = loss;
        this.loadAnyway = loadAnyway;
    }

    @Override
    protected void init() {
        notes.clear();
        int textW = Math.min(TEXT_W, this.width - SIDE_MARGIN * 2);
        for (String m : loss.messages()) {
            notes.addAll(this.font.split(Component.literal(m), textW));
        }
        body = ScrollBody.of(this.height, HEADER_H, BUTTON_H,
                (loss.lost().size() + notes.size()) * LINE_H);
        scrolled = body.clamp(scrolled);

        int centerX = this.width / 2;
        cancelButton = Button.builder(Component.literal("Cancel"), b -> cancel())
                .bounds(centerX - 102, body.footerTop(), 100, BUTTON_H).build();
        this.addRenderableWidget(cancelButton);
        this.addRenderableWidget(Button.builder(Component.literal("Load anyway"), b -> confirm())
                .bounds(centerX + 2, body.footerTop(), 100, BUTTON_H).build());
    }

    @Override
    protected void setInitialFocus() {
        this.setInitialFocus(cancelButton);
    }

    private void cancel() {
        Minecraft.getInstance().setScreen(parent);
    }

    private void confirm() {
        Minecraft.getInstance().setScreen(parent);
        loadAnyway.run();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, GuiColors.SCREEN_BG);
        int centerX = this.width / 2;
        graphics.drawCenteredString(this.font, this.title, centerX, body.headerTop(),
                GuiColors.TEXT_PRIMARY);

        graphics.enableScissor(0, body.top(), this.width, body.bottom());
        int y = body.top() - scrolled;
        for (String line : loss.lostLines()) {
            graphics.drawCenteredString(this.font, line, centerX, y, GuiColors.WARNING);
            y += LINE_H;
        }
        for (FormattedCharSequence note : notes) {
            graphics.drawCenteredString(this.font, note, centerX, y, GuiColors.TEXT_SECONDARY);
            y += LINE_H;
        }
        graphics.disableScissor();
        renderScrollbar(graphics);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderScrollbar(GuiGraphics graphics) {
        if (body.maxScroll() == 0) return;
        int x = this.width - SCROLLBAR_W;
        int height = body.bottom() - body.top();
        int thumb = Math.max(SCROLLBAR_W, height * height / (height + body.maxScroll()));
        int thumbY = body.top() + (height - thumb) * scrolled / body.maxScroll();
        graphics.fill(x, body.top(), this.width, body.bottom(), GuiColors.SCROLLBAR_TRACK);
        graphics.fill(x, thumbY, this.width, thumbY + thumb, GuiColors.SCROLLBAR_THUMB);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scrollBy((int) (-scrollY * LINE_H * 2));
        return true;
    }

    private void scrollBy(int distance) {
        scrolled = body.clamp(scrolled + distance);
    }

    @Override
    boolean handleKey(int keyCode) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_ESCAPE -> cancel();
            case GLFW.GLFW_KEY_UP -> scrollBy(-LINE_H);
            case GLFW.GLFW_KEY_DOWN -> scrollBy(LINE_H);
            case GLFW.GLFW_KEY_PAGE_UP -> scrollBy(body.top() - body.bottom());
            case GLFW.GLFW_KEY_PAGE_DOWN -> scrollBy(body.bottom() - body.top());
            default -> {
                return false;
            }
        }
        return true;
    }
}
