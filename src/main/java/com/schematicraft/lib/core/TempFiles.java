package com.schematicraft.lib.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class TempFiles {
    @FunctionalInterface
    public interface Work<T> {
        T with(Path file) throws Exception;
    }

    private TempFiles() {}

    public static <T> T use(String prefix, String suffix, Work<T> work) throws Exception {
        Path file = Files.createTempFile(prefix, suffix);
        try {
            return work.with(file);
        } finally {
            delete(file);
        }
    }

    public static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            file.toFile().deleteOnExit();
        }
    }
}
