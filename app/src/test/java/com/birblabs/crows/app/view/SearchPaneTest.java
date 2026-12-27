package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Environment;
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
import com.birblabs.crows.modpack.SearchSort;
import com.birblabs.crows.modpack.SearchTag;
import javafx.event.ActionEvent;
import javafx.scene.control.TextField;
import java.util.stream.IntStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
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

            assertTrue(FxToolkit.find(pane, CheckBox.class, "pick-a").isDisabled());
            assertTrue(!FxToolkit.find(pane, CheckBox.class, "pick-b").isDisabled());
            assertThrows(AssertionError.class, () -> FxToolkit.find(pane, Button.class, "install-a"));
            assertEquals(true, FxToolkit.find(pane, Button.class, "present-a").isDisabled());
            FxToolkit.find(pane, Button.class, "install-b").fire();
            FxToolkit.find(pane, Button.class, "page-b").fire();

            assertEquals("install " + new ProjectRef(MODRINTH, "b") + " null", views.calls.get(0));
            assertEquals("view " + new ProjectRef(MODRINTH, "b") + " Optional.empty", views.calls.get(1));
        });
    }

    @Test
    void a_mod_installed_from_the_other_site_is_marked_though_the_files_differ() throws IOException {
        var named = Files.writeString(dir.resolve("voice.pw.toml"),
                "name = 'Voice Chat'\nfilename = 'voice.jar'\n[update.curseforge]\nproject-id = 1\nfile-id = 2\n");
        var slugged = Files.writeString(dir.resolve("cloth.pw.toml"),
                "name = 'Cloth Config (Forge)'\nfilename = 'cloth.jar'\n[update.curseforge]\nproject-id = 3\nfile-id = 4\n");
        var installed = List.of(
                new Installed(dir.resolve("voice.jar"), true, false, ModRecord.read(named), Optional.of(named)),
                new Installed(dir.resolve("cloth.jar"), true, false, ModRecord.read(slugged), Optional.of(slugged)));
        var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.empty(), "");
        var results = Stream.of("voicechat", "cloth", "other")
                .map(id -> new Discovery.Listing(project(id), Optional.empty())).toList();
        var open = new ModpacksState.Open(instance, ContentKind.MOD, true, "", installed, Map.of(), results,
                false, Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(), Map.of(), Map.of(), null, null,
                com.birblabs.crows.modpack.Shelf.EMPTY, null, null, filtered(defaults()), null);

        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);
            pane.update(Views.MESSAGES, Locale.US, open, Column.defaults(), false);
            new Scene(new VBox(pane), 900, 600);
            pane.getScene().getRoot().applyCss();
            pane.getScene().getRoot().layout();

            assertTrue(FxToolkit.find(pane, CheckBox.class, "pick-voicechat").isDisabled());
            assertTrue(FxToolkit.find(pane, CheckBox.class, "pick-cloth").isDisabled());
            assertTrue(!FxToolkit.find(pane, CheckBox.class, "pick-other").isDisabled());
            assertThrows(AssertionError.class, () -> FxToolkit.find(pane, Button.class, "install-voicechat"));
        });
    }

    private static ModpacksState.Open searching(String... ids) {
        var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.empty(), "");
        var results = Stream.of(ids).map(id -> new Discovery.Listing(project(id), Optional.empty())).toList();
        return new ModpacksState.Open(instance, ContentKind.MOD, true, "", List.of(), Map.of(), results, false,
                Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(), Map.of(), Map.of(), null, null,
                com.birblabs.crows.modpack.Shelf.EMPTY, null, null, filtered(defaults()), null);
    }

    @Test
    void results_can_be_marked_and_installed_together() {
        FxToolkit.run(() -> {
            var pane = new SearchPane(views.record(ModpackActions.class), url -> null);
            pane.update(Views.MESSAGES, Locale.US, searching("a", "b"), Column.defaults(), false);
            new Scene(new VBox(pane), 900, 600);
            pane.getScene().getRoot().applyCss();
            pane.getScene().getRoot().layout();
            assertTrue(!FxToolkit.find(pane, HBox.class, "search-picks").isManaged());

            var top = pane.lookup("#search-results").localToScene(0, 0).getY();
            FxToolkit.find(pane, CheckBox.class, "pick-a").fire();
            assertEquals("pick " + new ProjectRef(MODRINTH, "a") + " A true", views.calls.getFirst());

            var open = searching("a", "b");
            var marked = new ModpacksState.Open(open.instance(), ContentKind.MOD, true, "", List.of(), Map.of(),
                    open.results(), false, Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(),
                    Map.of(), Map.of(), null, null, com.birblabs.crows.modpack.Shelf.EMPTY, null, null, open.search(),
                    null, Map.of(new ProjectRef(MODRINTH, "a"), "A", new ProjectRef(MODRINTH, "z"), "Z"));
            pane.update(Views.MESSAGES, Locale.US, marked, Column.defaults(), false);
            pane.getScene().getRoot().applyCss();
            pane.getScene().getRoot().layout();
            var install = button(pane, "search-install-picked");
            assertEquals(top, pane.lookup("#search-results").localToScene(0, 0).getY(), "the rows stay put");

            assertEquals("Install 2 selected", install.getText());
            assertTrue(FxToolkit.find(pane, CheckBox.class, "pick-a").isSelected());
            install.fire();
            button(pane, "search-clear-picked").fire();

            assertEquals(List.of("installPicked", "clearPicked"), views.calls.subList(1, 3));
        });
    }

    private static ModpacksState.Open onPage(int page, int pages, boolean further) {
        var open = searching("a");
        var search = new ModpacksState.Searching(defaults(), List.of(), List.of(), page, pages);
        return new ModpacksState.Open(open.instance(), ContentKind.MOD, true, "", List.of(), Map.of(), open.results(),
                further, Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(), Map.of(), Map.of(), null,
                null, com.birblabs.crows.modpack.Shelf.EMPTY, null, null, search, null);
    }

    private SearchPane paged(int page, int pages) {
        var pane = new SearchPane(views.record(ModpackActions.class), url -> null);
        pane.update(Views.MESSAGES, Locale.US, onPage(page, pages, page + 1 < pages), Column.defaults(), false);
        return pane;
    }

    private static Button button(SearchPane pane, String id) {
        return FxToolkit.find(pane, Button.class, id);
    }

    @Test
    void the_pages_can_be_walked() {
        FxToolkit.run(() -> {
            var pane = paged(1, 3);

            button(pane, "search-first").fire();
            button(pane, "search-prev").fire();
            button(pane, "search-next").fire();
            button(pane, "search-last").fire();
            button(pane, "search-page-2").fire();

            assertEquals(List.of("resultsPage 0", "resultsPage 0", "resultsPage 2", "resultsPage 2", "resultsPage 2"),
                    views.calls);
            assertTrue(button(pane, "search-page-1").getStyleClass().contains("primary"));
        });
    }

    @Test
    void the_ends_cannot_be_passed() {
        FxToolkit.run(() -> {
            var first = paged(0, 3);
            assertTrue(button(first, "search-first").isDisabled() && button(first, "search-prev").isDisabled());
            assertTrue(!button(first, "search-next").isDisabled() && !button(first, "search-last").isDisabled());

            var last = paged(2, 3);
            assertTrue(button(last, "search-next").isDisabled() && button(last, "search-last").isDisabled());
            assertTrue(!button(last, "search-first").isDisabled() && !button(last, "search-prev").isDisabled());
        });
    }

    @Test
    void never_more_than_five_numbers() {
        FxToolkit.run(() -> {
            var pane = paged(2, 10);

            var numbers = FxToolkit.find(pane, HBox.class, "search-pages").getChildren().stream()
                    .map(node -> String.valueOf(node.getId()))
                    .filter(id -> id.matches("search-page-\\d+"))
                    .toList();
            assertEquals(IntStream.range(0, 5).mapToObj(number -> "search-page-" + number).toList(), numbers);
        });
    }

    @Test
    void a_typed_page_is_asked_for_within_the_range() {
        FxToolkit.run(() -> {
            var pane = paged(2, 10);
            var field = FxToolkit.find(pane, TextField.class, "search-page-field");

            for (var typed : List.of("7", "999", "0", "abc", "")) {
                field.setText(typed);
                field.fireEvent(new ActionEvent());
            }

            assertEquals(List.of("resultsPage 6", "resultsPage 9", "resultsPage 0"), views.calls);
            assertEquals("", field.getText());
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

    private static final SearchTag MAGIC = new SearchTag("Magic", "magic", null);
    private static final SearchTag CURSE_MAGIC = new SearchTag("Magic", null, 419);
    private static final SearchTag ADDONS = new SearchTag("Addons", null, 426);

    private static ModpacksState.Searching filtered(SearchFilters filters) {
        return new ModpacksState.Searching(filters, defaults(), List.of(MAGIC, ADDONS, CURSE_MAGIC),
                List.of("1.21.1", "1.20.1", "1.19.2", "1.18.2", "1.16.5"), 0, 1, 20);
    }

    private static SearchFilters defaults() {
        return SearchFilters.of("1.20.1", Optional.of(Loader.FORGE));
    }

    private SearchFilterBar bar(ContentKind kind, SearchFilters filters) {
        var bar = new SearchFilterBar(views.record(ModpackActions.class));
        bar.open(true);
        bar.update(Views.MESSAGES, kind, filtered(filters));
        return bar;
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
            var bar = bar(ContentKind.MOD, defaults());

            toggle(bar, "loader-neoforge").fire();
            toggle(bar, "version-1.21.1").fire();
            toggle(bar, "category-modrinth-Magic").fire();
            toggle(bar, "category-curseforge-Addons").fire();
            toggle(bar, "sort-FOLLOWS").fire();
            toggle(bar, "version-all").fire();

            var neoforge = defaults().withLoaders(Set.of(Loader.FORGE, Loader.NEOFORGE));
            var two = neoforge.withMinecraft(List.of("1.20.1", "1.21.1"));
            assertEquals("filters " + neoforge, views.calls.get(0));
            assertEquals("filters " + two, views.calls.get(1));
            assertEquals("filters " + two.withTags(Set.of(MAGIC)), views.calls.get(2));
            assertEquals("filters " + two.withTags(Set.of(MAGIC, ADDONS)), views.calls.get(3));
            assertEquals("filters " + two.withTags(Set.of(MAGIC, ADDONS)).withSort(SearchSort.FOLLOWS),
                    views.calls.get(4));
            assertEquals("filters " + neoforge.withMinecraft(List.of()).withTags(Set.of(MAGIC, ADDONS))
                    .withSort(SearchSort.FOLLOWS), views.calls.get(5));
            assertTrue(toggle(bar, "version-all").isSelected());

            FxToolkit.find(bar, Button.class, "search-reset").fire();
            assertEquals("filters null", views.calls.get(6));
        });
    }

    @Test
    void the_filters_start_closed_and_count_what_was_changed() {
        FxToolkit.run(() -> {
            var bar = new SearchFilterBar(views.record(ModpackActions.class));
            var kept = new java.util.ArrayList<Boolean>();
            bar.onOpen(kept::add);
            bar.update(Views.MESSAGES, ContentKind.MOD, filtered(defaults()));
            var button = FxToolkit.find(bar, Button.class, "search-filters-toggle");

            assertEquals("Filters", button.getText());
            assertTrue(!FxToolkit.find(bar, ScrollPane.class, "search-filters").isManaged());

            bar.update(Views.MESSAGES, ContentKind.MOD,
                    filtered(defaults().withSort(SearchSort.FOLLOWS).withTags(Set.of(MAGIC, ADDONS))));
            assertEquals("Filters (2)", button.getText());

            button.fire();
            assertTrue(FxToolkit.find(bar, ScrollPane.class, "search-filters").isManaged());
            assertEquals(List.of(true), kept);
        });
    }

    @Test
    void the_version_strip_opens_on_the_chosen_version() throws InterruptedException {
        var shown = new java.util.ArrayList<Stage>();
        var strip = new java.util.ArrayList<SearchFilterBar>();
        FxToolkit.run(() -> {
            var versions = java.util.stream.IntStream.range(0, 40).mapToObj(i -> "1.21." + (40 - i)).toList();
            var filters = defaults().withMinecraft(List.of("1.21.5"));
            var bar = new SearchFilterBar(views.record(ModpackActions.class));
            bar.open(true);
            var open = filtered(filters);
            var stage = new Stage();
            stage.setScene(new Scene(new VBox(bar), 600, 700));
            stage.show();
            // The lists arrive after the screen is already up.
            bar.update(Views.MESSAGES, ContentKind.MOD,
                    new ModpacksState.Searching(filters, open.base(), open.tags(), List.of(), 0, 0, 20));
            bar.getScene().getRoot().applyCss();
            bar.getScene().getRoot().layout();
            bar.update(Views.MESSAGES, ContentKind.MOD,
                    new ModpacksState.Searching(filters, open.base(), open.tags(), versions, 0, 0, 20));
            shown.add(stage);
            strip.add(bar);
        });

        var inSight = new boolean[1];
        for (var attempt = 0; attempt < 30 && !inSight[0]; attempt++) {
            Thread.sleep(100);
            FxToolkit.run(() -> {
                var chip = toggle(strip.getFirst(), "version-1.21.5");
                var pane = strip.getFirst().lookup(".version-strip .scroll-pane");
                var seen = pane.localToScene(pane.getBoundsInLocal());
                var at = chip.localToScene(chip.getBoundsInLocal());
                inSight[0] = at.getWidth() > 0 && at.getMinX() >= seen.getMinX() && at.getMaxX() <= seen.getMaxX();
            });
        }
        FxToolkit.run(() -> shown.getFirst().close());

        assertTrue(inSight[0]);
    }

    @Test
    void the_page_size_is_asked_for_and_kept() {
        FxToolkit.run(() -> {
            var bar = bar(ContentKind.MOD, defaults());
            var kept = new java.util.ArrayList<Integer>();
            bar.onSize(kept::add);
            assertTrue(toggle(bar, "per-page-20").isSelected());

            toggle(bar, "per-page-50").fire();

            assertEquals("pageSize 50", views.calls.getFirst());
            assertEquals(List.of(50), kept);
        });
    }

    @Test
    void only_four_versions_may_be_chosen_and_packs_have_no_loader() {
        FxToolkit.run(() -> {
            var four = defaults().withMinecraft(List.of("1.20.1", "1.21.1", "1.19.2", "1.18.2"));
            var bar = bar(ContentKind.MOD, four);

            assertTrue(toggle(bar, "version-1.16.5").isDisabled());
            assertTrue(!toggle(bar, "version-1.18.2").isDisabled());

            bar.update(Views.MESSAGES, ContentKind.RESOURCE_PACK, filtered(defaults()));

            assertThrows(AssertionError.class, () -> toggle(bar, "loader-forge"));
            assertThrows(AssertionError.class, () -> toggle(bar, "environment-CLIENT"));
        });
    }

    @Test
    void the_last_site_stays_on() {
        FxToolkit.run(() -> {
            var bar = bar(ContentKind.MOD, defaults().withSites(Set.of(MODRINTH)));

            assertTrue(toggle(bar, "site-toggle-modrinth").isDisabled());
            assertTrue(toggle(bar, "category-curseforge-Addons").isDisabled());

            toggle(bar, "site-toggle-curseforge").fire();

            assertEquals("filters " + defaults(), views.calls.getFirst());
            assertTrue(!toggle(bar, "site-toggle-modrinth").isDisabled());
        });
    }

    @Test
    void an_environment_leaves_curseforge_out() {
        FxToolkit.run(() -> {
            var bar = bar(ContentKind.MOD, defaults());

            toggle(bar, "environment-CLIENT").fire();

            assertEquals("filters " + defaults().withEnvironment(Environment.CLIENT), views.calls.getFirst());
            assertTrue(toggle(bar, "category-curseforge-Addons").isDisabled());
            assertTrue(!toggle(bar, "category-modrinth-Magic").isDisabled());
        });
    }

    @Test
    void every_category_and_loader_wears_a_picture() {
        FxToolkit.run(() -> {
            var bar = bar(ContentKind.MOD, defaults());

            for (var id : List.of("category-modrinth-Magic", "category-curseforge-Addons", "loader-forge",
                    "environment-ANY", "sort-RELEVANCE")) {
                assertNotNull(toggle(bar, id).getGraphic(), id);
            }
        });
    }

    private static ToggleButton toggle(SearchFilterBar bar, String id) {
        return FxToolkit.find(bar, ToggleButton.class, id);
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
