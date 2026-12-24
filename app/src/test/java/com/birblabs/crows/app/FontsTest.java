package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Objects;
import javafx.scene.text.Font;
import org.junit.jupiter.api.Test;

class FontsTest {
    @Test
    void loads_the_bundled_fonts_from_any_folder() {
        assertEquals(3, Fonts.load().stream().filter(Objects::nonNull).map(Font::getFamily).count());
    }
}
