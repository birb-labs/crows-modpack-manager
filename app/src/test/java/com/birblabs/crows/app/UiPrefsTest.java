package com.birblabs.crows.app;

import static com.birblabs.crows.app.view.Column.ACTIONS;
import static com.birblabs.crows.app.view.Column.LOADER;
import static com.birblabs.crows.app.view.Column.NAME;
import static com.birblabs.crows.app.view.Column.PICTURE;
import static com.birblabs.crows.app.view.Column.VERSION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UiPrefsTest {
    @TempDir
    Path dir;

    @Test
    void a_missing_file_gives_an_open_menu_and_the_default_columns() {
        var prefs = UiPrefs.load(dir.resolve("ui.properties"));

        assertTrue(prefs.sidebarOpen());
        assertEquals(Set.of(PICTURE, NAME, VERSION), prefs.installed());
        assertEquals(Set.of(PICTURE, NAME, VERSION), prefs.search());
    }

    @Test
    void what_is_saved_is_read_back() {
        var file = dir.resolve("ui.properties");
        var changed = UiPrefs.defaults().withSidebar(false).withInstalled(Set.of(NAME, LOADER))
                .withSearch(Set.of())
                .withGrouping(com.birblabs.crows.app.view.Grouping.CREATOR);

        changed.save(file);

        assertEquals(changed, UiPrefs.load(file));
    }

    @Test
    void columns_that_cannot_be_hidden_or_do_not_exist_are_ignored() throws IOException {
        var file = Files.writeString(dir.resolve("ui.properties"), "columns.installed=NAME,ACTIONS,GONE\n");

        var prefs = UiPrefs.load(file);

        assertEquals(Set.of(NAME), prefs.installed());
        assertTrue(!ACTIONS.optional() && NAME.optional());
    }

    @Test
    void the_results_per_page_are_remembered_among_the_offered_ones() throws IOException {
        var file = dir.resolve("ui.properties");
        assertEquals(20, UiPrefs.load(file).pageSize());

        UiPrefs.defaults().withPageSize(100).save(file);
        assertEquals(100, UiPrefs.load(file).pageSize());

        assertEquals(20, UiPrefs.load(Files.writeString(file, "page.size=33")).pageSize());
    }

    @Test
    void the_panel_width_is_remembered_and_never_too_narrow() throws IOException {
        var file = dir.resolve("ui.properties");
        assertEquals(340, UiPrefs.load(file).panelWidth());

        UiPrefs.defaults().withPanelWidth(512).save(file);
        assertEquals(512, UiPrefs.load(file).panelWidth());

        assertEquals(320, UiPrefs.load(Files.writeString(file, "panel.width=10")).panelWidth());
        assertEquals(340, UiPrefs.load(Files.writeString(file, "panel.width=wide")).panelWidth());
    }
    @Test
    void the_search_filters_start_closed_and_are_remembered() {
        var file = dir.resolve("ui.properties");
        assertFalse(UiPrefs.load(file).filtersOpen());

        UiPrefs.defaults().withFiltersOpen(true).save(file);

        assertTrue(UiPrefs.load(file).filtersOpen());
    }
}
