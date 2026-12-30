package com.schematicraft.lib.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

public final class ScreenshotSaver {
    public interface Image extends AutoCloseable {
        void writeTo(Path file) throws IOException;
        @Override void close();
    }

    private final Executor worker;
    private final Executor clientThread;
    private final LongSupplier clock;
    private final Consumer<Exception> writeFailed;

    public ScreenshotSaver(Executor worker, Executor clientThread, LongSupplier clock,
                           Consumer<Exception> writeFailed) {
        this.worker = worker;
        this.clientThread = clientThread;
        this.clock = clock;
        this.writeFailed = writeFailed;
    }

    public void save(Image image, Path file, CameraSession camera) {
        worker.execute(() -> {
            boolean written = false;
            try {
                written = write(image, file);
            } finally {
                clientThread.execute(written ? () -> camera.saved(file)
                        : () -> camera.failed(clock.getAsLong()));
            }
        });
    }

    private boolean write(Image image, Path file) {
        try (image) {
            Files.createDirectories(file.getParent());
            image.writeTo(file);
            return true;
        } catch (IOException | RuntimeException e) {
            writeFailed.accept(e);
            TempFiles.delete(file);
            return false;
        }
    }
}
