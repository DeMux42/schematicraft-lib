package com.schematicraft.lib.core;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

public final class ImageScale {
    public record Size(int width, int height) {}

    private ImageScale() {}

    public static Size fit(int width, int height, int maxWidth, int maxHeight) {
        double scale = Math.min((double) maxWidth / width, (double) maxHeight / height);
        return new Size(Math.max(1, (int) Math.round(width * scale)),
                Math.max(1, (int) Math.round(height * scale)));
    }

    public static int decodeStep(int width, int height, int maxEdge) {
        return Math.max(1, Math.max(width, height) / (maxEdge * 2));
    }

    public static BufferedImage shrinkWithin(BufferedImage source, int maxEdge) {
        if (Math.max(source.getWidth(), source.getHeight()) <= maxEdge) return source;
        Size target = fit(source.getWidth(), source.getHeight(), maxEdge, maxEdge);
        BufferedImage current = source;
        while (current.getWidth() / 2 >= target.width()
                && current.getHeight() / 2 >= target.height()) {
            current = resize(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        return resize(current, target.width(), target.height());
    }

    private static BufferedImage resize(BufferedImage source, int width, int height) {
        BufferedImage resized = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = resized.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return resized;
    }
}
