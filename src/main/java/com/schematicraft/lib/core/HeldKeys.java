package com.schematicraft.lib.core;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntPredicate;

public final class HeldKeys {
    private final Set<Integer> held;
    private boolean ignoreText;

    public HeldKeys(Set<Integer> heldAtOpen) {
        held = new HashSet<>(heldAtOpen);
        ignoreText = !held.isEmpty();
    }

    public boolean ignoresPress(int key) {
        ignoreText = held.contains(key);
        return ignoreText;
    }

    public boolean ignoresText() {
        return ignoreText;
    }

    public void release(int key) {
        held.remove(key);
        if (held.isEmpty()) ignoreText = false;
    }

    public void keepOnly(IntPredicate stillDown) {
        held.removeIf(key -> !stillDown.test(key));
        if (held.isEmpty()) ignoreText = false;
    }
}
