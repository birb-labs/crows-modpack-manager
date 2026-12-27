package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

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
    void offers_many_icons_in_both_styles() {
        assertTrue(count("line.") >= 150);
        assertTrue(count("pixel.") >= 40);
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

    @Test
    void every_key_draws_and_an_unknown_one_still_does() {
        FxToolkit.run(() -> {
            library.entries().forEach(entry -> assertNotNull(library.node(entry.key(), 16, "#336699")));
            for (var icon : Icon.values()) {
                assertNotNull(library.node(icon.name(), 16, ""));
            }
            assertNotNull(library.node("line.nope", 16, ""));
            assertNotNull(library.node("user.nope.png", 16, ""));
            assertNotNull(library.node("", 16, ""));
        });
    }
}
