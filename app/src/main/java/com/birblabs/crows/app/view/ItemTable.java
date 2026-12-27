package com.birblabs.crows.app.view;

import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Tag;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.ListChangeListener;
import javafx.event.EventTarget;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

final class ItemTable extends VBox {
    /** What a row can do; asked again every time a row is drawn, as rows are reused. */
    interface Cells {
        List<Node> actions(ItemRow row);

        default Node toggle(ItemRow row) {
            return null;
        }

        default Node header(Line.Header header) {
            return null;
        }

        /** For items the keys chosen, for a heading the heading and no keys. */
        default ContextMenu menu(List<String> keys, Line.Header header) {
            return null;
        }

        default boolean accepts(Line.Header header) {
            return false;
        }

        default void drop(Line.Header header, List<String> keys) {
        }
    }

    private final boolean toggles;
    private final Function<String, Image> images;
    private final TableView<Line> table = new TableView<>();
    private final Map<Column, TableColumn<Line, Line>> columns = new LinkedHashMap<>();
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
    private BiConsumer<String, Boolean> onOpenGroup = (key, open) -> {};
    private Consumer<List<String>> onSelection = keys -> {};
    private List<ItemRow> rows = List.of();
    private List<Group> groups = List.of();
    private Set<String> closed = Set.of();
    private List<String> dragged = List.of();
    private List<String> reported = List.of();
    private ContextMenu menu;
    private boolean arranging;
    private MenuButton held;
    private boolean stale;
    private Object filterShape;
    private Object columnShape;
    private Object scope;

    private static final int FACES = 4;
    private static final int CHECKS = 34;

    private final Set<String> checked = new HashSet<>();
    private final CheckBox all = new CheckBox();
    private TableColumn<Line, Line> checks;
    private Consumer<List<ItemRow>> onChecked = rows -> {};
    private Function<String, String> identity = Function.identity();
    private List<ItemRow> matching = List.of();
    private List<String> told = List.of();

    private IconLibrary icons = new IconLibrary(UserIcons.none());
    private InstanceIcons marks = InstanceIcons.none();

    ItemTable(String id, boolean toggles, Function<String, Image> images) {
        this.toggles = toggles;
        this.images = images;
        table.setId(id);
        // Sorting happens inside the groups, so headings stay where they are.
        table.setSortPolicy(view -> {
            arrange();
            return true;
        });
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
                activate(selected);
            }
        });
        table.getSelectionModel().getSelectedItems().addListener((ListChangeListener<Line>) change -> {
            var chosen = arranging ? List.<String>of() : selected();
            if (chosen.size() > 1) {
                checkOnly(chosen);
            }
            report();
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

    /** For a table of what a site found: narrowing only the rows loaded so far would hide matches. */
    void withoutFilter() {
        tools.getChildren().remove(filterMenu);
    }

    void onColumns(Consumer<Set<Column>> listener) {
        onColumns = listener;
    }

    void onOpen(Consumer<String> listener) {
        onOpen = listener;
    }

    void onOpenGroup(BiConsumer<String, Boolean> listener) {
        onOpenGroup = listener;
    }

    /** Only a table with a listener lets several rows be chosen. */
    void onSelection(Consumer<List<String>> listener) {
        onSelection = listener;
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
    }

    /** Only a table with a listener shows check boxes. */
    void onChecked(Consumer<List<ItemRow>> listener) {
        onChecked = listener;
        checks = new TableColumn<>();
        checks.setId("CHECK");
        checks.setReorderable(false);
        checks.setSortable(false);
        checks.setCellValueFactory(data -> new ReadOnlyObjectWrapper<>(data.getValue()));
        checks.setCellFactory(view -> checkCell());
        fixed(checks, CHECKS);
        all.setId("check-all");
        all.setOnAction(event -> check(matching.stream().map(ItemRow::key).toList(), all.isSelected()));
        checks.setGraphic(all);
        table.getColumns().addFirst(checks);
    }

    /** Keys that only differ in what changes over the life of a row stand for the same check. */
    void identity(Function<String, String> same) {
        identity = same;
    }

    List<ItemRow> checked() {
        return rows.stream().filter(row -> isChecked(row.key())).toList();
    }

    void uncheck() {
        checkOnly(List.of());
    }

    private boolean isChecked(String key) {
        return checked.contains(identity.apply(key));
    }

    private void check(List<String> keys, boolean on) {
        for (var key : keys) {
            if (on) {
                checked.add(identity.apply(key));
            } else {
                checked.remove(identity.apply(key));
            }
        }
        checksChanged();
    }

    private void checkOnly(List<String> keys) {
        if (checks != null) {
            checked.clear();
            check(keys, true);
        }
    }

    private void checksChanged() {
        show(all, matching.stream().map(ItemRow::key).toList());
        var now = checked().stream().map(ItemRow::key).toList();
        refresh();
        if (!now.equals(told)) {
            told = now;
            onChecked.accept(checked());
        }
    }

    private void show(CheckBox box, List<String> keys) {
        var on = keys.stream().filter(this::isChecked).count();
        box.setIndeterminate(on > 0 && on < keys.size());
        box.setSelected(on > 0 && on == keys.size());
    }

    private TableCell<Line, Line> checkCell() {
        return new TableCell<>() {
            @Override
            protected void updateItem(Line line, boolean empty) {
                super.updateItem(line, empty);
                setGraphic(null);
                if (empty || line == null) {
                    return;
                }
                var box = new CheckBox();
                var keys = switch (line) {
                    case Line.Header header -> header.rows();
                    case Line.Item item -> List.of(item.row().key());
                };
                var name = switch (line) {
                    case Line.Header header -> header.group().title();
                    case Line.Item item -> item.row().title();
                };
                box.setId(line instanceof Line.Header header ? "check-group-" + header.group().key()
                        : "check-" + keys.getFirst());
                box.setAccessibleText(name);
                show(box, keys);
                box.setOnAction(event -> check(keys, box.isSelected()));
                setGraphic(box);
            }
        };
    }

    List<String> selected() {
        return table.getSelectionModel().getSelectedItems().stream()
                .filter(Line.Item.class::isInstance)
                .map(line -> ((Line.Item) line).row().key())
                .distinct()
                .toList();
    }

    void unselect() {
        table.getSelectionModel().clearSelection();
    }

    /** Takes effect with the next update. */
    void group(List<Group> groups, Set<String> closed) {
        this.groups = groups;
        this.closed = closed;
    }

    void activate(Line line) {
        switch (line) {
            case Line.Header header -> onOpenGroup.accept(header.group().key(), !header.open());
            case Line.Item item -> onOpen.accept(item.row().key());
        }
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
        this.rows = List.copyOf(rows);
        // A tag no row has any more would leave an empty list and no menu entry to undo it.
        var tag = filter.tag();
        if (tag != null && !rows.isEmpty() && rows.stream()
                .noneMatch(row -> row.tags().stream().anyMatch(found -> found.name().equals(tag)))) {
            filterShape = null;
            apply(filter.withTag(null));
        } else {
            arrange();
        }
        menus();
        refresh();
    }

    void filter(String text) {
        apply(filter.withText(text));
    }

    /** While this menu of a row is open the rows stay as they are, or it would close by itself. */
    void hold(MenuButton menu) {
        menu.showingProperty().addListener((observable, before, showing) -> {
            if (showing) {
                held = menu;
            } else if (held == menu) {
                held = null;
                if (stale) {
                    stale = false;
                    arrange();
                    refresh();
                }
            }
        });
    }

    private boolean held() {
        return held != null && held.isShowing() && held.getScene() != null;
    }

    private void arrange() {
        if (arranging) {
            return;
        }
        if (held()) {
            stale = true;
            return;
        }
        arranging = true;
        try {
            var matching = rows.stream()
                    .filter(row -> filter.equals(ItemFilter.NONE) || filter.matches(row))
                    .collect(Collectors.toCollection(ArrayList::new));
            order().ifPresent(matching::sort);
            this.matching = matching;
            if (checks != null && !rows.isEmpty()) {
                // What a filter hides must not be acted on unseen.
                checked.retainAll(matching.stream().map(row -> identity.apply(row.key())).collect(Collectors.toSet()));
            }
            var lines = Line.arrange(matching, groups, closed, !filter.equals(ItemFilter.NONE));
            if (!lines.equals(table.getItems())) {
                var before = marks(table.getItems());
                var chosen = table.getSelectionModel().getSelectedIndices().stream().map(before::get).toList();
                table.getSelectionModel().clearSelection();
                table.getItems().setAll(lines);
                var after = marks(lines);
                for (var mark : chosen) {
                    var at = after.indexOf(mark);
                    if (at < 0 && mark.copy() > 0) {
                        at = after.indexOf(new Mark(mark.key(), 0));
                    }
                    if (at >= 0) {
                        table.getSelectionModel().select(at);
                    }
                }
            }
        } finally {
            arranging = false;
        }
        report();
        if (checks != null) {
            checksChanged();
        }
    }

    /** Which line was chosen: a heading, or one of the places a row is listed at. */
    private record Mark(String key, int copy) {}

    private static List<Mark> marks(List<Line> lines) {
        var seen = new HashMap<String, Integer>();
        return lines.stream()
                .map(line -> switch (line) {
                    case Line.Header header -> new Mark(header.group().key(), -1);
                    case Line.Item item -> new Mark(item.row().key(), seen.merge(item.row().key(), 1, Integer::sum) - 1);
                })
                .toList();
    }

    private Optional<Comparator<ItemRow>> order() {
        return table.getSortOrder().stream()
                .map(column -> {
                    var order = ItemRow.by(Column.valueOf(column.getId()));
                    return column.getSortType() == TableColumn.SortType.DESCENDING ? order.reversed() : order;
                })
                .reduce(Comparator::thenComparing);
    }

    private void report() {
        if (arranging) {
            return;
        }
        var chosen = selected();
        if (!chosen.equals(reported)) {
            reported = chosen;
            onSelection.accept(chosen);
        }
    }

    void viewing(String key) {
        if (!Objects.equals(viewing, key)) {
            viewing = key;
            table.refresh();
        }
    }

    void scope(Object shown) {
        if (scope != null && !scope.equals(shown)) {
            unfilter();
        }
        scope = shown;
    }

    void unfilter() {
        apply(ItemFilter.NONE.withText(filter.text()));
        filterShape = null;
    }

    private void fit() {
        var kept = EnumSet.noneOf(Column.class);
        columns.keySet().stream()
                .filter(column -> !column.optional() || visible.contains(column))
                .forEach(kept::add);
        kept.add(Column.NAME);
        // In a tree the picture goes along with the name, or it would not step in with it.
        var inName = !groups.isEmpty() && kept.remove(Column.PICTURE);
        columns.get(Column.NAME).setMinWidth(inName ? 188 : 150);
        var room = table.getWidth() - 16 - (checks == null ? 0 : CHECKS);
        for (var spare : List.of(Column.CREATOR, Column.LOADER, Column.SOURCES, Column.TAGS, Column.VERSION,
                Column.PICTURE,
                toggles ? Column.ACTIONS : Column.PICTURE)) {
            if (room > 0 && kept.stream().mapToDouble(column -> columns.get(column).getMinWidth()).sum() > room) {
                kept.remove(spare);
            }
        }
        columns.forEach((column, shown) -> shown.setVisible(kept.contains(column)));
    }

    void top() {
        table.scrollTo(0);
    }

    void refresh() {
        if (held()) {
            stale = true;
            return;
        }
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
        arrange();
        var narrowed = !changed.withText("").equals(ItemFilter.NONE);
        filterMenu.getStyleClass().remove("active");
        if (narrowed) {
            filterMenu.getStyleClass().add("active");
        }
    }

    private TableColumn<Line, Line> column(Column column) {
        var table = new TableColumn<Line, Line>();
        table.setId(column.name());
        table.setReorderable(false);
        table.setCellValueFactory(data -> new ReadOnlyObjectWrapper<>(data.getValue()));
        table.setCellFactory(view -> cell(column));
        table.setSortable(column != Column.PICTURE);
        switch (column) {
            case PICTURE -> fixed(table, 46);
            case NAME -> table.setMinWidth(150);
            case SOURCES -> fixed(table, 72);
            case VERSION -> sized(table, 70, 130);
            case LOADER -> sized(table, 60, 90);
            case CREATOR -> sized(table, 70, 110);
            case TAGS -> sized(table, 110, 150);
            case ACTIONS -> fixed(table, toggles ? 178 : 154);
            case ENABLED -> fixed(table, 52);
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

    private TableRow<Line> row() {
        var row = new TableRow<Line>() {
            @Override
            protected void updateItem(Line line, boolean empty) {
                super.updateItem(line, empty);
                getStyleClass().removeAll("viewing", "group");
                if (empty || line == null) {
                    return;
                }
                if (line instanceof Line.Header) {
                    getStyleClass().add("group");
                } else if (((Line.Item) line).row().key().equals(viewing)) {
                    getStyleClass().add("viewing");
                }
            }
        };
        row.setOnMouseClicked(event -> {
            // Ctrl and Shift only choose.
            if (event.getButton() != MouseButton.PRIMARY || row.isEmpty() || onControl(event.getTarget(), row)) {
                return;
            }
            if (event.isShortcutDown() || event.isShiftDown()) {
                checkOnly(selected());
            } else {
                activate(row.getItem());
            }
        });
        row.setOnContextMenuRequested(event -> {
            if (menu != null) {
                menu.hide();
            }
            menu = row.isEmpty() || cells == null ? null : row.getItem() instanceof Line.Header header
                    ? cells.menu(List.of(), header)
                    : cells.menu(chosen(row.getItem()), null);
            if (menu != null) {
                menu.show(row, event.getScreenX(), event.getScreenY());
                event.consume();
            }
        });
        row.setOnDragDetected(event -> {
            if (!row.isEmpty() && row.getItem() instanceof Line.Item) {
                dragged = chosen(row.getItem());
                var content = new ClipboardContent();
                content.putString(String.join("\n", dragged));
                row.startDragAndDrop(TransferMode.MOVE).setContent(content);
                event.consume();
            }
        });
        row.setOnDragOver(event -> {
            if (takes(row, event.getGestureSource())) {
                event.acceptTransferModes(TransferMode.MOVE);
                event.consume();
            }
        });
        row.setOnDragDropped(event -> {
            if (takes(row, event.getGestureSource())) {
                cells.drop((Line.Header) row.getItem(), dragged);
                event.setDropCompleted(true);
                event.consume();
            }
        });
        return row;
    }

    // Only rows of this table may be dropped on it.
    private boolean takes(TableRow<Line> row, Object source) {
        return source instanceof TableRow<?> from && from.getTableView() == table && !row.isEmpty()
                && row.getItem() instanceof Line.Header header && cells.accepts(header);
    }

    // A row that is part of the selection stands for all of it.
    private List<String> chosen(Line line) {
        var key = ((Line.Item) line).row().key();
        var selected = selected();
        return selected.contains(key) ? selected : List.of(key);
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

    private TableCell<Line, Line> cell(Column column) {
        return new TableCell<>() {
            @Override
            protected void updateItem(Line line, boolean empty) {
                super.updateItem(line, empty);
                setText(null);
                setGraphic(empty || line == null ? null : switch (line) {
                    case Line.Header header -> draw(column, header);
                    case Line.Item item -> draw(column, item);
                });
            }

            @Override
            protected void layoutChildren() {
                super.layoutChildren();
                if (getGraphic() instanceof Branch branch) {
                    branch.span(getHeight());
                }
            }
        };
    }

    private Node draw(Column column, Line.Header header) {
        return switch (column) {
            case NAME -> branch(header, header.group().key(), heading(header));
            case ENABLED -> cells.header(header);
            default -> null;
        };
    }

    void icons(IconLibrary library) {
        icons = library;
    }

    void marks(InstanceIcons pictures) {
        marks = pictures;
    }

    private Node loaderMarks(ItemRow row) {
        var box = new HBox(6);
        box.setAlignment(Pos.CENTER_LEFT);
        row.loaders().forEach(loader -> box.getChildren().add(marks.loader(loader, 16)));
        return box;
    }

    private Node faces(ItemRow row) {
        var box = new HBox(4);
        box.setAlignment(Pos.CENTER_LEFT);
        var names = row.creators();
        for (var at = 0; at < Math.min(names.size(), FACES); at++) {
            box.getChildren().add(face(at, names.get(at), row.photos().get(names.get(at))));
        }
        if (names.size() > FACES) {
            var more = new Label("+" + (names.size() - FACES));
            more.setId("creator-more");
            more.getStyleClass().add("muted");
            var rest = String.join(", ", names.subList(FACES, names.size()));
            more.setTooltip(Ui.tip(rest));
            more.setAccessibleText(rest);
            box.getChildren().add(more);
        }
        return box;
    }

    private Label face(int at, String name, String url) {
        var face = new Label(Ui.initial(name));
        face.setId("creator-" + at);
        face.getStyleClass().add("face");
        face.setMinSize(22, 22);
        face.setMaxSize(22, 22);
        face.setTooltip(Ui.tip(name));
        face.setAccessibleText(name);
        var image = url == null ? null : images.apply(url);
        if (image != null) {
            var view = new ImageView(image);
            view.setFitWidth(22);
            view.setFitHeight(22);
            view.setClip(new Circle(11, 11, 11));
            face.setGraphic(view);
            face.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        }
        return face;
    }

    private Node heading(Line.Header header) {
        var arrow = (header.open() ? Icon.CHEVRON_DOWN : Icon.CHEVRON_RIGHT).node(14);
        var title = plain(header.group().title());
        title.getStyleClass().add("group-title");
        var count = plain("(" + header.rows().size() + ")");
        count.getStyleClass().add("muted");
        count.setMinWidth(USE_PREF_SIZE);
        var icon = icons.node(header.group().icon(), 20, header.group().color());
        icon.setId("group-icon-" + header.group().key());
        var box = new HBox(8, arrow, icon, title, count);
        box.setId("group-" + header.group().key());
        box.setAlignment(Pos.CENTER_LEFT);
        box.setAccessibleText(header.group().title());
        return box;
    }

    private static Node branch(Line line, String key, Node content) {
        var branch = new Branch(line, content);
        branch.setId("branch-" + key);
        return branch;
    }

    private Node picture(ItemRow row) {
        return Pictures.tile(row.title(), images.apply(row.iconUrl()), 30);
    }

    private Node named(Line.Item line) {
        var row = line.row();
        if (groups.isEmpty()) {
            return dimmed(row, name(row));
        }
        var text = name(row);
        HBox.setHgrow(text, Priority.ALWAYS);
        var content = new HBox(8, text);
        content.setAlignment(Pos.CENTER_LEFT);
        content.setMinWidth(0);
        if (visible.contains(Column.PICTURE)) {
            var picture = picture(row);
            picture.setId("picture-" + row.key());
            content.getChildren().addFirst(picture);
        }
        return branch(line, row.key(), dimmed(row, content));
    }

    private Node draw(Column column, Line.Item line) {
        var row = line.row();
        return switch (column) {
            case PICTURE -> dimmed(row, picture(row));
            case NAME -> named(line);
            case SOURCES -> sources(row);
            case VERSION -> plain(row.version());
            case LOADER -> loaderMarks(row);
            case CREATOR -> toggles ? faces(row) : plain(String.join(", ", row.creators()));
            case TAGS -> {
                var chips = new HBox(4);
                chips.setAlignment(Pos.CENTER_LEFT);
                row.tags().forEach(tag -> chips.getChildren().add(TagChips.chip(tag, icons)));
                if (!row.tags().isEmpty()) {
                    Tooltip.install(chips, Ui.tip(row.tags().stream().map(Tag::name).collect(Collectors.joining(", "))));
                }
                yield chips;
            }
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
        if (!row.note().isEmpty()) {
            var mark = new StackPane(Icon.NOTE.node(14));
            mark.setId("note-" + row.key());
            mark.setMinWidth(USE_PREF_SIZE);
            mark.setAccessibleText(row.note());
            var tip = Ui.tip(row.note());
            tip.setWrapText(true);
            tip.setMaxWidth(360);
            Tooltip.install(mark, tip);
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
        rows.forEach(row -> {
            loaders.addAll(row.loaders());
            creators.addAll(row.creators());
        });
        var tags = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        rows.forEach(row -> row.tags().forEach(tag -> tags.add(tag.name())));
        var filtersNow = List.of(messages, List.copyOf(loaders), List.copyOf(creators), List.copyOf(tags));
        if (!filtersNow.equals(filterShape)) {
            filterShape = filtersNow;
            filterMenu(loaders, creators, tags);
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

    private void filterMenu(Set<String> loaders, Set<String> creators, Set<String> tags) {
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
        if (!tags.isEmpty()) {
            entries.add(choice("tag", messages.get("column.tags"), same(tags), value -> value, filter.tag(),
                    ItemFilter::withTag));
        }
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
