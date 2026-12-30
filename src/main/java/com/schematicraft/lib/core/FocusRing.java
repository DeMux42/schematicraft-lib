package com.schematicraft.lib.core;

import java.util.function.IntPredicate;

public final class FocusRing {
    public static final int NONE = -1;

    private FocusRing() {}

    public static int next(int current, int step, int count, IntPredicate enabled) {
        int position = current;
        do {
            position = Math.floorMod(position + 1 + step, count + 1) - 1;
        } while (position != NONE && !enabled.test(position));
        return position;
    }
}
