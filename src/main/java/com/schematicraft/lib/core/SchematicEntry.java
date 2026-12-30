package com.schematicraft.lib.core;

import javax.annotation.Nullable;

public record SchematicEntry(
        String id,
        String title,
        @Nullable String description,
        @Nullable String ownerName,
        @Nullable String thumbnailUrl,
        int downloadCount,
        boolean isPublished,
        int blockCount,
        int width,
        int height,
        int length,
        boolean isOwn
) {
    public SchematicEntry(String id, String title) {
        this(id, title, null, null, null, 0, false, 0, 0, 0, 0, false);
    }

    public boolean hasBlockCount() {
        return blockCount > 0;
    }

    public boolean hasDimensions() {
        return width > 0 && height > 0 && length > 0;
    }

    public long boxCells() {
        return (long) width * height * length;
    }

    public String dimensionsLabel() {
        return hasDimensions() ? width + "x" + height + "x" + length : null;
    }
}
