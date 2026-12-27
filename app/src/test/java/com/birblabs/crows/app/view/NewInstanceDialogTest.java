package com.birblabs.crows.app.view;

import static com.birblabs.crows.app.view.Views.MESSAGES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import javax.imageio.ImageIO;
import javafx.scene.control.TextField;
import javafx.scene.control.ListView;
import javafx.scene.control.Button;
import java.util.Map;
import java.io.IOException;
import java.awt.image.BufferedImage;
import com.birblabs.crows.modpack.InstanceGroups;
import com.birblabs.crows.app.UserIcons;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javafx.scene.Scene;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class NewInstanceDialogTest {
    private final Views views = new Views();
    private final Instance old = new Instance(Path.of("old"), "Old", "", "1.20.1", Optional.of(Loader.FORGE),
            "47.4.10");

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private ModpacksState.Draft draft(Start chosen, Start... offered) {
        return new ModpacksState.Draft(List.of("1.20.1"), "1.20.1", Optional.of(Loader.FORGE), List.of(), "47.4.10",
                List.of(offered), chosen);
    }

    // The combo box only tells of choices once it has its skin, as it does on screen.
    private NewInstanceDialog shown(Start... offered) {
        var dialog = new NewInstanceDialog(views.record(ModpackActions.class));
        dialog.update(MESSAGES, Locale.US, draft(offered[0], offered), false);
        new Scene(dialog);
        dialog.applyCss();
        dialog.layout();
        return dialog;
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<Start> box(NewInstanceDialog dialog) {
        return FxToolkit.find(dialog, ComboBox.class, "new-start");
    }

    @Test
    void theStartBoxOffersWhatTheVersionHasAndReportsTheChoice() {
        FxToolkit.run(() -> {
            var offered = new Start[] {new Start.None(), new Start.Recommended(13), new Start.Copy(old)};
            var dialog = shown(offered);
            var box = box(dialog);

            assertTrue(box.isVisible());
            assertEquals(List.of(MESSAGES.get("modpacks.start.none"),
                            MESSAGES.get("modpacks.start.recommended", 13),
                            MESSAGES.get("modpacks.start.copy", "Old", "1.20.1 Forge")),
                    box.getItems().stream().map(box.getConverter()::toString).toList());
            assertEquals(new Start.None(), box.getValue());
            dialog.update(MESSAGES, Locale.US, draft(new Start.Copy(old), offered), false);
            assertTrue(views.calls.isEmpty(), "showing is not choosing");

            box.setValue(new Start.Recommended(13));

            assertEquals(List.of("startWith Recommended[mods=13]"), views.calls);
        });
    }

    @Test
    void withNothingElseToOfferTheStartBoxIsAway() {
        FxToolkit.run(() -> {
            var box = box(shown(new Start.None()));

            assertFalse(box.isVisible());
            assertFalse(box.isManaged());
        });
    }

    private ModpacksState.Draft versions(String chosen, String... offered) {
        return new ModpacksState.Draft(List.of(offered), chosen, Optional.empty(), List.of(), "",
                List.of(new Start.None()), new Start.None());
    }

    @Test
    @SuppressWarnings("unchecked")
    void versionsSitUnderTheNameOfTheirUpdate() {
        var shown = new java.util.ArrayList<ComboBox<NewInstanceDialog.Line>>();
        FxToolkit.run(() -> {
            var dialog = new NewInstanceDialog(views.record(ModpackActions.class));
            dialog.update(MESSAGES, Locale.US,
                    versions("27.1", "27.1", "1.21.11", "1.21.1", "1.21", "1.3.2"), false);
            // Like the start box, it only tells of choices once it has its skin.
            new Scene(dialog);
            dialog.applyCss();
            dialog.layout();
            var box = (ComboBox<NewInstanceDialog.Line>) FxToolkit.find(dialog, ComboBox.class, "new-minecraft");

            assertEquals(List.of("# 27.1", "27.1", "# Mounts of Mayhem", "1.21.11", "# Tricky Trials", "1.21.1",
                            "1.21", "# 1.3", "1.3.2"),
                    box.getItems().stream().map(line -> (line.version() == null ? "# " : "")
                            + box.getConverter().toString(line)).toList());
            assertEquals("27.1", box.getValue().version());

            var heading = box.getCellFactory().call(new ListView<>());
            heading.updateListView(new ListView<>(box.getItems()));
            heading.updateIndex(2);
            assertTrue(heading.isDisabled());
            heading.updateIndex(3);
            assertFalse(heading.isDisabled());
            assertTrue(views.calls.isEmpty(), "showing is not choosing");

            shown.add(box);
        });
        var box = shown.getFirst();

        // The arrow keys pass over a heading in either direction.
        FxToolkit.run(() -> box.getSelectionModel().select(2));
        FxToolkit.run(() -> {
            assertEquals("1.21.11", box.getValue().version());
            box.getSelectionModel().select(2);
        });
        FxToolkit.run(() -> {
            assertEquals("27.1", box.getValue().version());
            assertEquals("choose 1.21.11 null null", views.calls.getFirst());
        });
    }

    @Test
    void theIconIsChosenAmongPrismsAndTheUsersOwn(@TempDir Path dir) throws IOException {
        var mine = new UserIcons(dir.resolve("mine"));
        var picture = dir.resolve("Bird.png");
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB), "png", picture.toFile());
        var key = mine.add(picture);
        FxToolkit.run(() -> {
            var dialog = new NewInstanceDialog(views.record(ModpackActions.class), InstanceIcons.none(), mine,
                    Optional::empty);
            var draft = new ModpacksState.Draft(List.of("1.20.1"), "1.20.1", Optional.empty(), List.of(), "",
                    List.of(new Start.None()), new Start.None(), Map.of("MyPrism", dir.resolve("MyPrism.png")));
            dialog.update(MESSAGES, Locale.US, draft, false);
            FxToolkit.find(dialog, TextField.class, "new-name").setText("Pack");

            FxToolkit.find(dialog, Button.class, "new-icon").fire();
            var creeper = FxToolkit.find(dialog, ToggleButton.class, "icon-creeper");
            assertEquals("Creeper", creeper.getTooltip().getText());
            assertTrue(FxToolkit.find(dialog, ToggleButton.class, "icon-MyPrism") != null);
            creeper.fire();
            FxToolkit.find(dialog, Button.class, "new-create").fire();

            FxToolkit.find(dialog, Button.class, "new-icon").fire();
            var styles = FxToolkit.find(dialog, ToggleButton.class, "icon-style-MINE");
            styles.fire();
            FxToolkit.find(dialog, ToggleButton.class, "icon-" + key).fire();
            FxToolkit.find(dialog, Button.class, "new-create").fire();

            assertEquals(List.of("create Pack creeper  ", "create Pack " + key + "  "), views.calls);
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void theGroupOrSubgroupIsChosenFromAList() {
        FxToolkit.run(() -> {
            var dialog = new NewInstanceDialog(views.record(ModpackActions.class));
            var inner = new InstanceGroups.View("Inner", "", "", List.of(), List.of(), "s1");
            var groups = List.of(new InstanceGroups.View("Outer", "", "", List.of(), List.of(inner), ""),
                    new InstanceGroups.View("", "", "", List.of(), List.of(), ""));
            dialog.update(MESSAGES, Locale.US, versions("1.20.1", "1.20.1"), groups, false);
            var box = (ComboBox<NewInstanceDialog.Place>) FxToolkit.find(dialog, ComboBox.class, "new-group");
            FxToolkit.find(dialog, TextField.class, "new-name").setText("Pack");

            assertEquals(List.of(MESSAGES.get("groups.none"), "Outer", "Outer / Inner"),
                    box.getItems().stream().map(box.getConverter()::toString).toList());
            box.getSelectionModel().select(2);
            FxToolkit.find(dialog, Button.class, "new-create").fire();

            assertEquals(List.of("create Pack default Outer s1"), views.calls);
        });
    }

    @Test
    void loaderButtonsShowTheMarkAndKeepTheirName() {
        FxToolkit.run(() -> {
            var dialog = shown(new Start.None());

            var fabric = FxToolkit.find(dialog, ToggleButton.class, "loader-FABRIC");

            assertEquals("", fabric.getText());
            assertEquals("Fabric", fabric.getAccessibleText());
            assertEquals("loader-fabric", fabric.getGraphic().getId());
            assertEquals("Fabric", fabric.getTooltip().getText());
        });
    }
}
