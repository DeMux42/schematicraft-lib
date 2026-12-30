package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.HeldKeys;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Set;

abstract class DialogScreen extends Screen implements SchematicraftScreen {
    private HeldKeys heldKeys = new HeldKeys(Set.of());

    DialogScreen(Component title) {
        super(title);
    }

    @Override
    public void added() {
        heldKeys = KeysHeldAtOpen.capture();
    }

    @Override
    public void tick() {
        heldKeys.keepOnly(KeysHeldAtOpen::isDown);
    }

    @Override
    public final boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return heldKeys.ignoresPress(keyCode)
                || handleKey(keyCode)
                || super.keyPressed(keyCode, scanCode, modifiers);
    }

    abstract boolean handleKey(int keyCode);

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        heldKeys.release(keyCode);
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return heldKeys.ignoresText() || super.charTyped(codePoint, modifiers);
    }

    static boolean isEnter(int keyCode) {
        return keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
