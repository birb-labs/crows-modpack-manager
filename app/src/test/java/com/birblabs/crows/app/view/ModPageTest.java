package com.birblabs.crows.app.view;

import javafx.scene.input.DragEvent;
import static org.junit.jupiter.api.Assertions.assertSame;
import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ItemKeys;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.Shelf;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModPageTest {
    private final Views views = new Views();

    @TempDir
    Path dir;

    @BeforeAll
    static void display() {
        FxToolkit.require();
    }

    private ModPage page(ModpacksState.Open open) {
        var page = new ModPage(views.record(ModpackActions.class), uri -> {},
                new RemoteImages(Runnable::run, () -> {}));
        page.update(Views.MESSAGES, Locale.US, open, false, true);
        return page;
    }

    private static ModpacksState.Page project() {
        var project = new Project(CURSEFORGE, "5", "jade", "Jade", "Snownee", "Short", "", "", 10, 0, "", List.of(),
                List.of(), Map.of(), "", "");
        return new ModpacksState.Page(project, Optional.of(new ProjectRef(MODRINTH, "jade")));
    }

    private Installed installed(String record) throws IOException {
        Optional<ModRecord> read = Optional.empty();
        if (record != null) {
            read = ModRecord.read(Files.writeString(dir.resolve("jade.pw.toml"), record));
        }
        var jar = Files.writeString(dir.resolve("jade.jar"), "jade");
        return new Installed(jar, true, false, read, Optional.empty());
    }

    @Test
    void theSiteSwitchAsksForTheOtherSide() {
        var open = Opens.of().page(project()).panel(new ModpacksState.Panel(null, false, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);

            FxToolkit.find(page, ToggleButton.class, "provider-side-CURSEFORGE").fire();
            assertEquals(List.of(), views.calls);

            FxToolkit.find(page, ToggleButton.class, "provider-side-MODRINTH").fire();
            assertEquals(List.of("viewOther"), views.calls);
        });
    }

    @Test
    void aMissingDependencyCanBeInstalledFromTheDetails() throws IOException {
        var item = installed("filename = 'jade.jar'\nname = 'Jade'\n[update.modrinth]\nmod-id = 'j'\nversion = '1'\n");
        var lib = new ProjectRef(MODRINTH, "lib");
        var facts = new Insight.Facts(List.of(new Insight.Link(lib, "Some Library", Optional.empty(),
                Insight.State.MISSING)), List.of(), List.of(), List.of(), List.of(), false);
        var open = Opens.of().installed(item).facts(Map.of(item.file(), facts))
                .panel(new ModpacksState.Panel(item.file(), true, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);

            FxToolkit.find(page, Button.class, "install-dependency-lib").fire();

            assertEquals(List.of("install " + lib + " null"), views.calls);
        });
    }

    @Test
    void aFileNobodyKnowsOnlyHasItsDetails() throws IOException {
        var item = installed(null);
        var open = Opens.of().installed(item).panel(new ModpacksState.Panel(item.file(), true, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);

            FxToolkit.find(page, ToggleButton.class, "page-DETAILS");
            assertThrows(AssertionError.class, () -> FxToolkit.find(page, ToggleButton.class, "page-DESCRIPTION"));
            FxToolkit.find(page, Button.class, "page-close").fire();
            assertEquals(List.of("closePage"), views.calls);
        });
    }

    @Test
    void theOtherVersionsAreOneButtonAway() {
        var open = Opens.of().page(project()).panel(new ModpacksState.Panel(null, false, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);

            FxToolkit.find(page, Button.class, "page-versions").fire();

            assertEquals(List.of("versions " + new ProjectRef(CURSEFORGE, "5") + " "
                    + Optional.of(new ProjectRef(MODRINTH, "jade"))), views.calls);
        });
    }

    @Test
    void theTagMenuOutlivesARedraw() throws IOException {
        var item = installed("filename = 'jade.jar'\nname = 'Jade'\n[update.modrinth]\nmod-id = 'j'\nversion = '1'\n");
        var open = Opens.of().installed(item).panel(new ModpacksState.Panel(item.file(), true, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);
            var menu = FxToolkit.find(page, javafx.scene.control.MenuButton.class, "page-tags");

            page.update(Views.MESSAGES, Locale.US, open, false, true);

            assertSame(menu, FxToolkit.find(page, javafx.scene.control.MenuButton.class, "page-tags"));
        });
    }

    private static final ModpacksState.Panel DETAILS = new ModpacksState.Panel(null, true, 1);

    private ModpacksState.Open showing(Installed shown, Installed other, Shelf shelf) {
        return Opens.of().installed(shown, other).shelf(shelf)
                .panel(new ModpacksState.Panel(shown.file(), true, 1)).build();
    }

    private static TextArea note(ModPage page) {
        return FxToolkit.find(page, TextArea.class, "page-note");
    }

    private Installed jar(String name) throws IOException {
        var jar = Files.writeString(dir.resolve(name), name);
        return new Installed(jar, true, false, Optional.empty(), Optional.empty());
    }

    @Test
    void aNoteGoesToTheItemItWasTypedFor() throws IOException {
        var first = jar("first.jar");
        var second = jar("second.jar");
        var shelf = Shelf.EMPTY.note(List.of(), ItemKeys.written(second, Optional.empty()), "kept");
        FxToolkit.run(() -> {
            var page = page(showing(first, second, shelf));
            note(page).setText("typed");

            page.update(Views.MESSAGES, Locale.US, showing(second, first, shelf), false, true);

            assertEquals(List.of(noted(first, "typed")), views.calls);
            assertEquals("kept", note(page).getText());
        });
    }

    @Test
    void aRedrawKeepsWhatIsBeingTyped() throws IOException {
        var first = jar("first.jar");
        var second = jar("second.jar");
        FxToolkit.run(() -> {
            var page = page(showing(first, second, Shelf.EMPTY));
            var area = note(page);
            area.setText("typed");
            area.positionCaret(2);

            page.update(Views.MESSAGES, Locale.US, showing(first, second, Shelf.EMPTY), true, true);

            assertSame(area, note(page));
            assertEquals("typed", area.getText());
            assertEquals(2, area.getCaretPosition());
            assertEquals(List.of(), views.calls);
        });
    }

    @Test
    void aNoteIsSavedWhenTheFieldIsLeftAndWhenThePanelGoes() throws IOException {
        var first = jar("first.jar");
        var second = jar("second.jar");
        FxToolkit.run(() -> {
            var page = page(showing(first, second, Shelf.EMPTY));
            var elsewhere = new Button();
            var stage = new Stage();
            stage.setScene(new Scene(new VBox(page, elsewhere), 500, 500));
            stage.show();
            note(page).requestFocus();
            note(page).setText("one");

            elsewhere.requestFocus();
            note(page).setText("two");
            page.leave();
            page.leave();

            stage.hide();
            assertEquals(List.of(noted(first, "one"), noted(first, "two")), views.calls);
        });
    }

    @Test
    void thereIsNoNoteForAProjectThatIsNotInstalled() {
        var open = Opens.of().page(project()).panel(DETAILS).build();
        FxToolkit.run(() -> assertFalse(note(page(open)).getParent().isVisible()));
    }

    private static String noted(Installed item, String text) {
        return "note " + Opens.of().build().instance() + " " + item + " Optional.empty " + text;
    }

    private static MouseEvent mouse(EventType<MouseEvent> type) {
        return new MouseEvent(type, 5, 5, 5, 5, MouseButton.PRIMARY, 1, false, false, false, false,
                type == MouseEvent.MOUSE_PRESSED, false, false, true, false, true, null);
    }

    @Test
    void savingWaitsForTheClickThatTookTheFocus() throws IOException {
        var first = jar("first.jar");
        var second = jar("second.jar");
        var stage = new Stage[1];
        FxToolkit.run(() -> {
            var page = page(showing(first, second, Shelf.EMPTY));
            var elsewhere = new Button();
            stage[0] = new Stage();
            stage[0].setScene(new Scene(new VBox(page, elsewhere), 500, 500));
            stage[0].show();
            note(page).requestFocus();
            note(page).setText("one");

            Event.fireEvent(elsewhere, mouse(MouseEvent.MOUSE_PRESSED));
            elsewhere.requestFocus();
            // Saving redraws the screen, which would take the button away from under the pointer.
            assertEquals(List.of(), views.calls);
            Event.fireEvent(elsewhere, mouse(MouseEvent.MOUSE_RELEASED));
        });
        FxToolkit.run(() -> stage[0].hide());

        assertEquals(List.of(noted(first, "one")), views.calls);
    }

    @Test
    void textThatCouldNotBeSavedStaysInTheField() throws IOException {
        var first = jar("first.jar");
        var second = jar("second.jar");
        FxToolkit.run(() -> {
            var page = page(showing(first, second, Shelf.EMPTY));
            views.refusing = true;
            note(page).setText("typed");

            page.leave();
            page.update(Views.MESSAGES, Locale.US, showing(first, second, Shelf.EMPTY), false, true);
            assertEquals("typed", note(page).getText());

            page.update(Views.MESSAGES, Locale.US, showing(second, first, Shelf.EMPTY), false, true);
            assertEquals("", note(page).getText());
            views.refusing = false;
            page.update(Views.MESSAGES, Locale.US, showing(first, second, Shelf.EMPTY), false, true);
            assertEquals("typed", note(page).getText());
            views.calls.clear();
            page.leave();
            page.leave();

            assertEquals(List.of(noted(first, "typed")), views.calls);
        });
    }

    @Test
    void renamingTheFileUnderTheFieldKeepsTheCaret() throws IOException {
        var first = jar("first.jar");
        var second = jar("second.jar");
        var off = new Installed(dir.resolve("first.jar.disabled"), false, false, Optional.empty(), Optional.empty());
        FxToolkit.run(() -> {
            var page = page(showing(first, second, Shelf.EMPTY));
            note(page).setText("typed");
            note(page).positionCaret(3);

            page.update(Views.MESSAGES, Locale.US, showing(off, second, Shelf.EMPTY), false, true);

            assertEquals("typed", note(page).getText());
            assertEquals(3, note(page).getCaretPosition());
            assertEquals(List.of(), views.calls);
        });
    }

    @Test
    void aDragThatTookTheFocusStillSaves() throws IOException {
        var first = jar("first.jar");
        var second = jar("second.jar");
        var stage = new Stage[1];
        FxToolkit.run(() -> {
            var page = page(showing(first, second, Shelf.EMPTY));
            var elsewhere = new Button();
            stage[0] = new Stage();
            stage[0].setScene(new Scene(new VBox(page, elsewhere), 500, 500));
            stage[0].show();
            note(page).requestFocus();
            note(page).setText("one");

            Event.fireEvent(elsewhere, mouse(MouseEvent.MOUSE_PRESSED));
            elsewhere.requestFocus();
            Event.fireEvent(elsewhere, new DragEvent(DragEvent.DRAG_DONE, null, 5, 5, 5, 5, null, elsewhere, null,
                    null));
        });
        FxToolkit.run(() -> stage[0].hide());

        assertEquals(List.of(noted(first, "one")), views.calls);
    }

    @Test
    void aLongPasteIsCutToTheLimit() throws IOException {
        var first = jar("first.jar");
        var second = jar("second.jar");
        FxToolkit.run(() -> {
            var page = page(showing(first, second, Shelf.EMPTY));

            note(page).insertText(0, "x".repeat(3000));

            assertEquals(Shelf.NOTE_LIMIT, note(page).getText().length());
            assertEquals(Shelf.NOTE_LIMIT, note(page).getCaretPosition());
        });
    }
}
