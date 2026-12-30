package com.schematicraft.lib.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public final class ScreenshotAdder {
    public interface Host {
        CompletableFuture<Integer> send(String schematicId, List<Path> screenshots);
        void added(int count, boolean someWereLost);
        void failed(Throwable failure, boolean canRetry);
        void allWereLost();
    }

    private final Host host;
    private final AccountSession account;
    private final Executor clientThread;
    private final List<Batch> failed = new ArrayList<>();

    public ScreenshotAdder(Host host, AccountSession account, Executor clientThread) {
        this.host = host;
        this.account = account;
        this.clientThread = clientThread;
    }

    public CameraSession.Destination batchFor(String schematicId, Runnable openLibrary) {
        return new Batch(schematicId, openLibrary);
    }

    public boolean hasFailed() {
        return !failed.isEmpty();
    }

    public void retry() {
        List<Batch> again = List.copyOf(failed);
        failed.clear();
        again.forEach(this::send);
    }

    public void clear() {
        failed.clear();
    }

    private void send(Batch batch) {
        CompletableFuture.completedFuture(List.copyOf(batch.shots))
                .thenCompose(shots -> host.send(batch.schematicId, shots))
                .whenCompleteAsync((count, failure) -> {
                    if (!account.isCurrent(batch.session)) return;
                    if (failure != null) {
                        boolean canRetry = ApiFailure.mayPass(failure);
                        if (canRetry) failed.add(batch);
                        host.failed(failure, canRetry);
                    } else {
                        host.added(count, batch.lostOne);
                    }
                }, clientThread);
    }

    private final class Batch implements CameraSession.Destination {
        private final String schematicId;
        private final Runnable openLibrary;
        private final long session = account.generation();
        private final List<Path> shots = new ArrayList<>();
        private int saving;
        private boolean lostOne;
        private boolean cameraClosed;

        private Batch(String schematicId, Runnable openLibrary) {
            this.schematicId = schematicId;
            this.openLibrary = openLibrary;
        }

        @Override
        public int count() {
            return shots.size() + saving;
        }

        @Override
        public void saving() {
            saving++;
        }

        @Override
        public void saved(Path screenshot) {
            saving--;
            shots.add(screenshot);
            sendWhenComplete();
        }

        @Override
        public void lost(boolean shown) {
            saving--;
            lostOne |= !shown;
            sendWhenComplete();
        }

        @Override
        public void finished() {
            openLibrary.run();
            interrupted();
        }

        @Override
        public void interrupted() {
            cameraClosed = true;
            sendWhenComplete();
        }

        private void sendWhenComplete() {
            if (!cameraClosed || saving > 0 || !account.isCurrent(session)) return;
            if (!shots.isEmpty()) {
                send(this);
            } else if (lostOne) {
                host.allWereLost();
            }
        }
    }
}
