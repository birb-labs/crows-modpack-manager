package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ModRecord;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.event.EventTarget;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** The table behind both lists, with its column and filter menus. Only the rows on screen are built. */
final class ItemTable extends VBox {
    /** What a row can do; asked again every time a row is drawn, as rows are reused. */
    interface Cells {
        List<Node> actions(ItemRow row);

        default Node toggle(ItemRow row) {
            return null;
        }
    }

    private final boolean toggles;
    private final Function<String, Image> images;
    private final ObservableList<ItemRow> items = FXCollections.observableArrayList();
    private final FilteredList<ItemRow> shown = new FilteredList<>(items);
    private final TableView<ItemRow> table = new TableView<>();
    private final Map<Column, TableColumn<ItemRow, ItemRow>> columns = new LinkedHashMap<>();
    private final MenuButton filterMenu = new MenuButton();
    private final MenuButton columnMenu = new MenuButton();
    private final HBox tools = new HBox(6, filterMenu, columnMenu);
    private Messages messages;
    private Cells cells;
    private ItemFilter filter = ItemFilter.NONE;
    private Set<Column> visible = Column.defaults();
    private String viewing;
    private Consumer<Set<Column>> onColumns = chosen -> {};
    private Consumer<String> onOpen = key -> {};
    private Object filterShape;
    private Object columnShape;
    private boolean beside;

    ItemTable(String id, boolean toggles, Function<String, Image> images) {
        this.toggles = toggles;
        this.images = images;
        table.setId(id);
        var sorted = new SortedList<>(shown);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        for (var column : Column.values()) {
            if (column != Column.ENABLED || toggles) {
                columns.put(column, column(column));
            }
        }
        table.getColumns().addAll(columns.values());
        table.setRowFactory(view -> row());
        table.setOnKeyPressed(event -> {
            var selected = table.getSelectionModel().getSelectedItem();
            if (event.getCode() == KeyCode.ENTER && selected != null) {
                onOpen.accept(selected.key());
            }
        });
        filterMenu.setId("table-filter");
        columnMenu.setId("table-columns");
        for (var menu : List.of(filterMenu, columnMenu)) {
            menu.getStyleClass().add("tool");
        }
        filterMenu.setGraphic(Icon.FILTER.node(18));
        columnMenu.setGraphic(Icon.COLUMNS.node(18));
        tools.setAlignment(Pos.CENTER_LEFT);
        tools.setMinWidth(USE_PREF_SIZE);
        table.widthProperty().addListener((observable, before, width) -> fit());
        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().add(table);
    }

    HBox tools() {
        return tools;
    }

    void onColumns(Consumer<Set<Column>> listener) {
        onColumns = listener;
    }

    void onOpen(Consumer<String> listener) {
        onOpen = listener;
    }

    void update(Messages messages, List<ItemRow> rows, Set<Column> visible, String placeholder, Cells cells) {
        this.messages = messages;
        this.cells = cells;
        this.visible = visible;
        table.setPlaceholder(Ui.label(placeholder, "muted"));
        columns.forEach((column, shown) -> {
            shown.setText(column == Column.PICTURE || column == Column.ENABLED ? ""
                    : messages.get("column." + column.name().toLowerCase(Locale.ROOT)));
        });
        fit();
        if (!items.equals(rows)) {
            items.setAll(rows);
        }
        menus();
        refresh();
    }

    void filter(String text) {
        apply(filter.withText(text));
    }

    void viewing(String key) {
        if (!Objects.equals(viewing, key)) {
            viewing = key;
            table.refresh();
        }
    }

    /** With the side panel open, the columns that do not fit make way for the name. */
    void beside(boolean value) {
        beside = value;
        fit();
    }

    private void fit() {
        var kept = EnumSet.noneOf(Column.class);
        columns.keySet().stream()
                .filter(column -> !column.optional() || visible.contains(column))
                .forEach(kept::add);
        if (beside) {
            kept.add(Column.NAME);
            var room = table.getWidth() - 16;
            for (var spare : List.of(Column.CREATOR, Column.LOADER, Column.SOURCES, Column.VERSION, Column.PICTURE,
                    toggles ? Column.ACTIONS : Column.PICTURE)) {
                if (room > 0 && kept.stream().mapToDouble(column -> columns.get(column).getMinWidth()).sum() > room) {
                    kept.remove(spare);
                }
            }
        }
        columns.forEach((column, shown) -> shown.setVisible(kept.contains(column)));
    }

    void top() {
        table.scrollTo(0);
    }

    void refresh() {
        holdFocus();
        table.refresh();
    }

    // refresh rebuilds the cells, and a focused button that leaves the scene hands focus to the side menu
    private void holdFocus() {
        var owner = getScene() == null ? null : getScene().getFocusOwner();
        for (var node = owner == null ? null : owner.getParent(); node != null; node = node.getParent()) {
            if (node == table) {
                table.requestFocus();
                return;
            }
        }
    }

    private void apply(ItemFilter changed) {
        filter = changed;
        shown.setPredicate(changed.equals(ItemFilter.NONE) ? null : changed::matches);
        var narrowed = !changed.withText("").equals(ItemFilter.NONE);
        filterMenu.getStyleClass().remove("active");
        if (narrowed) {
            filterMenu.getStyleClass().add("active");
        }
    }

    private TableColumn<ItemRow, ItemRow> column(Column column) {
        var table = new TableColumn<ItemRow, ItemRow>();
        table.setId(column.name());
        table.setReorderable(false);
        table.setCellValueFactory(data -> new ReadOnlyObjectWrapper<>(data.getValue()));
        table.setCellFactory(view -> cell(column));
        table.setSortable(column != Column.PICTURE);
        table.setComparator(ItemRow.by(column));
        switch (column) {
            case PICTURE -> fixed(table, 46);
            case NAME -> table.setMinWidth(150);
            case SOURCES -> fixed(table, 72);
            case VERSION -> sized(table, 70, 130);
            case LOADER -> sized(table, 60, 90);
            case CREATOR -> sized(table, 70, 110);
            case ACTIONS -> fixed(table, toggles ? 178 : 86);
            case ENABLED -> fixed(table, 62);
        }
        return table;
    }

    private static void fixed(TableColumn<?, ?> column, double width) {
        column.setMinWidth(width);
        column.setPrefWidth(width);
        column.setMaxWidth(width);
    }

    private static void sized(TableColumn<?, ?> column, double min, double preferred) {
        column.setMinWidth(min);
        column.setPrefWidth(preferred);
        column.setMaxWidth(preferred * 1.6);
    }

    private TableRow<ItemRow> row() {
        var row = new TableRow<ItemRow>() {
            @Override
            protected void updateItem(ItemRow item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().remove("viewing");
                if (!empty && item != null && item.key().equals(viewing)) {
                    getStyleClass().add("viewing");
                }
            }
        };
        row.setOnMouseClicked(event -> {
            if (!row.isEmpty() && !onControl(event.getTarget(), row)) {
                onOpen.accept(row.getItem().key());
            }
        });
        return row;
    }

    private static boolean onControl(EventTarget target, Node row) {
        for (var node = target instanceof Node found ? found : null; node != null && node != row;
                node = node.getParent()) {
            if (node instanceof ButtonBase) {
                return true;
            }
        }
        return false;
    }

    private TableCell<ItemRow, ItemRow> cell(Column column) {
        return new TableCell<>() {
            @Override
            protected void updateItem(ItemRow item, boolean empty) {
                super.updateItem(item, empty);
                setText(null);
                setGraphic(empty || item == null ? null : draw(column, item));
            }
        };
    }

    private Node draw(Column column, ItemRow row) {
        return switch (column) {
            case PICTURE -> dimmed(row, Pictures.tile(row.title(), images.apply(row.iconUrl()), 30));
            case NAME -> dimmed(row, name(row));
            case SOURCES -> sources(row);
            case VERSION -> plain(row.version());
            case LOADER -> plain(String.join(", ", row.loaders()));
            case CREATOR -> plain(String.join(", ", row.creators()));
            case ACTIONS -> {
                var box = new HBox(4);
                box.setAlignment(Pos.CENTER_LEFT);
                box.getChildren().addAll(cells.actions(row));
                yield box;
            }
            case ENABLED -> cells.toggle(row);
        };
    }

    private static Node dimmed(ItemRow row, Node node) {
        node.setOpacity(row.enabled() ? 1 : 0.5);
        return node;
    }

    private Node name(ItemRow row) {
        var heading = new HBox(6, plain(row.title()));
        heading.setAlignment(Pos.CENTER_LEFT);
        if (!row.warnings().isEmpty()) {
            var mark = new StackPane(Icon.WARN.node(14));
            mark.setId("warning-" + row.key());
            mark.getStyleClass().add("warning");
            mark.setMinWidth(USE_PREF_SIZE);
            mark.setAccessibleText(String.join(". ", row.warnings()));
            Tooltip.install(mark, Ui.tip(String.join("\n", row.warnings())));
            heading.getChildren().add(mark);
        }
        var under = plain(row.subtitle());
        under.getStyleClass().addAll("muted", "small");
        var text = new VBox(heading, under);
        text.setMinWidth(0);
        text.setAlignment(Pos.CENTER_LEFT);
        return text;
    }

    private static Node sources(ItemRow row) {
        var box = new HBox(8);
        box.setAlignment(Pos.CENTER_LEFT);
        if (row.source() != ModRecord.Source.NONE) {
            box.getChildren().add(site(row.source(), false));
        }
        if (row.otherSource() != ModRecord.Source.NONE && row.otherSource() != row.source()) {
            box.getChildren().add(site(row.otherSource(), true));
        }
        return box;
    }

    static Node site(ModRecord.Source source, boolean off) {
        var mark = new StackPane((source == ModRecord.Source.CURSEFORGE ? Icon.CURSEFORGE : Icon.MODRINTH).node(18));
        mark.setAccessibleText(Badges.name(source));
        if (off) {
            mark.getStyleClass().add("off");
        }
        Tooltip.install(mark, Ui.tip(Badges.name(source)));
        return mark;
    }

    private static Label plain(String text) {
        var label = new Label(text);
        label.setMinWidth(0);
        return label;
    }

    // Menus are rebuilt only when what they offer changes, or an open one would close by itself.
    private void menus() {
        var chosen = EnumSet.noneOf(Column.class);
        chosen.addAll(visible);
        var columnsNow = List.of(messages, chosen);
        if (!columnsNow.equals(columnShape)) {
            columnShape = columnsNow;
            columnMenu();
        }
        var loaders = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        var creators = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        items.forEach(row -> {
            loaders.addAll(row.loaders());
            creators.addAll(row.creators());
        });
        var filtersNow = List.of(messages, List.copyOf(loaders), List.copyOf(creators));
        if (!filtersNow.equals(filterShape)) {
            filterShape = filtersNow;
            filterMenu(loaders, creators);
        }
    }

    private void columnMenu() {
        columnMenu.setAccessibleText(messages.get("table.columns"));
        columnMenu.setTooltip(Ui.tip(messages.get("table.columns")));
        var entries = new ArrayList<MenuItem>();
        for (var column : columns.keySet()) {
            if (!column.optional()) {
                continue;
            }
            var entry = new CheckMenuItem(messages.get("column." + column.name().toLowerCase(Locale.ROOT)));
            entry.setId("column-" + column.name());
            entry.setSelected(visible.contains(column));
            entry.selectedProperty().addListener((observable, before, on) -> {
                var changed = EnumSet.noneOf(Column.class);
                changed.addAll(visible);
                if (on) {
                    changed.add(column);
                } else {
                    changed.remove(column);
                }
                onColumns.accept(changed);
            });
            entries.add(entry);
        }
        columnMenu.getItems().setAll(entries);
    }

    private void filterMenu(Set<String> loaders, Set<String> creators) {
        filterMenu.setAccessibleText(messages.get("table.filter"));
        filterMenu.setTooltip(Ui.tip(messages.get("table.filter")));
        var sites = new LinkedHashMap<String, ModRecord.Source>();
        for (var source : List.of(ModRecord.Source.MODRINTH, ModRecord.Source.CURSEFORGE)) {
            sites.put(source.name(), source);
        }
        var entries = new ArrayList<MenuItem>();
        entries.add(choice("source", messages.get("column.sources"), sites, Badges::name, filter.source(),
                ItemFilter::withSource));
        entries.add(choice("loader", messages.get("column.loader"), same(loaders), value -> value, filter.loader(),
                ItemFilter::withLoader));
        entries.add(choice("creator", messages.get("column.creator"), same(creators), value -> value,
                filter.creator(), ItemFilter::withCreator));
        if (toggles) {
            var states = new LinkedHashMap<String, Boolean>();
            states.put("true", true);
            states.put("false", false);
            entries.add(choice("enabled", messages.get("column.enabled"), states,
                    value -> messages.get(value ? "filter.yes" : "filter.no"), filter.enabled(),
                    ItemFilter::withEnabled));
        }
        for (var flag : toggles ? ItemFilter.Flag.values() : new ItemFilter.Flag[0]) {
            var entry = new CheckMenuItem(messages.get("filter." + flag.name().toLowerCase(Locale.ROOT)));
            entry.setId("filter-flag-" + flag.name());
            entry.setSelected(filter.flags().contains(flag));
            entry.selectedProperty().addListener((observable, before, on) -> {
                var flags = EnumSet.noneOf(ItemFilter.Flag.class);
                flags.addAll(filter.flags());
                if (on) {
                    flags.add(flag);
                } else {
                    flags.remove(flag);
                }
                apply(filter.withFlags(Set.copyOf(flags)));
            });
            entries.add(entry);
        }
        filterMenu.getItems().setAll(entries);
    }

    private static Map<String, String> same(Set<String> values) {
        var map = new LinkedHashMap<String, String>();
        values.forEach(value -> map.put(value, value));
        return map;
    }

    private <T> Menu choice(String id, String title, Map<String, T> values, Function<T, String> label, T current,
            BiFunction<ItemFilter, T, ItemFilter> narrow) {
        var menu = new Menu(title);
        var group = new ToggleGroup();
        var all = new LinkedHashMap<String, T>();
        all.put("all", null);
        all.putAll(values);
        all.forEach((key, value) -> {
            var entry = new RadioMenuItem(value == null ? messages.get("filter.all") : label.apply(value));
            entry.setId("filter-" + id + "-" + key);
            entry.setToggleGroup(group);
            entry.setSelected(Objects.equals(current, value));
            entry.selectedProperty().addListener((observable, before, on) -> {
                if (on) {
                    apply(narrow.apply(filter, value));
                }
            });
            menu.getItems().add(entry);
        });
        return menu;
    }
}
