package com.schematicraft.lib.core;

import javax.annotation.Nullable;

public final class DoubleClick {
    private static final int WINDOW_MS = 400;

    @Nullable private Object lastTarget;
    private long lastAt;

    public boolean click(Object target, long now) {
        boolean repeated = target.equals(lastTarget) && now - lastAt < WINDOW_MS;
        lastTarget = repeated ? null : target;
        lastAt = now;
        return repeated;
    }

    public void reset() {
        lastTarget = null;
    }
}
