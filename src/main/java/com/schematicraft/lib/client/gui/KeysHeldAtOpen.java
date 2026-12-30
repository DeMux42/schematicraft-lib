package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.HeldKeys;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

final class KeysHeldAtOpen {
    private static final int[][] KEY_RANGES = {
            {GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_SPACE},
            {GLFW.GLFW_KEY_APOSTROPHE, GLFW.GLFW_KEY_APOSTROPHE},
            {GLFW.GLFW_KEY_COMMA, GLFW.GLFW_KEY_9},
            {GLFW.GLFW_KEY_SEMICOLON, GLFW.GLFW_KEY_SEMICOLON},
            {GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_EQUAL},
            {GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_RIGHT_BRACKET},
            {GLFW.GLFW_KEY_GRAVE_ACCENT, GLFW.GLFW_KEY_GRAVE_ACCENT},
            {GLFW.GLFW_KEY_WORLD_1, GLFW.GLFW_KEY_WORLD_2},
            {GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_END},
            {GLFW.GLFW_KEY_F1, GLFW.GLFW_KEY_F25},
            {GLFW.GLFW_KEY_KP_0, GLFW.GLFW_KEY_KP_EQUAL},
    };

    private KeysHeldAtOpen() {}

    static HeldKeys capture() {
        Set<Integer> held = new HashSet<>();
        for (int[] range : KEY_RANGES) {
            for (int key = range[0]; key <= range[1]; key++) {
                if (isDown(key)) held.add(key);
            }
        }
        return new HeldKeys(held);
    }

    static boolean isDown(int key) {
        return GLFW.glfwGetKey(Minecraft.getInstance().getWindow().getWindow(), key)
                == GLFW.GLFW_PRESS;
    }
}
