package com.schematicraft.lib.client.gui;

import net.minecraft.network.chat.Component;

public final class SchematicraftButton {

    public static final int WIDTH = 120;

    public static final int HEIGHT = 20;

    private static final int PANEL_GAP = 8;

    private static final int BOTTOM_MARGIN = 8;

    private SchematicraftButton() {}

    public static int centeredX(int screenWidth) {
        return (screenWidth - WIDTH) / 2;
    }

    public static int standardY(int screenHeight) {
        return standardY(screenHeight, 0);
    }

    public static int standardY(int screenHeight, int reservedCenterHeight) {
        int target = (screenHeight * 3) / 4 - HEIGHT / 2;

        if (reservedCenterHeight > 0) {
            int reservedBottom = (screenHeight + reservedCenterHeight) / 2;
            target = Math.max(target, reservedBottom + PANEL_GAP);
        }

        int lowest = screenHeight - HEIGHT - BOTTOM_MARGIN;
        return Math.max(0, Math.min(target, lowest));
    }

    public static Component label(boolean configured) {
        return Component.literal(configured
                ? "\u00a7a\u2601 Schematicraft"
                : "\u00a7bSchematicraft");
    }

    public static Component setupTooltip() {
        return Component.literal("Connect your Schematicraft account to browse your cloud library.");
    }
}
