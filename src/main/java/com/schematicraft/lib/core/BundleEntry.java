package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.List;

public record BundleEntry(
        String id,
        String name,
        @Nullable String description,
        List<SchematicEntry> schematics
) {}
