package com.birblabs.crows.app.view;

import static com.birblabs.crows.app.view.Views.MESSAGES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;
import java.nio.file.Path;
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
