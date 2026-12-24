package com.birblabs.crows.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import javafx.scene.text.Font;

final class Fonts {
    private Fonts() {
    }

    static List<Font> load() {
        return List.of("Barlow-Regular", "Barlow-SemiBold", "BarlowCondensed-ExtraBold").stream()
                .map(Fonts::read)
                .toList();
    }

    // A stream, because loadFont cannot read a file URL that has escaped spaces.
    private static Font read(String name) {
        try (var stream = Fonts.class.getResourceAsStream("fonts/" + name + ".ttf")) {
            return Font.loadFont(stream, 12);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
