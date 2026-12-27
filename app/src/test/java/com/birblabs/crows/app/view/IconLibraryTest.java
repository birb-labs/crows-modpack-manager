package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.nio.file.Files;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import org.junit.jupiter.api.io.TempDir;

class IconLibraryTest {
    private final IconLibrary library = new IconLibrary(new UserIcons(Path.of("build/no-icons")));

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private long count(String prefix) {
        return library.entries().stream().filter(entry -> entry.key().startsWith(prefix)).count();
    }

    @Test
    void offers_many_line_icons_and_no_other_kind() {
        assertTrue(count("line.") >= 150);
        assertEquals(library.entries().size(), count("line."));
        assertEquals(library.entries().size(), library.entries().stream().map(IconLibrary.Entry::key).distinct()
                .count());
    }

    @Test
    void every_icon_and_category_is_named_in_each_language() {
        for (var language : Language.values()) {
            var messages = Messages.load(language);
            for (var entry : library.entries()) {
                assertTrue(IconLibrary.CATEGORIES.contains(entry.category()), entry.key());
                var name = library.name(messages, entry.key());
                assertFalse(name.isBlank() || name.contains("icon."), language + " " + entry.key());
            }
            for (var category : IconLibrary.CATEGORIES) {
                assertFalse(messages.get("icon.category." + category).contains("icon."), category);
            }
        }
    }

    private static Image shown(Node node) {
        return ((ImageView) ((StackPane) node).getChildren().getFirst()).getImage();
    }

    @Test
    void a_picture_of_the_users_is_read_once(@TempDir Path dir) throws IOException {
        var users = new UserIcons(dir.resolve("icons"));
        var key = users.add(Files.writeString(dir.resolve("a.svg"), """
                <svg xmlns="http://www.w3.org/2000/svg" width="24" height="24">
                  <rect width="24" height="24" fill="#00ff00"/>
                </svg>"""));
        FxToolkit.run(() -> {
            var first = shown(new IconLibrary(users).node(key, 16, ""));

            assertSame(first, shown(new IconLibrary(users).node(key, 32, "")));
            users.remove(key);
            assertFalse(new IconLibrary(users).node(key, 16, "") instanceof StackPane);
        });
    }

    @Test
    void every_key_draws_and_an_unknown_one_still_does() {
        FxToolkit.run(() -> {
            library.entries().forEach(entry -> assertNotNull(library.node(entry.key(), 16, "#336699")));
            for (var icon : Icon.values()) {
                assertNotNull(library.node(icon.name(), 16, ""));
            }
            assertNotNull(library.node("line.nope", 16, ""));
            assertFalse(library.node("pixel.sword", 16, "") instanceof StackPane, "drawn as a folder");
            assertNotNull(library.node("user.nope.png", 16, ""));
            assertNotNull(library.node("", 16, ""));
        });
    }
}
