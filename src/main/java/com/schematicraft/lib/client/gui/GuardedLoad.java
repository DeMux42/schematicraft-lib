package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.AccountSession;
import com.schematicraft.lib.core.IngameDownload;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public final class GuardedLoad {
    public record Request(String schematicId, String title, int blockCount,
                          @Nullable String paletteId) {}

    public interface Host {
        @Nullable String blocker();
        LoadLimits limits();
        String targetName();
        CompletableFuture<IngameDownload.Payload> download(Request request, boolean confirm);
        void started();
        void stopped();
        void refused(String reason);
        void failed(Throwable failure);
        void losesContent(IngameDownload.Loss loss, Runnable loadAnyway);
        void ready(Request request, IngameDownload.Payload payload);
    }

    private final Host host;
    private final AccountSession account;
    private final Executor clientThread;
    private long attempt;
    private boolean running;

    public GuardedLoad(Host host, AccountSession account, Executor clientThread) {
        this.host = host;
        this.account = account;
        this.clientThread = clientThread;
    }

    public boolean isRunning() {
        return running;
    }

    public void detach() {
        attempt++;
        running = false;
    }

    @Nullable
    public String refusal(Request request) {
        String blocker = host.blocker();
        return blocker != null ? blocker
                : host.limits().refusal(request.blockCount(), host.targetName());
    }

    public void start(Request request) {
        start(request, true);
    }

    private void start(Request request, boolean confirm) {
        if (running) return;
        String refusal = refusal(request);
        if (refusal != null) {
            host.refused(refusal);
            return;
        }
        long started = ++attempt;
        long session = account.generation();
        running = true;
        host.started();
        host.download(request, confirm).whenCompleteAsync((payload, failure) -> {
            if (started != attempt) return;
            running = false;
            if (account.isCurrent(session)) {
                settle(request, session, payload, failure);
            } else {
                host.stopped();
            }
        }, clientThread);
    }

    private void settle(Request request, long session,
                        @Nullable IngameDownload.Payload payload, @Nullable Throwable failure) {
        IngameDownload.Loss loss = IngameDownload.lossOf(failure);
        if (loss != null) {
            host.losesContent(loss, () -> {
                if (account.isCurrent(session)) start(request, false);
            });
            return;
        }
        if (failure != null) {
            host.failed(failure);
            return;
        }
        String blocker = host.blocker();
        if (blocker != null) {
            host.refused(blocker);
        } else {
            host.ready(request, payload);
        }
    }
}
