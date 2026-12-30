package com.schematicraft.lib.core;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;

public final class UploadSender<S> {
    public interface Host<S> {
        void uploaded(UploadDraft<S> sent, UploadRequest request, UploadOutcome outcome);
        void failed(UploadDraft<S> kept, Throwable failure);
    }

    private final UploadDesk<S> desk;
    private final AccountSession account;
    private final Executor clientThread;
    private final Host<S> host;

    public UploadSender(UploadDesk<S> desk, AccountSession account, Executor clientThread,
                        Host<S> host) {
        this.desk = desk;
        this.account = account;
        this.clientThread = clientThread;
        this.host = host;
    }

    public void send(UploadDraft<S> draft,
                     Function<UploadRequest, CompletableFuture<UploadOutcome>> submit) {
        UploadRequest request = draft.startSending();
        if (request == null) return;
        long session = account.generation();
        CompletableFuture.completedFuture(request).thenCompose(submit)
                .whenCompleteAsync((outcome, failure) -> {
                    if (!account.isCurrent(session)) return;
                    if (failure != null) {
                        host.failed(draft, failure);
                    } else if (desk.finish(draft)) {
                        host.uploaded(draft, request, outcome);
                    }
                }, clientThread);
    }
}
