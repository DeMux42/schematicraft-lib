package com.schematicraft.lib.client;

import com.schematicraft.lib.core.Checks;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class ScreenshotsCheck {
    private static final Checks CHECKS = new Checks("ScreenshotsCheck");

    public static void main(String[] args) throws Exception {
        Path folder = Files.createTempDirectory("screenshots_check_");
        Path good = folder.resolve("good.png");
        Path bad = folder.resolve("bad.png");
        List<Path> made = new ArrayList<>();
        try {
            ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB), "png", good.toFile());
            Files.writeString(bad, "not an image");

            List<Boolean> jpeg = Screenshots.withJpegs(List.of(good, good), files -> {
                made.addAll(files);
                List<Boolean> starts = new ArrayList<>();
                for (Path file : files) {
                    byte[] bytes = Files.readAllBytes(file);
                    starts.add((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8);
                }
                return starts;
            });
            CHECKS.eq("every picture is sent as JPEG", List.of(true, true), jpeg);
            CHECKS.eq("copies are deleted", false, made.stream().anyMatch(Files::exists));
            CHECKS.eq("the picture is kept", true, Files.exists(good));

            made.clear();
            CHECKS.fails("a failed request fails", () -> run(List.of(good), files -> {
                made.addAll(files);
                throw new IllegalStateException("refused");
            }));
            CHECKS.eq("copies are deleted after a failure", List.of(false),
                    made.stream().map(Files::exists).toList());

            made.clear();
            CHECKS.fails("an unreadable picture fails",
                    () -> run(List.of(good, bad), made::addAll));
            CHECKS.eq("an unreadable picture sends nothing", List.of(), made);
        } finally {
            Files.deleteIfExists(good);
            Files.deleteIfExists(bad);
            Files.deleteIfExists(folder);
        }
        CHECKS.finish();
    }

    private static void run(List<Path> pictures, Screenshots.Work<Boolean> work) {
        try {
            Screenshots.withJpegs(pictures, work);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
