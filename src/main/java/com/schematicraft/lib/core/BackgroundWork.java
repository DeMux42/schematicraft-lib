package com.schematicraft.lib.core;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public final class BackgroundWork {
    public static final Executor FILES = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Schematicraft-Files");
        thread.setDaemon(true);
        return thread;
    });

    private BackgroundWork() {}
}
