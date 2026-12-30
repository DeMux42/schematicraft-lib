package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.Map;

public record BlockMapping(
        String id,
        String original,
        String replacement,
        @Nullable Map<String, String> originalProperties,
        @Nullable Map<String, String> replacementProperties,
        boolean isValid
) {
    public BlockMapping(String original, String replacement) {
        this("mapping-" + original.hashCode(), original, replacement, null, null, true);
    }
}
