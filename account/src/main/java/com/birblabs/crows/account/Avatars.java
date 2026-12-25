package com.birblabs.crows.account;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;

public final class Avatars {
    private static final int SIDE = 256;

    private Avatars() {}

    public static byte[] prepare(Path image) {
        BufferedImage source;
        try {
            source = ImageIO.read(image.toFile());
        } catch (IOException e) {
            throw new IllegalArgumentException("invalid_image", e);
        }
        if (source == null) {
            throw new IllegalArgumentException("invalid_image");
        }
        var crop = Math.min(source.getWidth(), source.getHeight());
        var x = (source.getWidth() - crop) / 2;
        var y = (source.getHeight() - crop) / 2;
        var square = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_RGB);
        var graphics = square.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.drawImage(source, 0, 0, SIDE, SIDE, x, y, x + crop, y + crop, null);
        graphics.dispose();
        try {
            var output = new ByteArrayOutputStream();
            ImageIO.write(square, "png", output);
            return output.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
