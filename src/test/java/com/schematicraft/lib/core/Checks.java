package com.schematicraft.lib.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class Checks {
    private final String name;
    private final List<String> failures = new ArrayList<>();
    private int count;

    public Checks(String name) {
        this.name = name;
    }

    public void eq(String what, Object expected, Object actual) {
        count++;
        if (!Objects.equals(expected, actual)) {
            failures.add(what + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    public void fails(String what, Runnable action) {
        count++;
        try {
            action.run();
        } catch (RuntimeException expected) {
            return;
        }
        failures.add(what + ": expected a failure");
    }

    public void finish() {
        if (!failures.isEmpty()) {
            throw new AssertionError(name + ": " + failures.size() + " of " + count
                    + " checks failed\n  " + String.join("\n  ", failures));
        }
        System.out.println(name + ": " + count + " checks passed");
    }
}
