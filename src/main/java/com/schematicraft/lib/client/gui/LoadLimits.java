package com.schematicraft.lib.client.gui;

import javax.annotation.Nullable;

public record LoadLimits(int soft, int hard, int maxBytes, String reason) {
    public static final LoadLimits UNLIMITED =
            new LoadLimits(0, 0, 64 * 1024 * 1024, "");

    public boolean exceedsSoft(int blockCount) {
        return soft > 0 && blockCount > soft;
    }

    public boolean exceedsHard(int blockCount) {
        return hard > 0 && blockCount > hard;
    }

    @Nullable
    public String refusal(int blockCount, String targetName) {
        if (!exceedsHard(blockCount)) return null;
        return String.format("Too big for %s: %,d blocks, limit %,d", targetName, blockCount, hard);
    }
}
