package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public final class BundleCreation {
    public interface Host {
        CompletableFuture<String> create(String name);
        CompletableFuture<Void> refresh();
        void createFailed(Throwable failure);
        void refreshFailed();
        void finished(@Nullable String bundleId);
    }

    private final Host host;
    private final AccountSession account;
    private final Executor clientThread;
    private boolean working;
    private boolean created;
    @Nullable private String createdId;

    public BundleCreation(Host host, AccountSession account, Executor clientThread) {
        this.host = host;
        this.account = account;
        this.clientThread = clientThread;
    }

    public boolean isWorking() { return working; }
    public boolean isCreated() { return created; }

    public void submit(String name) {
        if (working) return;
        working = true;
        long session = account.generation();
        if (created) {
            refresh(session);
            return;
        }
        host.create(name).whenCompleteAsync((json, failure) -> {
            if (!account.isCurrent(session)) return;
            if (failure != null) {
                working = false;
                host.createFailed(failure);
                return;
            }
            created = true;
            createdId = readId(json);
            refresh(session);
        }, clientThread);
    }

    @Nullable
    private static String readId(String json) {
        try {
            return ApiJsonParser.parseBundleId(json);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void refresh(long session) {
        host.refresh().whenCompleteAsync((done, failure) -> {
            if (!account.isCurrent(session)) return;
            working = false;
            if (failure != null) {
                host.refreshFailed();
            } else {
                host.finished(createdId);
            }
        }, clientThread);
    }
}
