package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AvatarsTest {
    @TempDir
    Path dir;

    @Test
    void cutsTheCentreAsASmallSquare() throws IOException {
        var source = new BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB);
        var graphics = source.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, 600, 400);
        graphics.setColor(Color.GREEN);
        graphics.fillRect(100, 0, 400, 400);
        graphics.dispose();
        for (var format : new String[] {"png", "jpg"}) {
            var file = dir.resolve("photo." + format);
            ImageIO.write(source, format, file.toFile());

            var bytes = Avatars.prepare(file);
            var result = ImageIO.read(new ByteArrayInputStream(bytes));

            assertEquals(256, result.getWidth());
            assertEquals(256, result.getHeight());
            assertFalse(result.getColorModel().hasAlpha());
            assertTrue(bytes.length <= 300_000);
            for (var x : new int[] {3, 252}) {
                var pixel = new Color(result.getRGB(x, 128));
                assertTrue(pixel.getGreen() > 200 && pixel.getRed() < 60, format + " " + pixel);
            }
        }
    }

    @Test
    void refusesWhatIsNotAnImage() throws IOException {
        var file = Files.writeString(dir.resolve("notes.png"), "hello");

        assertThrows(IllegalArgumentException.class, () -> Avatars.prepare(file));
        assertThrows(IllegalArgumentException.class, () -> Avatars.prepare(dir.resolve("missing.png")));
    }
}
