package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.ModrinthException;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UserIconsTest {
    @TempDir
    Path dir;

    private UserIcons icons() {
        return new UserIcons(dir.resolve("icons"));
    }

    private Path png(String name, int width, int height) throws IOException {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        var file = dir.resolve(name);
        ImageIO.write(image, "png", file.toFile());
        return file;
    }

    private BufferedImage stored(String key) throws IOException {
        return ImageIO.read(icons().file(key).orElseThrow().toFile());
    }

    @Test
    void an_added_picture_is_listed_and_kept_small() throws IOException {
        var key = icons().add(png("a.png", 2000, 1000));

        assertEquals(List.of(key), icons().keys());
        assertTrue(key.startsWith("user."));
        assertEquals(128, stored(key).getWidth());
        assertEquals(64, stored(key).getHeight());
    }

    @Test
    void a_drawing_is_stored_as_a_picture() throws IOException {
        var file = Files.writeString(dir.resolve("a.svg"), """
                <svg xmlns="http://www.w3.org/2000/svg" width="24" height="24">
                  <rect width="24" height="24" fill="#00ff00"/>
                </svg>""");

        var image = stored(icons().add(file));

        assertEquals(128, image.getWidth());
        assertEquals(Color.GREEN.getRGB(), image.getRGB(64, 64));
    }

    @Test
    void a_drawing_saved_with_a_byte_order_mark_is_taken() throws IOException {
        var file = Files.writeString(dir.resolve("a.svg"), "\uFEFF" + """
                <svg xmlns="http://www.w3.org/2000/svg" width="24" height="24">
                  <rect width="24" height="24" fill="#00ff00"/>
                </svg>""");

        assertEquals(Color.GREEN.getRGB(), stored(icons().add(file)).getRGB(64, 64));
    }

    @Test
    void a_drawing_cannot_bring_in_other_files() throws IOException {
        var secret = png("secret.png", 24, 24);
        var file = Files.writeString(dir.resolve("a.svg"), """
                <svg xmlns="http://www.w3.org/2000/svg" width="24" height="24">
                  <rect width="2" height="2" fill="#00ff00"/>
                  <image href="%s" width="24" height="24"/>
                </svg>""".formatted(secret.toUri()));

        var image = stored(icons().add(file));

        assertEquals(0, image.getRGB(64, 64) >>> 24);
    }

    @Test
    void what_is_not_a_picture_is_refused() throws IOException {
        var text = Files.writeString(dir.resolve("a.png"), "not a picture");
        var large = Files.write(dir.resolve("b.png"), new byte[2 * 1024 * 1024 + 1]);

        for (var file : List.of(text, large)) {
            assertEquals("icon_file", assertThrows(ModrinthException.class, () -> icons().add(file)).code());
        }
        assertEquals(List.of(), icons().keys());
    }

    @Test
    void only_its_own_keys_name_a_file() throws IOException {
        var key = icons().add(png("a.png", 8, 8));
        Files.writeString(dir.resolve("x"), "x");

        assertTrue(icons().file("user./../../x").isEmpty());
        assertTrue(icons().file("line.house").isEmpty());

        icons().remove(key);

        assertFalse(icons().file(key).isPresent());
        assertEquals(List.of(), icons().keys());
    }

    @Test
    void an_added_picture_is_named_after_its_file_until_removed() throws IOException {
        var key = icons().add(png("Red Flag.png", 8, 8));

        assertEquals("Red Flag", icons().name(key));
        assertEquals(List.of(key), icons().keys());
        icons().remove(key);
        try (var left = Files.list(dir.resolve("icons"))) {
            assertEquals(0, left.count());
        }
    }

    @Test
    void without_a_folder_there_is_nothing_and_nothing_can_be_added() throws IOException {
        var none = UserIcons.none();
        var file = png("a.png", 8, 8);

        assertEquals(List.of(), none.keys());
        assertTrue(none.file("user.00000000-0000-0000-0000-000000000000.png").isEmpty());
        assertThrows(ModrinthException.class, () -> none.add(file));
    }
}
