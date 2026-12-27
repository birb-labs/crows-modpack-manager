package com.birblabs.crows.app;

import com.birblabs.crows.app.view.Column;
import com.birblabs.crows.app.view.Grouping;
import com.birblabs.crows.core.PropertiesFile;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

public record UiPrefs(boolean sidebarOpen, Set<Column> installed, Set<Column> search, Grouping grouping,
        int panelWidth, int pageSize, boolean filtersOpen) {
    public static final List<Integer> PAGE_SIZES = List.of(20, 50, 100);
    public static final int NARROWEST_PANEL = 320;
    private static final int PANEL = 340;

    public UiPrefs {
        installed = fixed(installed);
        search = fixed(search);
        panelWidth = Math.max(NARROWEST_PANEL, panelWidth);
        pageSize = PAGE_SIZES.contains(pageSize) ? pageSize : PAGE_SIZES.getFirst();
    }

    public static UiPrefs defaults() {
        return new UiPrefs(true, Column.defaults(), Column.defaults(), Grouping.NONE, PANEL, PAGE_SIZES.getFirst(),
                false);
    }

    public static UiPrefs load(Path file) {
        var stored = PropertiesFile.read(file);
        return new UiPrefs(!"closed".equals(stored.getProperty("sidebar")),
                columns(stored.getProperty("columns.installed")), columns(stored.getProperty("columns.search")),
                grouping(stored.getProperty("group")), number(stored.getProperty("panel.width"), PANEL),
                number(stored.getProperty("page.size"), PAGE_SIZES.getFirst()), "open".equals(stored.getProperty("filters")));
    }

    public void save(Path file) {
        var stored = new Properties();
        stored.setProperty("sidebar", sidebarOpen ? "open" : "closed");
        stored.setProperty("columns.installed", names(installed));
        stored.setProperty("columns.search", names(search));
        stored.setProperty("group", grouping.name());
        stored.setProperty("panel.width", Integer.toString(panelWidth));
        stored.setProperty("page.size", Integer.toString(pageSize));
        stored.setProperty("filters", filtersOpen ? "open" : "closed");
        PropertiesFile.write(file, stored);
    }

    public UiPrefs withSidebar(boolean open) {
        return new UiPrefs(open, installed, search, grouping, panelWidth, pageSize, filtersOpen);
    }

    public UiPrefs withInstalled(Set<Column> columns) {
        return new UiPrefs(sidebarOpen, columns, search, grouping, panelWidth, pageSize, filtersOpen);
    }

    public UiPrefs withSearch(Set<Column> columns) {
        return new UiPrefs(sidebarOpen, installed, columns, grouping, panelWidth, pageSize, filtersOpen);
    }

    public UiPrefs withGrouping(Grouping chosen) {
        return new UiPrefs(sidebarOpen, installed, search, chosen, panelWidth, pageSize, filtersOpen);
    }

    public UiPrefs withPanelWidth(int width) {
        return new UiPrefs(sidebarOpen, installed, search, grouping, width, pageSize, filtersOpen);
    }

    public UiPrefs withPageSize(int size) {
        return new UiPrefs(sidebarOpen, installed, search, grouping, panelWidth, size, filtersOpen);
    }

    public UiPrefs withFiltersOpen(boolean open) {
        return new UiPrefs(sidebarOpen, installed, search, grouping, panelWidth, pageSize, open);
    }

    private static int number(String stored, int fallback) {
        try {
            return stored == null ? fallback : Integer.parseInt(stored.strip());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static Grouping grouping(String stored) {
        return Arrays.stream(Grouping.values()).filter(value -> value.name().equals(stored)).findFirst()
                .orElse(Grouping.NONE);
    }

    private static Set<Column> fixed(Set<Column> columns) {
        var copy = EnumSet.noneOf(Column.class);
        copy.addAll(columns);
        return Collections.unmodifiableSet(copy);
    }

    private static String names(Set<Column> columns) {
        return columns.stream().map(Column::name).collect(Collectors.joining(","));
    }

    private static Set<Column> columns(String stored) {
        if (stored == null) {
            return Column.defaults();
        }
        var names = Set.of(stored.split(","));
        return Arrays.stream(Column.values())
                .filter(column -> column.optional() && names.contains(column.name()))
                .collect(Collectors.toSet());
    }
}
