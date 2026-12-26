package com.birblabs.crows.app.view;

import javafx.scene.input.KeyEvent;
import javafx.scene.input.KeyCode;
import javafx.event.Event;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import javafx.scene.control.Button;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ConfigPaneTest {
    private static final Path ALPHA = Path.of("alpha");
    private static final List<String> FILES = List.of("options.txt", "config/a.json");
    private final Views views = new Views();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private static ModpacksState.Editor options(String text) {
        return new ModpacksState.Editor(FILES, "options.txt", text);
    }

    private static ModpacksState.Editor json(String text) {
        return new ModpacksState.Editor(FILES, "config/a.json", text);
    }

    private ConfigPane pane() {
        return new ConfigPane(views.record(ModpackActions.class));
    }

    private static void show(ConfigPane pane, ModpacksState.Editor editor) {
        pane.update(Views.MESSAGES, ALPHA, editor, false, false);
    }

    private static TextArea area(ConfigPane pane) {
        return FxToolkit.find(pane, TextArea.class, "config-text");
    }

    private static Button button(ConfigPane pane, String id) {
        return FxToolkit.find(pane, Button.class, id);
    }

    @SuppressWarnings("unchecked")
    private static ListView<String> files(ConfigPane pane) {
        return (ListView<String>) FxToolkit.find(pane, ListView.class, "config-files");
    }

    @Test
    void choosingAFileAsksForIt() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, new ModpacksState.Editor(FILES, null, null));
            assertFalse(area(pane).isEditable());
            assertTrue(button(pane, "config-save").isDisabled());

            files(pane).getSelectionModel().select("config/a.json");

            assertEquals(List.of("openSetting config/a.json"), views.calls);
        });
    }

    @Test
    void savingSendsWhatTheChangeStartedFrom() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, options("fov:1\n"));
            assertTrue(button(pane, "config-save").isDisabled());

            area(pane).setText("fov:2\n");
            button(pane, "config-save").fire();

            assertEquals(List.of("saveSetting options.txt fov:1\n fov:2\n"), views.calls);
            show(pane, options("fov:2\n"));
            assertTrue(button(pane, "config-save").isDisabled());
            assertFalse(pane.edited("options.txt"));
        });
    }

    @Test
    void unsavedTextSurvivesOtherFiles() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, options("fov:1\n"));
            area(pane).setText("fov:2\n");

            show(pane, json("{}"));
            assertEquals("{}", area(pane).getText());
            assertTrue(pane.edited("options.txt"));

            show(pane, options("fov:1\n"));
            assertEquals("fov:2\n", area(pane).getText());
            assertFalse(button(pane, "config-save").isDisabled());
        });
    }

    @Test
    void unsavedTextStaysWithItsInstance() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, options("fov:1\n"));
            area(pane).setText("fov:2\n");

            pane.update(Views.MESSAGES, Path.of("beta"), options("fov:5\n"), false, false);
            assertEquals("fov:5\n", area(pane).getText());
            assertTrue(button(pane, "config-save").isDisabled());

            show(pane, options("fov:1\n"));
            assertEquals("fov:2\n", area(pane).getText());
        });
    }

    @Test
    void aSyntaxErrorIsSavedOnlyOnASecondClick() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, json("{}"));
            area(pane).setText("{\"a\": ");

            button(pane, "config-save").fire();
            assertEquals(List.of(), views.calls);
            assertEquals("Save anyway", button(pane, "config-save").getText());

            button(pane, "config-save").fire();
            assertEquals(List.of("saveSetting config/a.json {} {\"a\": "), views.calls);
        });
    }

    @Test
    void afterBeingToldOfAChangeOutsideTheNextSaveReplacesIt() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, options("fov:1\n"));
            area(pane).setText("fov:2\n");

            // Changed on disk and read again without a word: the old text still is what the change started from.
            show(pane, options("fov:8\n"));
            button(pane, "config-save").fire();
            pane.update(Views.MESSAGES, ALPHA, options("fov:9\n"), false, true);
            assertEquals("fov:2\n", area(pane).getText());
            button(pane, "config-save").fire();

            assertEquals(List.of("saveSetting options.txt fov:1\n fov:2\n", "saveSetting options.txt fov:9\n fov:2\n"),
                    views.calls);
        });
    }

    @Test
    void discardingGoesBackToTheFile() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, options("fov:1\n"));
            area(pane).setText("fov:2\n");

            button(pane, "config-discard").fire();

            assertEquals("fov:1\n", area(pane).getText());
            assertTrue(button(pane, "config-save").isDisabled());
        });
    }

    @Test
    void undoingInTheTextNeverBringsAnotherFile() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, options("fov:1\n"));
            show(pane, json("{}"));

            area(pane).undo();

            assertEquals("{}", area(pane).getText());
        });
    }

    @Test
    void theFieldAboveNarrowsTheFiles() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, new ModpacksState.Editor(FILES, null, null));

            FxToolkit.find(pane, TextField.class, "config-filter").setText("A.J");

            assertEquals(List.of("config/a.json"), files(pane).getItems());
        });
    }

    @Test
    void theSyntaxWarningGoesOnceSaved() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, json("{}"));
            area(pane).setText("{\"a\": ");
            button(pane, "config-save").fire();
            button(pane, "config-save").fire();

            show(pane, json("{\"a\": "));

            assertEquals("Save", button(pane, "config-save").getText());
        });
    }

    @Test
    void theDraftOfADeletedFileCanStillBeSaved() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, options("fov:1\n"));
            area(pane).setText("fov:2\n");
            var gone = new ModpacksState.Editor(List.of("config/a.json"), "options.txt", null);

            pane.update(Views.MESSAGES, ALPHA, gone, false, true);

            assertEquals("fov:2\n", area(pane).getText());
            assertTrue(files(pane).getItems().contains("options.txt"));
            button(pane, "config-save").fire();
            assertEquals(List.of("saveSetting options.txt null fov:2\n"), views.calls);
        });
    }

    @Test
    void aDeletedFileWithoutChangesShowsNothing() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, options("fov:1\n"));

            show(pane, new ModpacksState.Editor(List.of("config/a.json"), "options.txt", null));

            assertEquals("", area(pane).getText());
            assertFalse(area(pane).isEditable());
            assertEquals(List.of("config/a.json"), files(pane).getItems());
        });
    }

    @Test
    void controlSSavesFromAnywhereInTheEditor() {
        FxToolkit.run(() -> {
            var pane = pane();
            show(pane, options("fov:1\n"));
            area(pane).setText("fov:2\n");

            Event.fireEvent(files(pane), new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.S, false, true, false,
                    false));

            assertEquals(List.of("saveSetting options.txt fov:1\n fov:2\n"), views.calls);
        });
    }
}
