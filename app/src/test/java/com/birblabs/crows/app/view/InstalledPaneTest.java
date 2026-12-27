package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import javafx.scene.control.Label;
import com.birblabs.crows.modpack.TagGroup;
import static org.junit.jupiter.api.Assertions.assertSame;
import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.Catalog;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ItemKeys;
import com.birblabs.crows.modpack.Shelf;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.UserLibrary;
import com.birblabs.crows.modpack.InstallPlan;
import javafx.scene.control.CheckBox;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javafx.scene.layout.Region;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstalledPaneTest {
    private final Views views = new Views();

    @TempDir
    Path dir;

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private Installed mod(String id, String site, boolean enabled, boolean locked) {
        try {
            var ids = site.equals("curseforge") ? "project-id = 1\nfile-id = 2\n"
                    : "mod-id = '%s'\nversion = '1'\n".formatted(id);
            var file = Files.writeString(dir.resolve(id + ".pw.toml"), ("""
                    filename = '%s.jar'
                    name = '%s'
                    x-prismlauncher-version-number = '1.0'
                    x-prismlauncher-loaders = ['fabric']
                    x-prismlauncher-lock-update = %s
                    [update.%s]
                    %s""").formatted(id, id.toUpperCase(), locked, site, ids));
            return new Installed(dir.resolve(id + ".jar" + (enabled ? "" : ".disabled")), enabled, false,
                    ModRecord.read(file), Optional.of(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ModpacksState.Open open(List<Installed> installed, Map<Path, Insight.Facts> facts,
            Map<ProjectRef, Catalog.About> about) {
        var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.empty(), "");
        return new ModpacksState.Open(instance, ContentKind.MOD, false, "", installed, Map.of(), List.of(), false,
                Map.of(), null, null, List.of(), null, Map.of(), List.of(), facts, about, Map.of(), null, null,
                com.birblabs.crows.modpack.Shelf.EMPTY, null, null, null, null);
    }

    private InstalledPane shown(ModpacksState.Open open, Set<Column> columns) {
        var pane = new InstalledPane(views.record(ModpackActions.class), url -> null);
        pane.update(Views.MESSAGES, open, columns, false);
        new Scene(new VBox(pane, pane.tools()), 1000, 600);
        var root = pane.getScene().getRoot();
        root.applyCss();
        root.layout();
        return pane;
    }

    @SuppressWarnings("unchecked")
    private static TableView<Line> table(InstalledPane pane) {
        return FxToolkit.find(pane, TableView.class, "installed-list");
    }

    private static List<MenuItem> items(InstalledPane pane, String menu) {
        var found = new ArrayList<MenuItem>();
        var queue = new ArrayList<>(FxToolkit.find(pane.tools(), MenuButton.class, menu).getItems());
        while (!queue.isEmpty()) {
            var next = queue.removeFirst();
            found.add(next);
            if (next instanceof Menu parent) {
                queue.addAll(parent.getItems());
            }
        }
        return found;
    }

    private static MenuItem item(InstalledPane pane, String menu, String id) {
        return items(pane, menu).stream().filter(found -> id.equals(found.getId())).findFirst().orElseThrow();
    }

    @Test
    void aVersionWithAListOffersItsRecommendedMods() {
        FxToolkit.run(() -> {
            var empty = shown(Opens.of().build(), Column.defaults());
            assertTrue(FxToolkit.find(empty, Button.class, "recommended-empty").isVisible());

            FxToolkit.find(empty, Button.class, "recommended-empty").fire();
            FxToolkit.find(empty.tools(), Button.class, "recommended").fire();

            assertEquals(List.of("addRecommended", "addRecommended"), views.calls);
        });
    }

    @Test
    void theRecommendedModsAreOfferedOnlyWhereTheyFit() {
        FxToolkit.run(() -> {
            var filled = shown(Opens.of().installed(mod("a", "modrinth", true, false)).build(), Column.defaults());
            var withoutLoader = shown(open(List.of(), Map.of(), Map.of()), Column.defaults());
            var packs = shown(Opens.of().kind(ContentKind.RESOURCE_PACK).build(), Column.defaults());

            assertFalse(FxToolkit.find(filled, Button.class, "recommended-empty").isVisible());
            assertTrue(FxToolkit.find(filled.tools(), Button.class, "recommended").isVisible());
            for (var pane : List.of(withoutLoader, packs)) {
                assertFalse(FxToolkit.find(pane, Button.class, "recommended-empty").isVisible());
                assertFalse(FxToolkit.find(pane.tools(), Button.class, "recommended").isVisible());
            }
        });
    }

    @Test
    void anEmptyListSaysWhy() {
        assertEquals("modpacks.loading", InstalledPane.emptyKey(true, 0));
        assertEquals("modpacks.empty", InstalledPane.emptyKey(false, 0));
        assertEquals("modpacks.no_match", InstalledPane.emptyKey(false, 3));
    }

    @Test
    void theCreatorsPhotoComesFromThePreferredSiteAndTheOtherFillsGaps() {
        var first = new Catalog.About("Jade", "", List.of(), false, List.of(), Map.of("Snownee", "https://m/s.png"));
        var second = new Catalog.About("Jade", "", List.of(), false, List.of(),
                Map.of("snownee", "https://c/s.png", "Mezz", "https://c/m.png"));

        var photos = InstalledPane.photos(List.of("Snownee", "mezz", "nobody"), first, second);

        assertEquals(Map.of("Snownee", "https://m/s.png", "mezz", "https://c/m.png"), photos);
        assertEquals(Map.of("Snownee", "https://c/s.png"), InstalledPane.photos(List.of("Snownee"), second, first));
        assertEquals(Map.of(), InstalledPane.photos(List.of("Snownee"), null, null));
    }

    @Test
    void aRowTellsWhatTheSitesAndTheWarningsSay() {
        var mod = mod("jade", "modrinth", true, false);
        var facts = new Insight.Facts(List.of(new Insight.Link(new ProjectRef(MODRINTH, "lib"), "Some Library",
                Optional.empty(), Insight.State.MISSING)), List.of(), List.of(), List.of(), List.of(), true);
        var known = new Catalog.About("Jade", "https://x/i.png", List.of("Snownee"), false, List.of());

        var row = InstalledPane.row(mod, new ProjectRef(CURSEFORGE, "5"), null, known, facts, Map.of(), Views.MESSAGES,
                List.of());

        assertEquals("jade.jar", row.subtitle());
        assertEquals(MODRINTH, row.source());
        assertEquals(CURSEFORGE, row.otherSource());
        assertEquals("1.0", row.version());
        assertEquals(List.of("fabric"), row.loaders());
        assertEquals(List.of("Snownee"), row.creators());
        assertEquals(List.of(Views.MESSAGES.get("warning.missing", "Some Library"),
                Views.MESSAGES.get("warning.unused")), row.warnings());

        var off = InstalledPane.row(mod("jade", "modrinth", false, false), null, null, known, facts, Map.of(),
                Views.MESSAGES, List.of());
        assertTrue(off.warnings().isEmpty());
    }

    @Test
    void only_the_chosen_columns_show_and_the_menu_changes_them() {
        FxToolkit.run(() -> {
            var chosen = new ArrayList<Set<Column>>();
            var pane = shown(open(List.of(mod("a", "modrinth", true, false)), Map.of(), Map.of()), Column.defaults());
            pane.onColumns(chosen::add);

            var visible = table(pane).getColumns().stream().filter(TableColumn::isVisible)
                    .map(TableColumn::getId).toList();
            assertEquals(List.of("CHECK", "PICTURE", "NAME", "VERSION", "ACTIONS", "ENABLED"), visible);
            assertTrue(items(pane, "table-columns").stream().noneMatch(found -> "column-ACTIONS".equals(found.getId())));

            ((CheckMenuItem) item(pane, "table-columns", "column-LOADER")).setSelected(true);
            assertEquals(Set.of(Column.PICTURE, Column.NAME, Column.VERSION, Column.LOADER), chosen.getFirst());
        });
    }

    @Test
    void each_row_acts_on_its_own_file() {
        FxToolkit.run(() -> {
            var locked = mod("a", "modrinth", true, true);
            var free = mod("b", "modrinth", true, false);
            var pane = shown(open(List.of(locked, free), Map.of(), Map.of()), Column.defaults());

            var closed = FxToolkit.find(pane, Button.class, "unlock-a.jar");
            assertTrue(closed.getStyleClass().contains("locked"));
            closed.fire();
            FxToolkit.find(pane, Button.class, "lock-b.jar").fire();
            FxToolkit.find(pane, Button.class, "page-b.jar").fire();

            assertEquals("lock " + locked + " false", views.calls.get(0));
            assertEquals("lock " + free + " true", views.calls.get(1));
            assertTrue(views.calls.get(2).startsWith("view " + free.record().orElseThrow().ref()));
            FxToolkit.find(pane, Button.class, "version-b.jar").fire();
            assertTrue(views.calls.get(3).startsWith("versions " + free.record().orElseThrow().ref()));
        });
    }

    @Test
    void the_filter_menu_narrows_the_list() {
        FxToolkit.run(() -> {
            var pane = shown(open(List.of(mod("a", "modrinth", true, false), mod("b", "curseforge", true, false)),
                    Map.of(), Map.of()), Column.defaults());

            ((RadioMenuItem) item(pane, "table-filter", "filter-source-CURSEFORGE")).setSelected(true);

            assertEquals(List.of("B"), table(pane).getItems().stream().map(line -> ((Line.Item) line).row().title()).toList());
            pane.filter("nothing");
            assertTrue(table(pane).getItems().isEmpty());
        });
    }

    @Test
    void the_columns_never_push_the_actions_out_of_a_narrow_list() {
        FxToolkit.run(() -> {
            var pane = new InstalledPane(views.record(ModpackActions.class), url -> null);
            pane.update(Views.MESSAGES, open(List.of(mod("a", "modrinth", true, false)), Map.of(), Map.of()),
                    EnumSet.allOf(Column.class), false);
            new Scene(new VBox(pane), 640, 500);
            var root = pane.getScene().getRoot();
            root.applyCss();
            root.layout();
            root.layout();

            var shown = table(pane).getColumns().stream().filter(TableColumn::isVisible).toList();
            var taken = shown.stream().mapToDouble(TableColumn::getMinWidth).sum();
            assertTrue(taken <= table(pane).getWidth(), taken + " in " + table(pane).getWidth());
            assertTrue(shown.stream().map(TableColumn::getId).toList()
                    .containsAll(List.of("NAME", "ACTIONS", "ENABLED")), shown.toString());
        });
    }

    @Test
    void the_menu_filters_stay_behind_when_the_list_changes() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "curseforge", true, false));
            var pane = shown(open(mods, Map.of(), Map.of()), Column.defaults());
            ((RadioMenuItem) item(pane, "table-filter", "filter-source-CURSEFORGE")).setSelected(true);
            assertEquals(1, table(pane).getItems().size());

            var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.empty(), "");
            pane.update(Views.MESSAGES, new ModpacksState.Open(instance, ContentKind.RESOURCE_PACK, false, "", mods,
                    Map.of(), List.of(), false, Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(),
                    Map.of(), Map.of(), null, null, com.birblabs.crows.modpack.Shelf.EMPTY, null, null, null, null),
                    Column.defaults(), false);

            assertEquals(2, table(pane).getItems().size());
            assertTrue(((RadioMenuItem) item(pane, "table-filter", "filter-source-all")).isSelected());
        });
    }

    private static ModpacksState.Open shelved(List<Installed> installed, Shelf shelf,
            Map<ProjectRef, Catalog.About> about) {
        var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.empty(), "");
        return new ModpacksState.Open(instance, ContentKind.MOD, false, "", installed, Map.of(), List.of(), false,
                Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(), about, Map.of(), null, null,
                shelf, null, null, null, null);
    }

    private InstalledPane grouped(Grouping grouping, ModpacksState.Open open) {
        var pane = new InstalledPane(views.record(ModpackActions.class), url -> null);
        pane.grouping(grouping);
        pane.update(Views.MESSAGES, open, Column.defaults(), false);
        new Scene(new VBox(pane, pane.tools()), 1000, 600);
        pane.getScene().getRoot().applyCss();
        pane.getScene().getRoot().layout();
        return pane;
    }

    private static Line.Header heading(InstalledPane pane, String key) {
        return table(pane).getItems().stream()
                .filter(line -> line instanceof Line.Header header && header.group().key().equals(key))
                .map(Line.Header.class::cast).findFirst().orElseThrow();
    }

    private static Map<ProjectRef, Catalog.About> by(String creator, String... ids) {
        var about = new java.util.HashMap<ProjectRef, Catalog.About>();
        for (var id : ids) {
            about.put(new ProjectRef(MODRINTH, id),
                    new Catalog.About(id, "", List.of(creator), false, List.of()));
        }
        return about;
    }

    private String last(String method) {
        return views.calls.reversed().stream().filter(call -> call.startsWith(method + " ")).findFirst()
                .orElseThrow(() -> new AssertionError(views.calls.toString()));
    }

    @Test
    void the_group_switch_enables_what_is_listed_under_it() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", false, false));
            var pane = grouped(Grouping.CREATOR, shelved(mods, Shelf.EMPTY, by("mezz", "a", "b")));

            var mixed = FxToolkit.find(pane, ToggleButton.class, "group-toggle-creator:mezz");
            assertFalse(mixed.isSelected());
            mixed.fire();
            assertTrue(last("enableAll").endsWith(" true"));
            assertTrue(last("enableAll").contains("a.jar") && last("enableAll").contains("b.jar"));

            pane.filter("a.jar");
            pane.getScene().getRoot().layout();
            var narrowed = FxToolkit.find(pane, ToggleButton.class, "group-toggle-creator:mezz");
            assertTrue(narrowed.isSelected());
            narrowed.fire();
            assertTrue(last("enableAll").endsWith(" false"));
            assertFalse(last("enableAll").contains("b.jar"));
        });
    }

    @Test
    void the_item_switch_is_small() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false));
            var pane = grouped(Grouping.NONE, shelved(mods, Shelf.EMPTY, Map.of()));

            for (var sheet : List.of("theme", "dark")) {
                pane.getScene().getStylesheets().add(InstalledPane.class
                        .getResource("/com/birblabs/crows/app/" + sheet + ".css").toExternalForm());
            }
            pane.getScene().getRoot().applyCss();
            pane.getScene().getRoot().layout();

            var toggle = FxToolkit.find(pane, ToggleButton.class, "toggle-a.jar");
            assertTrue(toggle.getWidth() <= 32 && toggle.getHeight() <= 16,
                    toggle.getWidth() + " x " + toggle.getHeight());
        });
    }

    @Test
    void a_group_of_folders_only_has_no_switch() {
        FxToolkit.run(() -> {
            var pack = new Installed(dir.resolve("pack"), true, true, Optional.empty(), Optional.empty());
            var pane = grouped(Grouping.FOLDER, shelved(List.of(pack), Shelf.EMPTY, Map.of()));

            var found = pane.lookupAll(".switch");

            assertTrue(found.isEmpty(), found.toString());
        });
    }

    @Test
    void dropping_on_a_folder_moves_there() {
        FxToolkit.run(() -> {
            var shelf = new Shelf(List.of(new Shelf.Folder("p", "Perf", "")), Map.of(), Set.of());
            var mods = List.of(mod("a", "modrinth", true, false));
            var pane = grouped(Grouping.FOLDER, shelved(mods, shelf, Map.of()));
            var key = mods.getFirst().file().toString();

            assertTrue(pane.accepts(heading(pane, "folder:p")));
            pane.drop(heading(pane, "folder:p"), List.of(key));
            assertTrue(last("moveToFolder").endsWith(" p"), last("moveToFolder"));

            pane.drop(heading(pane, "folder:"), List.of(key));
            assertTrue(last("moveToFolder").endsWith(" "), last("moveToFolder"));
        });
    }

    private static void check(InstalledPane pane, Installed item) {
        var id = "check-" + item.file();
        var root = pane.getScene().getRoot();
        root.applyCss();
        root.layout();
        pane.lookupAll(".check-box").stream().map(CheckBox.class::cast)
                .filter(box -> id.equals(box.getId()))
                .findFirst().orElseThrow().fire();
        root.applyCss();
        root.layout();
    }

    private static Button bulk(InstalledPane pane, String id) {
        pane.getScene().getRoot().applyCss();
        return (Button) pane.lookup("#selection-bar").lookup("#" + id);
    }

    @Test
    void checking_a_row_does_not_move_the_rows() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false));
            var pane = grouped(Grouping.NONE, shelved(mods, Shelf.EMPTY, Map.of()));
            check(pane, mods.getFirst());
            bulk(pane, "selection-clear").fire();
            pane.getScene().getRoot().layout();
            var before = table(pane).localToScene(0, 0).getY();

            check(pane, mods.getFirst());

            assertTrue(pane.lookup("#selection-bar").isVisible());
            assertEquals(before, table(pane).localToScene(0, 0).getY());
        });
    }

    @Test
    void one_checked_row_is_enough_for_the_bar() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false));
            var pane = grouped(Grouping.NONE, shelved(mods, Shelf.EMPTY, Map.of()));
            var bar = pane.lookup("#selection-bar");

            table(pane).getSelectionModel().select(0);
            assertFalse(bar.isVisible());
            check(pane, mods.getFirst());

            assertTrue(bar.isVisible());
            assertNull(bulk(pane, "bulk-update"));
            bulk(pane, "selection-clear").fire();
            assertFalse(bar.isVisible());
        });
    }

    @Test
    void the_bar_switches_every_checked_item() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", false, false));
            var pane = grouped(Grouping.NONE, shelved(mods, Shelf.EMPTY, Map.of()));
            check(pane, mods.get(0));
            check(pane, mods.get(1));

            bulk(pane, "bulk-enable").fire();
            assertTrue(last("enableAll").endsWith(" true"), last("enableAll"));
            bulk(pane, "bulk-disable").fire();
            assertTrue(last("enableAll").endsWith(" false"), last("enableAll"));
        });
    }

    @Test
    void deleting_the_checked_items_asks_with_the_count() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false),
                    mod("c", "modrinth", true, false));
            var pane = grouped(Grouping.NONE, shelved(mods, Shelf.EMPTY, Map.of()));
            check(pane, mods.get(0));
            check(pane, mods.get(2));

            var delete = bulk(pane, "bulk-delete");
            delete.fire();
            assertTrue(delete.getText().contains("2"), delete.getText());
            assertTrue(views.calls.stream().noneMatch(call -> call.startsWith("remove ")), views.calls.toString());
            delete.fire();

            var removed = last("remove");
            assertTrue(removed.contains("a.jar") && removed.contains("c.jar") && !removed.contains("b.jar"), removed);
        });
    }

    @Test
    void two_copies_of_one_file_are_checked_apart() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("a", "modrinth", false, false));
            var pane = grouped(Grouping.NONE, shelved(mods, Shelf.EMPTY, Map.of()));
            check(pane, mods.get(1));

            var delete = bulk(pane, "bulk-delete");
            delete.fire();
            assertTrue(delete.getText().contains("1"), delete.getText());
            delete.fire();

            var removed = last("remove");
            assertTrue(removed.contains("a.jar.disabled"), removed);
            assertEquals(1, removed.split("Installed\\[", -1).length - 1, removed);
        });
    }

    @Test
    void the_bar_updates_only_what_has_an_update() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false));
            var newer = new InstallPlan.Item(InstallPlan.Action.REPLACE, null, null, Optional.of(mods.getFirst()));
            var pane = grouped(Grouping.NONE, Opens.of().installed(mods.toArray(Installed[]::new))
                    .updates(Map.of(mods.getFirst().file(), newer)).build());

            check(pane, mods.get(1));
            assertNull(bulk(pane, "bulk-update"));
            check(pane, mods.get(0));
            bulk(pane, "bulk-update").fire();

            assertTrue(last("update").contains("a.jar") && !last("update").contains("b.jar"), last("update"));
        });
    }

    @Test
    void the_bar_adds_and_takes_tags() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false));
            var kept = library(mods.getFirst(), "Perf").saveTag(new Tag("", "Other", 1, ""));
            var pane = new InstalledPane(views.record(ModpackActions.class), url -> null);
            pane.library(kept);
            pane.update(Views.MESSAGES, shelved(mods, Shelf.EMPTY, Map.of()), Column.defaults(), false);
            new Scene(new VBox(pane, pane.tools()), 1000, 600);
            check(pane, mods.get(0));
            check(pane, mods.get(1));

            var add = FxToolkit.find(pane, MenuButton.class, "bulk-tag");
            var take = FxToolkit.find(pane, MenuButton.class, "bulk-untag");
            assertEquals(List.of("Perf"), take.getItems().stream().map(MenuItem::getText).toList());
            add.getItems().stream().filter(entry -> "Other".equals(entry.getText())).findFirst().orElseThrow().fire();
            assertTrue(last("tag").endsWith(" true"), last("tag"));
            take.getItems().getFirst().fire();
            assertTrue(last("tag").endsWith(" false"), last("tag"));
        });
    }

    @Test
    void another_content_type_starts_with_nothing_checked() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false));
            var pane = grouped(Grouping.NONE, shelved(mods, Shelf.EMPTY, Map.of()));
            check(pane, mods.getFirst());

            pane.update(Views.MESSAGES, Opens.of().kind(ContentKind.RESOURCE_PACK)
                    .installed(mods.toArray(Installed[]::new)).build(), Column.defaults(), false);

            assertFalse(pane.lookup("#selection-bar").isVisible());
        });
    }

    @Test
    void the_name_bar_makes_a_folder_and_forgets_the_other_instance() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false));
            var pane = grouped(Grouping.FOLDER, shelved(mods, Shelf.EMPTY, Map.of()));

            FxToolkit.find(pane.tools(), Button.class, "new-folder").fire();
            var bar = pane.lookup("#name-bar");
            assertTrue(bar.isVisible());
            FxToolkit.find(pane, TextField.class, "name-field").setText("Perf");
            FxToolkit.find(pane, Button.class, "name-ok").fire();
            assertEquals("createFolder  Perf", last("createFolder"));
            assertFalse(bar.isVisible());

            FxToolkit.find(pane.tools(), Button.class, "new-folder").fire();
            var other = new Instance(Path.of("beta"), "Beta", "", "1.20.1", Optional.empty(), "");
            pane.update(Views.MESSAGES, new ModpacksState.Open(other, ContentKind.MOD, false, "", mods, Map.of(),
                    List.of(), false, Map.of(), null, null, List.of(), null, Map.of(), List.of(), Map.of(), Map.of(),
                    Map.of(), null, null, Shelf.EMPTY, null, null, null, null), Column.defaults(), false);
            assertFalse(bar.isVisible());
        });
    }

    private static UserLibrary library(Installed item, String... tags) {
        var library = UserLibrary.empty();
        for (var name : tags) {
            library = library.saveTag(new Tag("", name, 2, ""));
            var id = library.tags().getLast().id();
            library = library.tag(ItemKeys.written(item, Optional.empty()), id, true);
        }
        return library;
    }

    @Test
    void tags_show_as_chips_and_filter_the_list() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false));
            var pane = new InstalledPane(views.record(ModpackActions.class), url -> null);
            pane.library(library(mods.getFirst(), "Perf"));
            pane.update(Views.MESSAGES, shelved(mods, Shelf.EMPTY, Map.of()),
                    EnumSet.of(Column.NAME, Column.TAGS), false);
            new Scene(new VBox(pane, pane.tools()), 1000, 600);
            pane.getScene().getRoot().applyCss();
            pane.getScene().getRoot().layout();

            assertEquals(1, pane.lookupAll(".tag-chip").size());
            ((RadioMenuItem) item(pane, "table-filter", "filter-tag-Perf")).setSelected(true);
            assertEquals(1, table(pane).getItems().size());
        });
    }

    @Test
    void chips_carry_their_groups_icon_and_color_by_priority() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false));
            var library = UserLibrary.empty()
                    .saveGroup(new TagGroup("k", "Kind", "#112233", "line.star"))
                    .saveTag(new Tag("1", "Aaa", 0, ""))
                    .saveTag(new Tag("2", "Zzz", 0, "k"));
            for (var id : List.of("1", "2")) {
                library = library.tag(ItemKeys.written(mods.getFirst(), Optional.empty()), id, true);
            }
            var pane = new InstalledPane(views.record(ModpackActions.class), url -> null);
            pane.library(library);
            pane.update(Views.MESSAGES, shelved(mods, Shelf.EMPTY, Map.of()),
                    EnumSet.of(Column.NAME, Column.TAGS), false);
            new Scene(new VBox(pane, pane.tools()), 1000, 600);
            pane.getScene().getRoot().applyCss();
            pane.getScene().getRoot().layout();

            var chips = pane.lookupAll(".tag-chip").stream().map(Label.class::cast).toList();
            assertEquals(List.of("Zzz", "Aaa"), chips.stream().map(Label::getText).toList());
            assertTrue(chips.getFirst().getStyle().contains("#112233"));
            assertNotNull(chips.getFirst().getGraphic());
        });
    }

    @Test
    void the_first_tag_given_asks_for_the_column() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false));
            var first = new ArrayList<String>();
            var pane = new InstalledPane(views.record(ModpackActions.class), url -> null);
            pane.library(UserLibrary.empty().saveTag(new Tag("", "Perf", 0, "")));
            pane.onFirstTag(() -> first.add("column"));
            pane.update(Views.MESSAGES, shelved(mods, Shelf.EMPTY, Map.of()), Column.defaults(), false);
            new Scene(new VBox(pane, pane.tools()), 1000, 600);
            table(pane).getSelectionModel().selectAll();

            FxToolkit.find(pane, MenuButton.class, "bulk-tag").getItems().getFirst().fire();

            assertTrue(last("tag").endsWith(" true"), last("tag"));
            assertEquals(List.of("column"), first);
        });
    }

    @Test
    void the_selection_can_go_into_a_collection() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false));
            var pane = new InstalledPane(views.record(ModpackActions.class), url -> null);
            pane.library(UserLibrary.empty().createCollection("kit", "Kit"));
            pane.update(Views.MESSAGES, shelved(mods, Shelf.EMPTY, Map.of()), Column.defaults(), false);
            new Scene(new VBox(pane, pane.tools()), 1000, 600);
            table(pane).getSelectionModel().selectAll();

            var menu = FxToolkit.find(pane, MenuButton.class, "selection-collect");
            menu.getItems().getFirst().fire();
            assertTrue(last("collect").startsWith("collect kit New collection ["), last("collect"));

            menu.getItems().getLast().fire();
            assertTrue(last("collect").startsWith("collect  New collection ["), last("collect"));
        });
    }

    @Test
    void the_selection_menus_outlive_a_redraw() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false));
            var open = shelved(mods, Shelf.EMPTY, Map.of());
            var pane = grouped(Grouping.NONE, open);
            table(pane).getSelectionModel().selectAll();
            var tags = FxToolkit.find(pane, MenuButton.class, "bulk-tag");
            var collect = FxToolkit.find(pane, MenuButton.class, "selection-collect");

            pane.imagesArrived();
            pane.update(Views.MESSAGES, open, Column.defaults(), false);

            assertSame(tags, FxToolkit.find(pane, MenuButton.class, "bulk-tag"));
            assertSame(collect, FxToolkit.find(pane, MenuButton.class, "selection-collect"));
            pane.library(UserLibrary.empty().createCollection("kit", "Kit"));
            pane.update(Views.MESSAGES, open, Column.defaults(), false);
            assertEquals("menu-collect-kit", FxToolkit.find(pane, MenuButton.class, "selection-collect")
                    .getItems().getFirst().getId());
        });
    }

    @Test
    void a_tag_filter_with_nothing_left_to_match_is_dropped() {
        FxToolkit.run(() -> {
            var mods = List.of(mod("a", "modrinth", true, false), mod("b", "modrinth", true, false));
            var open = shelved(mods, Shelf.EMPTY, Map.of());
            var pane = new InstalledPane(views.record(ModpackActions.class), url -> null);
            pane.library(library(mods.getFirst(), "Perf"));
            pane.update(Views.MESSAGES, open, Column.defaults(), false);
            new Scene(new VBox(pane, pane.tools()), 1000, 600);
            ((RadioMenuItem) item(pane, "table-filter", "filter-tag-Perf")).setSelected(true);
            assertEquals(1, table(pane).getItems().size());

            pane.library(UserLibrary.empty());
            pane.update(Views.MESSAGES, open, Column.defaults(), false);

            assertEquals(2, table(pane).getItems().size());
        });
    }

    @Test
    void a_folder_opens_its_settings_and_a_dynamic_one_takes_no_drops() {
        FxToolkit.run(() -> {
            var shelf = new Shelf(List.of(new Shelf.Folder("p", "Perf", ""), new Shelf.Folder("d", "Auto", "", "", "",
                    new Shelf.Rule(List.of("Magic"), List.of(), false))), Map.of(), Set.of());
            var pane = grouped(Grouping.FOLDER, shelved(List.of(mod("a", "modrinth", true, false)), shelf, Map.of()));
            var asked = new java.util.ArrayList<String>();
            pane.onFolderSettings(asked::add);

            assertTrue(pane.accepts(heading(pane, "folder:p")));
            assertFalse(pane.accepts(heading(pane, "folder:d")));
            var menu = pane.menu(List.of(), heading(pane, "folder:d"));
            menu.getItems().stream().filter(entry -> "menu-folder-settings".equals(entry.getId())).findFirst()
                    .orElseThrow().fire();

            assertEquals(List.of("d"), asked);
        });
    }
}
