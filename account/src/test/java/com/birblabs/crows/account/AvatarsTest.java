package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.ByteOrder;
import java.nio.ByteBuffer;
import java.io.ByteArrayOutputStream;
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

    private static final Color[] CORNERS = {Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW};

    @Test
    void turnsThePhotoTheWayTheCameraHeldIt() throws IOException {
        // Stored corners, in the order top left, top right, bottom left, bottom right.
        var shown = new String[] {"0123", "1032", "3210", "2301", "0213", "2031", "3120", "1302"};
        for (var orientation = 1; orientation <= 8; orientation++) {
            for (var order : new ByteOrder[] {ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN}) {
                var file = Files.write(dir.resolve("camera.jpg"), withOrientation(quadrants(), orientation, order));

                var result = ImageIO.read(new ByteArrayInputStream(Avatars.prepare(file)));

                var corners = new StringBuilder();
                for (var y : new int[] {64, 192}) {
                    for (var x : new int[] {64, 192}) {
                        corners.append(nearest(new Color(result.getRGB(x, y))));
                    }
                }
                assertEquals(shown[orientation - 1], corners.toString(), orientation + " " + order);
            }
        }
    }

    @Test
    void readsAPhotoWithDamagedCameraDataAsItIs() throws IOException {
        var photo = withOrientation(quadrants(), 6, ByteOrder.BIG_ENDIAN);
        // Points the directory far past the end of the block.
        photo[2 + 4 + 6 + 4] = 0x7f;
        var file = Files.write(dir.resolve("camera.jpg"), photo);

        var result = ImageIO.read(new ByteArrayInputStream(Avatars.prepare(file)));

        assertEquals(0, nearest(new Color(result.getRGB(64, 64))));
    }

    private static byte[] quadrants() throws IOException {
        var source = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
        var graphics = source.createGraphics();
        for (var i = 0; i < 4; i++) {
            graphics.setColor(CORNERS[i]);
            graphics.fillRect(i % 2 * 200, i / 2 * 200, 200, 200);
        }
        graphics.dispose();
        var output = new ByteArrayOutputStream();
        ImageIO.write(source, "jpg", output);
        return output.toByteArray();
    }

    private static byte[] withOrientation(byte[] jpeg, int orientation, ByteOrder order) {
        var exif = ByteBuffer.allocate(32).order(order);
        exif.put("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
        exif.put((order == ByteOrder.BIG_ENDIAN ? "MM" : "II").getBytes(StandardCharsets.US_ASCII));
        exif.putShort((short) 42).putInt(8).putShort((short) 1);
        exif.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) orientation).putShort((short) 0);
        var result = ByteBuffer.allocate(jpeg.length + 36);
        result.put(jpeg, 0, 2).put((byte) 0xff).put((byte) 0xe1).putShort((short) 34).put(exif.array());
        result.put(jpeg, 2, jpeg.length - 2);
        return result.array();
    }

    private static int nearest(Color pixel) {
        var best = 0;
        for (var i = 1; i < 4; i++) {
            if (distance(pixel, CORNERS[i]) < distance(pixel, CORNERS[best])) {
                best = i;
            }
        }
        return best;
    }

    private static int distance(Color a, Color b) {
        return Math.abs(a.getRed() - b.getRed()) + Math.abs(a.getGreen() - b.getGreen())
                + Math.abs(a.getBlue() - b.getBlue());
    }
}
