package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.app.UserIcons;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class CategoryIconsTest {
    @Test
    void every_category_has_a_line_drawing_on_both_sites() {
        var known = new IconLibrary(UserIcons.none()).entries().stream().map(IconLibrary.Entry::key)
                .collect(Collectors.toSet());

        Stream.concat(CategoryIcons.names().stream(), Stream.of("something new")).forEach(name -> {
            var key = CategoryIcons.key(name);
            assertTrue(key.startsWith("line.") && known.contains(key), name + " " + key);
        });
    }

    @Test
    void the_name_is_matched_whatever_its_case() {
        assertEquals(CategoryIcons.key("game mechanics"), CategoryIcons.key("Game mechanics"));
        assertEquals("line.wand-sparkles", CategoryIcons.key("Magic"));
    }
}
