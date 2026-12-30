package com.schematicraft.lib.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.stream.Stream;

public final class ScreenshotSaverCheck {
    private static final Checks CHECKS = new Checks("ScreenshotSaverCheck");
    private static final String SAVE_FAILED = "not saved";
    private static final UploadDraft.Build<String> BUILD =
            new UploadDraft.Build<>("table", "b1", "Copy");

    private static Path folder;

    private static final class Bench implements CameraSession.Destination {
        private final Queue<Runnable> worker = new ArrayDeque<>();
        private final Queue<Runnable> clientThread = new ArrayDeque<>();
        private final UploadDraft<String> draft = new UploadDraft<>(BUILD, null);
        private final CameraSession camera = new CameraSession(this, SAVE_FAILED);
        private final List<Exception> logged = new ArrayList<>();
        private final ScreenshotSaver saver =
                new ScreenshotSaver(worker::add, clientThread::add, () -> 0, logged::add);
        private int openImages;

        private Bench() {
            draft.setTitle("Castle");
        }

        @Override public int count() { return draft.imageCount(); }
        @Override public void saving() { draft.imageBeingSaved(); }
        @Override public void saved(Path screenshot) { draft.imageSaved(screenshot); }
        @Override public void lost(boolean shown) { draft.imageLost(shown); }
        @Override public void finished() { }
        @Override public void interrupted() { }

        private Path shoot(String name, Throwable failure) {
            Path file = folder.resolve("shots").resolve(name);
            openImages++;
            camera.captured(0);
            saver.save(new ScreenshotSaver.Image() {
                @Override
                public void writeTo(Path target) throws IOException {
                    Files.writeString(target, "half");
                    if (failure instanceof IOException e) throw e;
                    if (failure instanceof Error e) throw e;
                    Files.writeString(target, "whole");
                }

                @Override
                public void close() {
                    openImages--;
                }
            }, file, camera);
            return file;
        }

        private void runWorker() {
            while (!worker.isEmpty()) {
                try {
                    worker.remove().run();
                } catch (OutOfMemoryError expected) {
                    CHECKS.eq("a crash still reports back", 1, clientThread.size());
                }
            }
        }

        private void runClientThread() {
            while (!clientThread.isEmpty()) clientThread.remove().run();
        }
    }

    public static void main(String[] args) throws Exception {
        folder = Files.createTempDirectory("shots_check_");
        try {
            uploadWaitsForTheFile();
            aFailedWriteIsSaidInTheCamera();
            aFailedWriteIsSaidAfterTheCamera();
            aCrashedWriteStopsNothing();
            pendingShotsCountTowardsTheLimit();
            aLateSaveStaysInItsOwnDraft();
        } finally {
            try (Stream<Path> files = Files.walk(folder)) {
                for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.delete(file);
                }
            }
        }
        CHECKS.finish();
    }

    private static void uploadWaitsForTheFile() throws IOException {
        Bench bench = new Bench();
        Path shot = bench.shoot("one.png", null);
        CHECKS.eq("the client thread writes nothing", false, Files.exists(shot));
        CHECKS.eq("the shot is counted at once", 1, bench.draft.imageCount());
        CHECKS.eq("the draft holds work", true, bench.draft.isChanged());
        bench.camera.finish();
        CHECKS.eq("the save is pending", true, bench.draft.isSavingImages());
        CHECKS.eq("an upload cannot start yet", null, bench.draft.startSending());
        CHECKS.eq("and the draft is not locked", false, bench.draft.isSending());
        bench.runWorker();
        CHECKS.eq("the file is whole", "whole", Files.readString(shot));
        CHECKS.eq("written but not reported", null, bench.draft.startSending());
        bench.runClientThread();
        CHECKS.eq("the upload takes the screenshot", List.of(shot),
                bench.draft.startSending().images());
        CHECKS.eq("the image is closed", 0, bench.openImages);
    }

    private static void aFailedWriteIsSaidInTheCamera() {
        Bench bench = new Bench();
        Path shot = bench.shoot("two.png", new IOException("disk full"));
        CHECKS.eq("no failure yet", false, bench.camera.caption(0).contains(SAVE_FAILED));
        bench.runWorker();
        bench.runClientThread();
        CHECKS.eq("the failure is said", true, bench.camera.caption(0).contains(SAVE_FAILED));
        CHECKS.eq("the partial file is deleted", false, Files.exists(shot));
        CHECKS.eq("the image is closed after a failure", 0, bench.openImages);
        CHECKS.eq("the failure is logged", 1, bench.logged.size());
        CHECKS.eq("the count goes back", 0, bench.draft.imageCount());
        CHECKS.eq("the form does not repeat it", false, bench.draft.hasLostImage());
    }

    private static void aFailedWriteIsSaidAfterTheCamera() {
        Bench bench = new Bench();
        bench.shoot("three.png", new IOException("disk full"));
        bench.camera.finish();
        bench.runWorker();
        bench.runClientThread();
        CHECKS.eq("the form says it", true, bench.draft.hasLostImage());
        CHECKS.eq("the upload is free again", false, bench.draft.isSavingImages());
        bench.draft.imageBeingSaved();
        CHECKS.eq("another shot clears it", false, bench.draft.hasLostImage());
    }

    private static void aCrashedWriteStopsNothing() {
        Bench bench = new Bench();
        bench.shoot("four.png", new OutOfMemoryError());
        bench.runWorker();
        bench.runClientThread();
        CHECKS.eq("the save is no longer pending", false, bench.draft.isSavingImages());
        CHECKS.eq("the image is closed after a crash", 0, bench.openImages);
    }

    private static void pendingShotsCountTowardsTheLimit() {
        Bench bench = new Bench();
        for (int shot = 0; shot < CameraSession.MAX_SHOTS; shot++) {
            bench.shoot("limit" + shot + ".png", null);
        }
        CHECKS.eq("no sixth shot while five are saving", false, bench.camera.arm(10_000));
        bench.runWorker();
        bench.runClientThread();
        CHECKS.eq("the shots keep their order",
                List.of("limit0.png", "limit1.png", "limit2.png", "limit3.png", "limit4.png"),
                bench.draft.images().stream().map(p -> p.getFileName().toString()).toList());
    }

    private static void aLateSaveStaysInItsOwnDraft() {
        UploadDesk<String> desk = new UploadDesk<>();
        desk.startOver(BUILD, null);
        UploadDraft<String> old = desk.draft();
        old.imageBeingSaved();
        CHECKS.eq("a pending shot is work to keep", true, desk.holdsWork());
        desk.clear();
        old.imageSaved(Path.of("late.png"));
        CHECKS.eq("a late save after a disconnect reaches no new draft",
                List.of(), desk.draft().images());
        CHECKS.eq("and leaves nothing to resume", false, desk.holdsWork());
    }
}
