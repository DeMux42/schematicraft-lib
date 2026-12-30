package com.schematicraft.lib.core;

public record BlockMapping(
        String id,
        String original,
        String replacement,
        boolean isValid
) {}
