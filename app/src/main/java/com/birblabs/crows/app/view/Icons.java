package com.birblabs.crows.app.view;

import com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javafx.scene.image.Image;
import javax.imageio.ImageIO;

// JavaFX reads no WebP, which Modrinth and Prism both use.
final class Icons {
    private Icons() {
    }

    static Image decode(byte[] bytes, int side) {
        var image = decode(bytes);
        if (image == null || image.getWidth() <= side && image.getHeight() <= side) {
            return image;
        }
        var png = webp(bytes) ? converted(bytes) : bytes;
        return new Image(new ByteArrayInputStream(png), side, side, true, true);
    }

    static Image decode(byte[] bytes) {
        var png = webp(bytes) ? converted(bytes) : bytes;
        if (png == null) {
            return null;
        }
        var image = new Image(new ByteArrayInputStream(png));
        return image.isError() ? null : image;
    }

    private static boolean webp(byte[] bytes) {
        return bytes.length > 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
    }

    private static byte[] converted(byte[] bytes) {
        var reader = new WebPImageReaderSpi().createReaderInstance(null);
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(input);
            var output = new ByteArrayOutputStream();
            ImageIO.write(reader.read(0), "png", output);
            return output.toByteArray();
        } catch (IOException | RuntimeException e) {
            return null;
        } finally {
            reader.dispose();
        }
    }
}
