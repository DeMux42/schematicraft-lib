package com.schematicraft.lib.client.gui;

public record LoadLimits(int soft, int hard, int maxBytes, String reason) {

    public static final LoadLimits UNLIMITED =
            new LoadLimits(0, 0, 64 * 1024 * 1024, "");

    public boolean exceedsSoft(int blockCount) {
        return soft > 0 && blockCount > soft;
    }

    public boolean exceedsHard(int blockCount) {
        return hard > 0 && blockCount > hard;
    }

    public boolean exceedsBytes(int byteLength) {
        return maxBytes > 0 && byteLength > maxBytes;
    }
}
