package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.FileRef;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ProjectVersion;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.TableView;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SearchPaneTest {
    private final Views views = new Views();

    @TempDir
    Path dir;

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private static Project project(String id) {
        return new Project(MODRINTH, id, id, id.toUpperCase(), "maker", "Does " + id, "", "", 1, 0, "", List.of(),
                List.of(), Map.of(), "", "both");
    }

    private static ProjectVersion version(String id) {
        return new ProjectVersion(MODRINTH, id + "-9", id, id, "9.1", "release", "2026-01-01T00:00:00Z", "",
                List.of("forge"), List.of("1.20.1"), List.of(), new FileRef("", id + ".jar", "sha1", "", 1));
    }

    @Test
    void a_result_shows_its_latest_version_maker_and_other_site() {
        var listing = new Discovery.Listing(project("b"), Optional.of(new ProjectRef(CURSEFORGE, "7")));

        var row = SearchPane.row(listing, version("b"), false);

        assertEquals("Does b", row.subtitle());
        assertEquals("9.1", row.version());
        assertEquals(List.of("forge"), row.loaders());
        assertEquals(List.of("maker"), row.creators());
        assertEquals(CURSEFORGE, row.otherSource());
        assertEquals("", SearchPane.row(listing, null, false).version());
    }

    @Test
    void what_is_installed_shows_a_check_instead_of_install() throws IOException {
        var file = Files.writeString(dir.resolve("a.pw.toml"),
                "filename = 'a.jar'\n[update.modrinth]\nmod-id = 'a'\nversion = '1'\n");
        var installed = new Installed(dir.resolve("a.jar"), true, false, ModRecord.read(file), Optional.of(file));
        var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.empty(), "");
        var results = List.of(new Discovery.Listing(project("a"), Optional.empty()),
                new Discovery.Listing(project("b"), Optional.empty()));
        var open = new ModpacksState.Open(instance, ContentKind.MOD, true, "", List.of(installed), Map.of(), results,
                false, Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(), Map.of(), Map.of(), null, null,
                com.birblabs.crows.modpack.Shelf.EMPTY, null, null);

        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);
            pane.update(Views.MESSAGES, Locale.US, open, Column.defaults(), false);
            new Scene(new VBox(pane), 900, 600);
            pane.getScene().getRoot().applyCss();
            pane.getScene().getRoot().layout();

            assertThrows(AssertionError.class, () -> FxToolkit.find(pane, Button.class, "install-a"));
            assertEquals(true, FxToolkit.find(pane, Button.class, "present-a").isDisabled());
            FxToolkit.find(pane, Button.class, "install-b").fire();
            FxToolkit.find(pane, Button.class, "page-b").fire();

            assertEquals("install " + new ProjectRef(MODRINTH, "b") + " null", views.calls.get(0));
            assertEquals("view " + new ProjectRef(MODRINTH, "b") + " Optional.empty", views.calls.get(1));
        });
    }

    private static ModpacksState.Open searching(String... ids) {
        var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.empty(), "");
        var results = Stream.of(ids).map(id -> new Discovery.Listing(project(id), Optional.empty())).toList();
        return new ModpacksState.Open(instance, ContentKind.MOD, true, "", List.of(), Map.of(), results, false,
                Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(), Map.of(), Map.of(), null, null,
                com.birblabs.crows.modpack.Shelf.EMPTY, null, null);
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_new_search_starts_without_the_last_menu_filters() {
        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);
            pane.update(Views.MESSAGES, Locale.US, searching("a"), Column.defaults(), false);
            new Scene(new VBox(pane, pane.tools()), 900, 600);
            pane.getScene().getRoot().applyCss();
            pane.getScene().getRoot().layout();
            var table = (TableView<Line>) FxToolkit.find(pane, TableView.class, "search-results");
            var curseforge = FxToolkit.find(pane.tools(), MenuButton.class, "table-filter").getItems().stream()
                    .filter(Menu.class::isInstance).flatMap(menu -> ((Menu) menu).getItems().stream())
                    .filter(entry -> "filter-source-CURSEFORGE".equals(entry.getId())).findFirst().orElseThrow();
            ((RadioMenuItem) curseforge).setSelected(true);
            assertEquals(0, table.getItems().size());
            assertEquals(Views.MESSAGES.get("modpacks.no_match"), ((Label) table.getPlaceholder()).getText());

            pane.update(Views.MESSAGES, Locale.US, searching("b"), Column.defaults(), false);

            assertEquals(1, table.getItems().size());
        });
    }

    @Test
    void an_open_row_menu_is_not_replaced_under_the_pointer() {
        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);
            pane.update(Views.MESSAGES, Locale.US, searching("a"), Column.defaults(), false);
            new Scene(new VBox(pane), 900, 600);
            var root = pane.getScene().getRoot();
            root.applyCss();
            root.layout();
            var menu = FxToolkit.find(pane, MenuButton.class, "collect-a");
            menu.show();

            pane.imagesArrived();
            pane.update(Views.MESSAGES, Locale.US, searching("a"), Column.defaults(), false);
            root.layout();

            assertSame(menu, FxToolkit.find(pane, MenuButton.class, "collect-a"));
            menu.hide();
            root.layout();
            assertNotSame(menu, FxToolkit.find(pane, MenuButton.class, "collect-a"));
        });
    }
}
