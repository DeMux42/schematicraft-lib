package com.schematicraft.lib.client;

import com.schematicraft.lib.client.gui.Words;
import com.schematicraft.lib.core.PngFile;
import com.schematicraft.lib.core.TempFiles;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.FileImageOutputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class Screenshots {
    @FunctionalInterface
    public interface Work<T> {
        T with(List<Path> jpegs) throws Exception;
    }

    private static final float JPEG_QUALITY = 0.92f;

    private Screenshots() {}

    public static <T> T withJpegs(List<Path> screenshots, Work<T> work) throws Exception {
        List<Path> jpegs = new ArrayList<>();
        try {
            for (Path screenshot : screenshots) {
                BufferedImage image = read(screenshot);
                Path jpeg = Files.createTempFile("sc_img_", ".jpg");
                jpegs.add(jpeg);
                writeJpeg(image, jpeg);
            }
            return work.with(jpegs);
        } finally {
            jpegs.forEach(TempFiles::delete);
        }
    }

    public static BufferedImage read(Path png) {
        BufferedImage image = null;
        IOException cause = null;
        try {
            if (PngFile.isComplete(png)) image = ImageIO.read(png.toFile());
        } catch (IOException e) {
            cause = e;
        }
        if (image == null) throw new IllegalStateException(Words.UNREADABLE_SCREENSHOT, cause);
        return image;
    }

    public static void writeJpeg(BufferedImage image, Path target) throws IOException {
        BufferedImage opaque = new BufferedImage(
                image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = opaque.createGraphics();
        try {
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        try (FileImageOutputStream out = new FileImageOutputStream(target.toFile())) {
            ImageWriteParam quality = writer.getDefaultWriteParam();
            quality.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            quality.setCompressionQuality(JPEG_QUALITY);
            writer.setOutput(out);
            writer.write(null, new IIOImage(opaque, null, null), quality);
        } finally {
            writer.dispose();
        }
    }
}
