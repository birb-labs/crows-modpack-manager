package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertSame;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.ModCollection;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.UserLibrary;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CollectionsPaneTest {
    private final Views views = new Views();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private static UserLibrary library() {
        return UserLibrary.empty()
                .createCollection("kit", "Kit")
                .add("kit", List.of(new ModCollection.Entry(ContentKind.MOD, MODRINTH, "sodium", "Sodium"),
                        new ModCollection.Entry(ContentKind.SHADER, MODRINTH, "bsl", "BSL")));
    }

    private static ModpacksState.Summary summary(String folder, String name, Optional<Loader> loader) {
        var instance = new Instance(Path.of(folder), name, "", "1.20.1", loader, "");
        return new ModpacksState.Summary(instance, Optional.empty(), 0);
    }

    private CollectionsPane shown(UserLibrary library) {
        var pane = new CollectionsPane(views.record(ModpackActions.class), url -> null);
        pane.update(Views.MESSAGES, library, List.of(summary("alpha", "Alpha", Optional.of(Loader.FORGE)),
                summary("vanilla", "Vanilla", Optional.empty())), Map.of(), false);
        new Scene(pane, 900, 600);
        return pane;
    }

    private static List<String> texts(Parent root) {
        var found = new ArrayList<String>();
        var queue = new ArrayList<javafx.scene.Node>(List.of(root));
        while (!queue.isEmpty()) {
            var node = queue.removeFirst();
            if (node instanceof Label label) {
                found.add(label.getText());
            }
            if (node instanceof javafx.scene.control.ScrollPane scroll && scroll.getSkin() == null) {
                queue.add(scroll.getContent());
            }
            if (node instanceof Parent parent) {
                queue.addAll(parent.getChildrenUnmodifiable());
            }
        }
        return found;
    }

    @Test
    void aCollectionListsItsItemsByKind() {
        FxToolkit.run(() -> {
            var pane = shown(library());

            FxToolkit.find(pane, Button.class, "collection-kit").fire();

            assertTrue(views.calls.contains("describeEntries kit"), views.calls.toString());
            assertTrue(texts(pane).contains("Sodium"));
            assertFalse(texts(pane).contains("BSL"));

            FxToolkit.find(pane, ToggleButton.class, "collection-kind-SHADER").fire();
            assertTrue(texts(pane).contains("BSL"));
            assertFalse(texts(pane).contains("Sodium"));

            FxToolkit.find(pane, Button.class, "entry-remove-bsl").fire();
            assertTrue(views.calls.getLast().startsWith("removeFromCollection kit Entry[kind=SHADER"),
                    views.calls.getLast());
        });
    }

    @Test
    void openingACollectionKeepsTheFocusInThePane() {
        FxToolkit.run(() -> {
            var pane = shown(library());
            var card = FxToolkit.find(pane, Button.class, "collection-kit");
            card.requestFocus();

            card.fire();

            assertEquals(FxToolkit.find(pane, Button.class, "collection-back"), pane.getScene().getFocusOwner());
        });
    }

    @Test
    void theEntryThatMakesACollectionIsToldApart() {
        var entries = CollectionMenu.entries(UserLibrary.empty().createCollection("kit", "New collection"),
                Views.MESSAGES, id -> {});

        assertEquals(List.of("New collection", "New collection..."),
                entries.stream().map(entry -> entry.getText()).filter(text -> text != null).toList());
    }

    @Test
    void theCardsHaveOneHeight() {
        FxToolkit.run(() -> {
            var pane = shown(library());
            pane.getScene().getRoot().applyCss();
            pane.getScene().getRoot().layout();

            assertEquals(FxToolkit.find(pane, Button.class, "new-collection").getHeight(),
                    FxToolkit.find(pane, Button.class, "collection-kit").getHeight());
        });
    }

    @Test
    void installIsOfferedPerInstance() {
        FxToolkit.run(() -> {
            var pane = shown(library());
            FxToolkit.find(pane, Button.class, "collection-kit").fire();

            var menu = FxToolkit.find(pane, MenuButton.class, "collection-install");
            assertEquals(List.of("collection-install-alpha", "collection-install-vanilla"),
                    menu.getItems().stream().map(item -> item.getId()).toList());
            assertFalse(menu.getItems().get(0).isDisable());
            assertTrue(menu.getItems().get(1).isDisable());

            menu.getItems().get(0).fire();

            assertTrue(views.calls.getLast().startsWith("installCollection kit MOD Instance[root=alpha"),
                    views.calls.getLast());
        });
    }

    @Test
    void deletingACollectionNeedsTwoClicks() {
        FxToolkit.run(() -> {
            var pane = shown(library());
            FxToolkit.find(pane, Button.class, "collection-kit").fire();
            var before = views.calls.size();

            var delete = FxToolkit.find(pane, Button.class, "collection-delete");
            delete.fire();
            assertEquals(before, views.calls.size());
            delete.fire();

            assertEquals("deleteCollection kit", views.calls.getLast());
            pane.update(Views.MESSAGES, UserLibrary.empty(), List.of(), Map.of(), false);
            assertThrows(AssertionError.class, () -> FxToolkit.find(pane, Button.class, "collection-back"));
        });
    }

    @Test
    void aSearchResultCanBeCollected() {
        var project = new Project(MODRINTH, "b", "b", "B", "maker", "Does b", "", "", 1, 0, "", List.of(),
                List.of(), Map.of(), "", "both");
        var open = new ModpacksState.Open(
                new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.empty(), ""), ContentKind.MOD, true, "",
                List.of(), Map.of(), List.of(new Discovery.Listing(project, Optional.empty())), false, Map.of(), null,
                null, List.of(), null, Map.of(), List.of(), Map.of(), Map.of(), Map.of(), null, null,
                com.birblabs.crows.modpack.Shelf.EMPTY, null, null, new ModpacksState.Searching(
                        com.birblabs.crows.modpack.SearchFilters.of("1.20.1", Optional.empty()), List.of(), List.of()), null);
        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);
            pane.library(library());
            pane.update(Views.MESSAGES, Locale.US, open, Column.defaults(), false);
            var row = SearchPane.row(open.results().getFirst(), null, false);
            var actions = new VBox();
            actions.getChildren().setAll(pane.actions(row));

            var menu = FxToolkit.find(actions, MenuButton.class, "collect-b");
            menu.getItems().getFirst().fire();
            assertEquals("collectProject kit New collection " + new ProjectRef(MODRINTH, "b") + " B",
                    views.calls.getLast());

            menu.getItems().getLast().fire();
            assertEquals("collectProject  New collection " + new ProjectRef(MODRINTH, "b") + " B",
                    views.calls.getLast());
        });
    }

    @Test
    void aPlanWithNothingToAddSaysSo() {
        FxToolkit.run(() -> {
            var dialog = new InstallDialog(views.record(ModpackActions.class));
            dialog.update(Views.MESSAGES, Locale.US,
                    new InstallPlan(List.of(), List.of(), List.of(), List.of(), List.of(), List.of()), Optional.empty(),
                    false);

            assertTrue(texts(dialog).contains(Views.MESSAGES.get("modpacks.nothing_to_install")));
        });
    }

    @Test
    void theMenuAndAnArmedDeleteOutliveWhatArrivesLater() {
        FxToolkit.run(() -> {
            var pane = shown(library());
            FxToolkit.find(pane, Button.class, "collection-kit").fire();
            var menu = FxToolkit.find(pane, MenuButton.class, "collection-install");
            var delete = FxToolkit.find(pane, Button.class, "collection-delete");
            delete.fire();

            pane.imagesArrived();
            pane.update(Views.MESSAGES, library().describeCollection("kit", "Text"), List.of(
                    summary("alpha", "Alpha", Optional.of(Loader.FORGE)),
                    summary("vanilla", "Vanilla", Optional.empty())), Map.of(), false);

            assertSame(menu, FxToolkit.find(pane, MenuButton.class, "collection-install"));
            assertSame(delete, FxToolkit.find(pane, Button.class, "collection-delete"));
            delete.fire();
            assertEquals("deleteCollection kit", views.calls.getLast());
        });
    }

    @Test
    void reopeningACollectionStartsAtItsMods() {
        FxToolkit.run(() -> {
            var pane = shown(library());
            FxToolkit.find(pane, Button.class, "collection-kit").fire();
            FxToolkit.find(pane, ToggleButton.class, "collection-kind-SHADER").fire();
            FxToolkit.find(pane, Button.class, "collection-back").fire();

            FxToolkit.find(pane, Button.class, "collection-kit").fire();

            assertTrue(FxToolkit.find(pane, ToggleButton.class, "collection-kind-MOD").isSelected());
            assertTrue(texts(pane).contains("Sodium"));
        });
    }
}
