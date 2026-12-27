package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.FileRef;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ProjectVersion;
import com.birblabs.crows.modpack.SearchFilters;
import com.birblabs.crows.modpack.SearchTag;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import javafx.scene.control.CheckBox;
import javafx.scene.control.CustomMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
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
                com.birblabs.crows.modpack.Shelf.EMPTY, null, null, filtered(defaults()), null);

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
                com.birblabs.crows.modpack.Shelf.EMPTY, null, null, filtered(defaults()), null);
    }

    private static ModpacksState.Open onPage(int page, int pages, boolean further) {
        var open = searching("a");
        var search = new ModpacksState.Searching(defaults(), List.of(), List.of(), true, page, pages);
        return new ModpacksState.Open(open.instance(), ContentKind.MOD, true, "", List.of(), Map.of(), open.results(),
                further, Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(), Map.of(), Map.of(), null,
                null, com.birblabs.crows.modpack.Shelf.EMPTY, null, null, search, null);
    }

    @Test
    void the_pages_can_be_walked() {
        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);
            pane.update(Views.MESSAGES, Locale.US, onPage(1, 3, true), Column.defaults(), false);

            FxToolkit.find(pane, Button.class, "search-prev").fire();
            FxToolkit.find(pane, Button.class, "search-next").fire();
            FxToolkit.find(pane, Button.class, "search-page-2").fire();

            assertEquals(List.of("resultsPage 0", "resultsPage 2", "resultsPage 2"), views.calls);
            assertTrue(FxToolkit.find(pane, Button.class, "search-page-1").getStyleClass().contains("primary"));

            pane.update(Views.MESSAGES, Locale.US, onPage(2, 3, false), Column.defaults(), false);
            assertTrue(FxToolkit.find(pane, Button.class, "search-next").isDisabled());
        });
    }

    @Test
    void many_pages_show_only_those_around_the_current_one() {
        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);
            pane.update(Views.MESSAGES, Locale.US, onPage(9, 20, true), Column.defaults(), false);

            FxToolkit.find(pane, Button.class, "search-page-6");
            FxToolkit.find(pane, Button.class, "search-page-12");
            assertThrows(AssertionError.class, () -> FxToolkit.find(pane, Button.class, "search-page-5"));
            assertThrows(AssertionError.class, () -> FxToolkit.find(pane, Button.class, "search-page-13"));
        });
    }

    @Test
    void a_single_page_needs_no_pager() {
        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);

            pane.update(Views.MESSAGES, Locale.US, onPage(0, 1, false), Column.defaults(), false);

            assertTrue(!FxToolkit.find(pane, HBox.class, "search-pages").isManaged());
        });
    }

    private static final SearchTag MAGIC = new SearchTag("Magic", "magic", 419);
    private static final SearchTag ADDONS = new SearchTag("Addons", null, 426);

    private static ModpacksState.Searching filtered(SearchFilters filters) {
        return new ModpacksState.Searching(filters, List.of(ADDONS, MAGIC),
                List.of("1.21.1", "1.20.1", "1.19.2", "1.18.2", "1.16.5"));
    }

    private static SearchFilters defaults() {
        return SearchFilters.of("1.20.1", Optional.of(Loader.FORGE));
    }

    @Test
    void the_search_has_no_filter_over_what_is_already_loaded() {
        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);

            assertThrows(AssertionError.class, () -> FxToolkit.find(pane.tools(), MenuButton.class, "table-filter"));
        });
    }

    @Test
    void choosing_a_filter_asks_for_it() {
        FxToolkit.run(() -> {
            var bar = new SearchFilterBar(views.record(ModpackActions.class));
            bar.update(Views.MESSAGES, ContentKind.MOD, filtered(defaults()));

            box(bar, "search-loaders", "search-loader-neoforge").fire();
            box(bar, "search-versions", "search-version-1.21.1").fire();
            box(bar, "search-tags", "search-tag-Magic").fire();
            choice(bar, "search-environment", "search-environment-CLIENT").fire();
            choice(bar, "search-sort", "search-sort-FOLLOWS").fire();

            var neoforge = defaults().withLoaders(Set.of(Loader.FORGE, Loader.NEOFORGE));
            assertEquals("filters " + neoforge, views.calls.get(0));
            assertEquals("filters " + neoforge.withMinecraft(List.of("1.20.1", "1.21.1")), views.calls.get(1));
            assertEquals("filters " + neoforge.withMinecraft(List.of("1.20.1", "1.21.1")).withTags(Set.of(MAGIC)),
                    views.calls.get(2));
            assertEquals(5, views.calls.size());
            assertTrue(views.calls.get(4).contains("CLIENT") && views.calls.get(4).contains("FOLLOWS"));

            FxToolkit.find(bar, Button.class, "search-reset").fire();
            assertEquals("filters null", views.calls.get(5));
        });
    }

    @Test
    void an_open_filter_menu_is_filled_only_once_closed() {
        FxToolkit.run(() -> {
            var bar = new SearchFilterBar(views.record(ModpackActions.class));
            bar.update(Views.MESSAGES, ContentKind.MOD, filtered(defaults()));
            new Scene(new VBox(bar), 900, 100);
            bar.applyCss();
            bar.layout();
            var menu = FxToolkit.find(bar, MenuButton.class, "search-tags");
            var first = menu.getItems().getFirst();
            menu.show();

            bar.update(Views.MESSAGES, ContentKind.MOD,
                    new ModpacksState.Searching(defaults(), List.of(MAGIC), List.of()));

            assertSame(first, menu.getItems().getFirst());
            menu.hide();
            assertEquals(1, menu.getItems().size());
        });
    }

    @Test
    void only_four_versions_may_be_chosen_and_packs_have_no_loader() {
        FxToolkit.run(() -> {
            var bar = new SearchFilterBar(views.record(ModpackActions.class));
            var four = defaults().withMinecraft(List.of("1.20.1", "1.21.1", "1.19.2", "1.18.2"));
            bar.update(Views.MESSAGES, ContentKind.MOD, filtered(four));

            assertTrue(box(bar, "search-versions", "search-version-1.16.5").isDisabled());
            assertTrue(!box(bar, "search-versions", "search-version-1.18.2").isDisabled());

            bar.update(Views.MESSAGES, ContentKind.RESOURCE_PACK, filtered(defaults()));

            assertTrue(!FxToolkit.find(bar, MenuButton.class, "search-loaders").isManaged());
            assertTrue(!FxToolkit.find(bar, MenuButton.class, "search-environment").isManaged());
        });
    }

    @Test
    void a_category_of_one_site_wears_its_icon() {
        FxToolkit.run(() -> {
            var bar = new SearchFilterBar(views.record(ModpackActions.class));
            bar.update(Views.MESSAGES, ContentKind.MOD, filtered(defaults()));

            assertNotNull(box(bar, "search-tags", "search-tag-Addons").getGraphic());
            assertNull(box(bar, "search-tags", "search-tag-Magic").getGraphic());

            // A list missing a site cannot say what only one of them has.
            bar.update(Views.MESSAGES, ContentKind.MOD,
                    new ModpacksState.Searching(defaults(), List.of(ADDONS, MAGIC), List.of(), false));

            assertNull(box(bar, "search-tags", "search-tag-Addons").getGraphic());
        });
    }

    private static CheckBox box(SearchFilterBar bar, String menu, String id) {
        return FxToolkit.find(bar, MenuButton.class, menu).getItems().stream()
                .filter(CustomMenuItem.class::isInstance).map(item -> ((CustomMenuItem) item).getContent())
                .filter(content -> id.equals(content.getId())).map(CheckBox.class::cast).findFirst().orElseThrow();
    }

    private static RadioMenuItem choice(SearchFilterBar bar, String menu, String id) {
        return FxToolkit.find(bar, MenuButton.class, menu).getItems().stream()
                .filter(item -> id.equals(item.getId())).map(RadioMenuItem.class::cast).findFirst().orElseThrow();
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
