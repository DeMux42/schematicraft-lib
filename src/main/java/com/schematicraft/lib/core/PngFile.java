package com.schematicraft.lib.core;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.Arrays;

public final class PngFile {
    private static final byte[] SIGNATURE =
            {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] LAST_CHUNK =
            {0, 0, 0, 0, 'I', 'E', 'N', 'D', (byte) 0xAE, 'B', 0x60, (byte) 0x82};

    private PngFile() {}

    public static boolean isComplete(Path path) {
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            long end = file.length() - LAST_CHUNK.length;
            return end >= SIGNATURE.length
                    && holds(file, 0, SIGNATURE) && holds(file, end, LAST_CHUNK);
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean holds(RandomAccessFile file, long at, byte[] expected)
            throws IOException {
        byte[] found = new byte[expected.length];
        file.seek(at);
        file.readFully(found);
        return Arrays.equals(expected, found);
    }
}
