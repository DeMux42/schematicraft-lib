package com.schematicraft.lib.client.gui;

import net.minecraft.network.chat.Component;

public final class SchematicraftButton {

    public static final int WIDTH = 120;

    public static final int HEIGHT = 20;

    private static final int PANEL_GAP = 8;

    private static final int BOTTOM_MARGIN = 8;

    private static final int WINDOW_GAP = 4;

    private SchematicraftButton() {}

    public static int centeredX(int screenWidth) {
        return (screenWidth - WIDTH) / 2;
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

    public static int outsideY(int screenHeight, int windowTop, int windowBottom) {
        int below = windowBottom + WINDOW_GAP;
        if (below + HEIGHT <= screenHeight) return below;
        int above = windowTop - WINDOW_GAP - HEIGHT;
        if (above >= 0) return above;
        return Math.max(0, screenHeight - HEIGHT);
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
