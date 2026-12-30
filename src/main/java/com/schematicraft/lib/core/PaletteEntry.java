package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.List;

public record PaletteEntry(
        String id,
        String name,
        String createdBy,
        @Nullable String schematicId,
        List<BlockMapping> mappings,
        String visibility,
        String scope,
        int revision
) {
    public boolean isEmpty() {
        return mappings == null || mappings.isEmpty();
    }

    public int mappingCount() {
        return mappings != null ? mappings.size() : 0;
    }
}
