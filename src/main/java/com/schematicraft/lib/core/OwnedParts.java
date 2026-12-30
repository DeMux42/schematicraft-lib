package com.schematicraft.lib.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class OwnedParts {
    private final List<Runnable> releases = new ArrayList<>();

    public static <T> T build(Function<OwnedParts, T> assembly) {
        OwnedParts parts = new OwnedParts();
        try {
            return assembly.apply(parts);
        } catch (RuntimeException | Error e) {
            parts.release();
            throw e;
        }
    }

    public void own(Runnable release) {
        releases.add(release);
    }

    public void release() {
        releases.forEach(Runnable::run);
        releases.clear();
    }
}
