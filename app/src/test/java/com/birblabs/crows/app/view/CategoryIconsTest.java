package com.birblabs.crows.app.view;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.app.UserIcons;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class CategoryIconsTest {
    @Test
    void every_category_has_a_picture_of_each_style_that_exists() {
        var known = new IconLibrary(UserIcons.none()).entries().stream().map(IconLibrary.Entry::key)
                .collect(Collectors.toSet());

        Stream.concat(CategoryIcons.names().stream(), Stream.of("something new")).forEach(name -> {
            var line = CategoryIcons.key(MODRINTH, name);
            var pixel = CategoryIcons.key(CURSEFORGE, name);
            assertTrue(line.startsWith("line.") && known.contains(line), name + " " + line);
            assertTrue(pixel.startsWith("pixel.") && known.contains(pixel), name + " " + pixel);
        });
    }

    @Test
    void the_name_is_matched_whatever_its_case() {
        assertEquals(CategoryIcons.key(MODRINTH, "game mechanics"), CategoryIcons.key(MODRINTH, "Game mechanics"));
        assertEquals("line.wand-sparkles", CategoryIcons.key(MODRINTH, "Magic"));
        assertEquals("pixel.wand", CategoryIcons.key(CURSEFORGE, "Magic"));
    }
}
