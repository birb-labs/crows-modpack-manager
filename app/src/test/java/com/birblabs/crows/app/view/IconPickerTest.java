package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.app.UserIcons;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IconPickerTest {
    @TempDir
    Path folder;

    private final List<String> chosen = new ArrayList<>();
    private Path picked;
    private UserIcons users;

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private IconPicker shown(String selected) {
        users = new UserIcons(folder.resolve("icons"));
        var picker = new IconPicker(new IconLibrary(users), users, Views.MESSAGES,
                () -> Optional.ofNullable(picked), selected, chosen::add);
        new Scene(picker, 600, 500);
        laid(picker);
        return picker;
    }

    private static void laid(IconPicker picker) {
        picker.applyCss();
        picker.layout();
    }

    private static void press(IconPicker picker, String id) {
        FxToolkit.find(picker, ButtonBase.class, id).fire();
        laid(picker);
    }

    private Path png(String name) {
        try {
            var file = folder.resolve(name);
            ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB), "png", file.toFile());
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean present(IconPicker picker, String id) {
        return picker.lookupAll("*").stream().anyMatch(node -> id.equals(node.getId()));
    }

    @Test
    void offersLineIconsNamedOnHoverAndPassesTheOnePicked() {
        FxToolkit.run(() -> {
            var picker = shown("line.sword");

            var sword = FxToolkit.find(picker, ToggleButton.class, "icon-line.sword");
            assertTrue(sword.isSelected());
            assertEquals(Views.MESSAGES.get("icon.line.sword"), sword.getTooltip().getText());
            press(picker, "icon-line.star");

            assertEquals(List.of("line.star"), chosen);
        });
    }

    @Test
    void pickingTheSameIconAgainTakesItAway() {
        FxToolkit.run(() -> {
            var picker = shown("line.star");

            press(picker, "icon-line.star");

            assertEquals(List.of(""), chosen);
        });
    }

    @Test
    void theSearchLeavesOnlyNamesThatMatch() {
        FxToolkit.run(() -> {
            var picker = shown("");

            FxToolkit.find(picker, TextField.class, "icon-search")
                    .setText(Views.MESSAGES.get("icon.line.sword").toUpperCase());
            laid(picker);

            assertTrue(present(picker, "icon-line.sword"));
            assertTrue(!present(picker, "icon-line.leaf"));
        });
    }

    @Test
    void showsThePixelIcons() {
        FxToolkit.run(() -> {
            var picker = shown("");

            press(picker, "icon-style-PIXEL");

            var first = new IconLibrary(users).entries().stream()
                    .filter(entry -> entry.key().startsWith("pixel."))
                    .findFirst().orElseThrow();
            assertTrue(present(picker, "icon-" + first.key()));
            assertTrue(!present(picker, "icon-line.sword"));
        });
    }

    @Test
    void anUploadIsAddedPickedAndCanBeRemoved() {
        FxToolkit.run(() -> {
            var picker = shown("");
            press(picker, "icon-style-MINE");
            picked = png("My Flag.png");

            press(picker, "icon-upload");

            var key = users.keys().getFirst();
            assertEquals(List.of(key), chosen);
            var button = FxToolkit.find(picker, ToggleButton.class, "icon-" + key);
            assertTrue(button.isSelected());
            assertEquals("My Flag", button.getTooltip().getText());

            press(picker, "icon-remove-" + key);

            assertEquals(List.of(), users.keys());
            assertEquals(List.of(key, ""), chosen);
            assertTrue(!present(picker, "icon-" + key));
        });
    }

    @Test
    void aBadFileSaysSoAndAddsNothing() {
        FxToolkit.run(() -> {
            var picker = shown("");
            press(picker, "icon-style-MINE");
            try {
                picked = Files.writeString(folder.resolve("note.png"), "not a picture");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }

            press(picker, "icon-upload");

            var error = FxToolkit.find(picker, Label.class, "icon-error");
            assertEquals(Views.MESSAGES.get("error.icon_file"), error.getText());
            assertTrue(error.isVisible());
            assertEquals(List.of(), chosen);
        });
    }

    @Test
    void onlyTheUsersIconsCanBeRemoved() {
        FxToolkit.run(() -> {
            var picker = shown("");

            assertNull(picker.lookup("#icon-remove-line.sword"));
            assertNotNull(FxToolkit.find(picker, TextField.class, "icon-search"));
            assertTrue(picker.lookupAll("*").stream()
                    .noneMatch(node -> node.getId() != null && node.getId().startsWith("icon-remove-")));
        });
    }
}
