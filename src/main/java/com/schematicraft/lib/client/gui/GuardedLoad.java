package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.AccountSession;
import com.schematicraft.lib.core.IngameDownload;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

public final class GuardedLoad<D, R> {
    public record Request(String schematicId, String title, int blockCount,
                          long boxCells, @Nullable String paletteId) {}

    public interface Host<D, R> {
        @Nullable String blocker();
        LoadLimits limits();
        String targetName();
        CompletableFuture<D> download(Request request, boolean confirm);
        void started();
        void stopped();
        void refused(String reason);
        void failed(Throwable failure);
        void losesContent(IngameDownload.Loss loss, Runnable loadAnyway);
        CompletableFuture<R> place(Request request, D download, BooleanSupplier wanted);
        void placed(Request request, D download, R result);
    }

    private final Host<D, R> host;
    private final AccountSession account;
    private final Executor clientThread;
    private volatile long attempt;
    private boolean running;

    public GuardedLoad(Host<D, R> host, AccountSession account, Executor clientThread) {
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
                : host.limits().refusal(request.blockCount(), request.boxCells(),
                        host.targetName());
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
        host.download(request, confirm).whenCompleteAsync((download, failure) ->
                endStep(started, session,
                        () -> settle(request, session, download, failure)), clientThread);
    }

    private void endStep(long started, long session, Runnable next) {
        if (started != attempt) return;
        running = false;
        if (account.isCurrent(session)) {
            next.run();
        } else {
            host.stopped();
        }
    }

    private void settle(Request request, long session, @Nullable D download,
                        @Nullable Throwable failure) {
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
            place(request, session, download);
        }
    }

    private void place(Request request, long session, D download) {
        long started = attempt;
        BooleanSupplier wanted = () -> started == attempt && account.isCurrent(session);
        running = true;
        host.place(request, download, wanted).whenCompleteAsync((result, failure) ->
                endStep(started, session, () -> {
                    if (failure != null) {
                        host.failed(failure);
                    } else {
                        host.placed(request, download, result);
                    }
                }), clientThread);
    }
}
