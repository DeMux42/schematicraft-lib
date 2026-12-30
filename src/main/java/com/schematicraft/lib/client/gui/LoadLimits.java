package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.IngameDownload;

import javax.annotation.Nullable;

public record LoadLimits(int soft, int hard, int maxBoxBytes, int maxBytes) {
    public static final int BYTES_PER_CELL = 4;
    public static final LoadLimits UNLIMITED =
            new LoadLimits(0, 0, 0, 64 * 1024 * 1024);

    public boolean exceedsSoft(int blockCount) {
        return soft > 0 && blockCount > soft;
    }

    private boolean exceedsHard(int blockCount) {
        return hard > 0 && blockCount > hard;
    }

    private boolean exceedsBox(long boxCells) {
        return maxBoxBytes > 0 && boxCells > maxBoxBytes / BYTES_PER_CELL;
    }

    public boolean isTooBig(int blockCount, long boxCells) {
        return exceedsHard(blockCount) || exceedsBox(boxCells);
    }

    @Nullable
    public String refusal(int blockCount, long boxCells, String targetName) {
        if (exceedsHard(blockCount)) {
            return String.format("Too big for %s: %,d blocks, limit %,d",
                    targetName, blockCount, hard);
        }
        if (!exceedsBox(boxCells)) return null;
        return "Too big for " + targetName + ": "
                + IngameDownload.formatBytes(boxCells * BYTES_PER_CELL)
                + " (limit " + IngameDownload.formatBytes(maxBoxBytes) + ")";
    }
}
