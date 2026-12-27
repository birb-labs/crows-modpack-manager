package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Catalog;
import com.birblabs.crows.modpack.Categories;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ItemKeys;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.Shelf;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.Templates;
import com.birblabs.crows.modpack.UserLibrary;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

final class InstalledPane extends VBox implements ItemTable.Cells {
    private final ModpackActions actions;
    private final ItemTable table;
    private final Map<String, Installed> files = new HashMap<>();
    private Messages messages;
    private ModpacksState.Open open;
    private boolean busy;
    private final NameBar nameBar = new NameBar();
    private final SelectionBar selectionBar = new SelectionBar();
    private final MenuButton groupMenu = new MenuButton();
    private final Button tagsButton = new Button();
    private UserLibrary library = UserLibrary.empty();
    private Runnable onFirstTag = () -> {};
    private Runnable onTags = () -> {};
    private final Button newFolder = new Button();
    private final Button recommended = new Button();
    private final Button recommendedEmpty = new Button();
    private Grouping grouping = Grouping.NONE;
    private Consumer<Grouping> onGrouping = chosen -> {};
    private Consumer<String> onFolderSettings = id -> {};
    private List<String> categories = List.of();
    private Object scope;
    private Object groupShape;
    private Object selectionShape;

    private ModRecord.Source photoSite = ModRecord.Source.MODRINTH;

    InstalledPane(ModpackActions actions, Function<String, Image> images) {
        this.actions = actions;
        this.table = new ItemTable("installed-list", true, images);
        table.onOpen(key -> actions.details(files.get(key).file()));
        table.onOpenGroup(actions::openGroup);
        table.onSelection(keys -> {});
        table.onChecked(this::selection);
        table.identity(this::identity);
        VBox.setVgrow(table, Priority.ALWAYS);
        setSpacing(8);
        getChildren().addAll(nameBar, recommendedEmpty, table, selectionBar);
        groupMenu.setId("group-menu");
        groupMenu.getStyleClass().add("tool");
        groupMenu.setGraphic(Icon.GROUP.node(18));
        newFolder.setId("new-folder");
        newFolder.getStyleClass().addAll("ghost", "icon-button");
        newFolder.setGraphic(Icon.FOLDER_PLUS.node(18));
        newFolder.setMinWidth(USE_PREF_SIZE);
        newFolder.setOnAction(event -> ask("folder.name", "", name -> actions.createFolder("", name)));
        tagsButton.setId("tags");
        tagsButton.getStyleClass().addAll("ghost", "icon-button");
        tagsButton.setGraphic(Icon.TAG.node(18));
        tagsButton.setMinWidth(USE_PREF_SIZE);
        tagsButton.setOnAction(event -> onTags.run());
        recommended.setId("recommended");
        recommended.getStyleClass().addAll("ghost", "icon-button");
        recommended.setGraphic(Icon.STAR.node(18));
        recommended.setMinWidth(USE_PREF_SIZE);
        recommended.setOnAction(event -> actions.addRecommended());
        recommendedEmpty.setId("recommended-empty");
        recommendedEmpty.getStyleClass().add("primary");
        recommendedEmpty.setOnAction(event -> actions.addRecommended());
        table.tools().getChildren().addAll(0, List.of(groupMenu, newFolder, tagsButton, recommended));
    }

    void marks(InstanceIcons pictures) {
        table.marks(pictures);
    }

    void icons(IconLibrary library) {
        table.icons(library);
    }

    void grouping(Grouping chosen) {
        grouping = chosen;
    }

    void library(UserLibrary kept) {
        library = kept;
    }

    void onFirstTag(Runnable listener) {
        onFirstTag = listener;
    }

    void onTags(Runnable listener) {
        onTags = listener;
    }

    /** The category names of what is on screen. */
    List<String> categories() {
        return categories;
    }

    void onFolderSettings(Consumer<String> listener) {
        onFolderSettings = listener;
    }

    void onGrouping(Consumer<Grouping> listener) {
        onGrouping = listener;
    }

    HBox tools() {
        return table.tools();
    }

    void onColumns(Consumer<Set<Column>> listener) {
        table.onColumns(listener);
    }

    void filter(String text) {
        table.filter(text);
    }

    void imagesArrived() {
        table.refresh();
    }

    void update(Messages messages, ModpacksState.Open open, Set<Column> columns, boolean busy) {
        this.messages = messages;
        this.open = open;
        this.busy = busy;
        files.clear();
        var titles = open.installed().stream().collect(Collectors.toMap(Installed::file, Installed::title,
                (first, second) -> first));
        var rows = new ArrayList<ItemRow>();
        for (var item : open.installed()) {
            var row = row(item, open.twins().get(item.file()), open.updates().get(item.file()),
                    item.record().map(record -> open.about().get(record.ref())).orElse(null),
                    open.facts().get(item.file()), titles, messages, tagging().of(item))
                    .withNote(open.shelf().noteOf(
                            ItemKeys.read(item, Optional.ofNullable(open.twins().get(item.file())))));
            row = row.withPhotos(photos(item, row.creators()));
            files.put(row.key(), item);
            rows.add(row);
        }
        categories = rows.stream().flatMap(row -> row.categories().stream()).distinct().toList();
        var panel = open.panel();
        var shown = List.of(open.instance().root(), open.kind());
        if (!shown.equals(scope)) {
            scope = shown;
            nameBar.close();
            table.unselect();
            table.uncheck();
        }
        tools(messages);
        offerRecommended(messages);
        var folderByRow = new HashMap<String, String>();
        files.forEach((key, item) -> folderByRow.put(key,
                open.shelf().folderOf(ItemKeys.read(item, twin(item)))));
        var tagOrder = library.ordered().stream().map(Tag::name).toList();
        table.group(grouping.groups(rows, open.shelf(), folderByRow, messages, tagOrder), open.shelf().closed());
        table.scope(shown);
        table.viewing(panel == null || panel.file() == null ? null : panel.file().toString());
        table.update(messages, rows, columns, messages.get(emptyKey(busy, open.installed().size())), this);
        selection(table.checked());
    }

    // An empty instance gets the offer in plain words, one with mods only the button among the tools.
    private void offerRecommended(Messages messages) {
        var listed = open.kind() == ContentKind.MOD
                && Templates.find(open.instance().minecraft(), open.instance().loader()).isPresent();
        var text = messages.get("modpacks.add_recommended");
        recommended.setVisible(listed);
        recommended.setManaged(listed);
        recommended.setDisable(busy);
        recommended.setAccessibleText(text);
        recommended.setTooltip(Ui.tip(text));
        var empty = listed && !busy && open.installed().isEmpty();
        recommendedEmpty.setVisible(empty);
        recommendedEmpty.setManaged(empty);
        recommendedEmpty.setText(text.toUpperCase(Locale.ROOT));
    }

    private void tools(Messages messages) {
        newFolder.setVisible(grouping == Grouping.FOLDER);
        newFolder.setManaged(grouping == Grouping.FOLDER);
        newFolder.setAccessibleText(messages.get("folder.new"));
        newFolder.setTooltip(Ui.tip(messages.get("folder.new")));
        tagsButton.setAccessibleText(messages.get("tags.title"));
        tagsButton.setTooltip(Ui.tip(messages.get("tags.title")));
        var shape = List.of(messages, grouping);
        if (shape.equals(groupShape)) {
            return;
        }
        groupShape = shape;
        groupMenu.setText(messages.get(grouping == Grouping.NONE ? "group.by" : "group." + grouping.name()));
        groupMenu.setAccessibleText(messages.get("group.by"));
        groupMenu.setTooltip(Ui.tip(messages.get("group.by")));
        var toggles = new ToggleGroup();
        var entries = new ArrayList<MenuItem>();
        for (var value : Grouping.values()) {
            var entry = new RadioMenuItem(messages.get("group." + value.name()));
            entry.setId("group-" + value.name());
            entry.setToggleGroup(toggles);
            entry.setSelected(value == grouping);
            entry.setOnAction(event -> onGrouping.accept(value));
            entries.add(entry);
        }
        groupMenu.getItems().setAll(entries);
    }

    private void ask(String prompt, String initial, Consumer<String> answer) {
        nameBar.ask(messages, messages.get(prompt), initial, answer);
    }

    private List<Installed> items(List<String> keys) {
        return keys.stream().map(files::get).filter(Objects::nonNull).toList();
    }

    // A check follows its file through enabling, unless a second copy makes the names ambiguous.
    private String identity(String key) {
        var base = key.endsWith(Installed.DISABLED)
                ? key.substring(0, key.length() - Installed.DISABLED.length())
                : key;
        return files.containsKey(base) && files.containsKey(base + Installed.DISABLED) ? key : base;
    }

    private void selection(List<ItemRow> rows) {
        if (messages == null) {
            return;
        }
        var items = items(rows.stream().map(ItemRow::key).toList());
        var outdated = items.stream()
                .filter(item -> open.updates().containsKey(item.file())
                        && item.record().filter(ModRecord::locked).isEmpty())
                .toList();
        // Built again only when what they offer changes, or an open menu would close by itself.
        var now = List.of(messages, items, items.stream().map(this::twin).toList(), outdated, busy,
                open.shelf().folders(), library);
        if (now.equals(selectionShape)) {
            return;
        }
        selectionShape = now;
        var offered = new ArrayList<Node>();
        if (!outdated.isEmpty()) {
            offered.add(bulk("update", Icon.UP, "modpacks.update", () -> actions.update(outdated)));
        }
        offered.add(bulk("enable", Icon.CHECK, "selection.enable", () -> actions.enableAll(items, true)));
        offered.add(bulk("disable", Icon.BAN, "selection.disable", () -> actions.enableAll(items, false)));
        offered.add(menu("bulk-tag", Icon.TAG, "selection.tag", tagging().adding(items, messages)));
        offered.add(menu("bulk-untag", Icon.UNTAG, "selection.untag", tagging().removing(items)));
        offered.add(menu("bulk-move", Icon.FOLDER, "folder.move", targets(items)));
        offered.add(menu("selection-collect", Icon.COLLECT, "collections.add", collecting(items)));
        var delete = Ui.confirmedIcon("bulk-delete", Icon.TRASH, messages.get("modpacks.remove"),
                messages.get("selection.delete_confirm", items.size()), busy, () -> actions.remove(items));
        offered.add(delete);
        selectionBar.update(messages, items.size(), offered, () -> {
            table.uncheck();
            table.unselect();
        });
    }

    private Button bulk(String id, Icon icon, String key, Runnable action) {
        return Ui.icon("bulk-" + id, icon, messages.get(key), "ghost", busy, action);
    }

    private MenuButton menu(String id, Icon icon, String key, List<MenuItem> entries) {
        var menu = new MenuButton();
        menu.setId(id);
        menu.getStyleClass().add("tool");
        menu.setGraphic(icon.node(18));
        menu.setAccessibleText(messages.get(key));
        menu.setTooltip(Ui.tip(messages.get(key)));
        menu.getItems().setAll(entries);
        menu.setDisable(entries.isEmpty());
        menu.setMinWidth(USE_PREF_SIZE);
        return menu;
    }

    // Folders in the order of their paths, then the top and a new one.
    private List<MenuItem> targets(List<Installed> items) {
        var entries = new ArrayList<MenuItem>();
        paths(open.shelf()).forEach((id, path) -> entries.add(entry("menu-move-" + id, path,
                () -> actions.moveToFolder(items, id))));
        entries.add(entry("menu-move-", messages.get("group.none.folder"), () -> actions.moveToFolder(items, "")));
        entries.add(entry("menu-move-new", messages.get("folder.new"),
                () -> ask("folder.name", "", name -> actions.moveToNewFolder(items, name))));
        return entries;
    }

    private static Map<String, String> paths(Shelf shelf) {
        var names = new HashMap<String, Shelf.Folder>();
        shelf.folders().forEach(folder -> names.put(folder.id(), folder));
        return shelf.folders().stream()
                .map(folder -> {
                    var path = folder.name();
                    for (var up = names.get(folder.parent()); up != null; up = names.get(up.parent())) {
                        path = up.name() + " / " + path;
                    }
                    return Map.entry(folder.id(), path);
                })
                .sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (first, second) -> first,
                        LinkedHashMap::new));
    }

    private static MenuItem entry(String id, String text, Runnable action) {
        var entry = new MenuItem(text);
        entry.setId(id);
        entry.setMnemonicParsing(false);
        entry.setOnAction(event -> action.run());
        return entry;
    }

    @Override
    public Node header(Line.Header header) {
        var items = items(header.rows()).stream().filter(item -> !item.directory()).toList();
        if (items.isEmpty()) {
            return null;
        }
        var on = items.stream().allMatch(Installed::enabled);
        var toggle = new ToggleSwitch("group-toggle-" + header.group().key(),
                messages.get("group.enabled", header.group().title()), on, value -> actions.enableAll(items, value));
        toggle.setDisable(busy);
        toggle.setMinWidth(USE_PREF_SIZE);
        return toggle;
    }

    @Override
    public ContextMenu menu(List<String> keys, Line.Header header) {
        if (header != null) {
            return folder(header).map(this::folderMenu).orElse(null);
        }
        var items = items(keys);
        if (items.isEmpty()) {
            return null;
        }
        var move = new Menu(messages.get("folder.move"));
        move.getItems().setAll(targets(items));
        var tags = new Menu(messages.get("tags.title"));
        tags.getItems().setAll(tagging().menu(items, messages));
        var collect = new Menu(messages.get("collections.add"));
        collect.getItems().setAll(collecting(items));
        return new ContextMenu(move, tags, collect);
    }

    private List<MenuItem> collecting(List<Installed> items) {
        return CollectionMenu.entries(library, messages,
                id -> actions.collect(id, messages.get("collections.new_name"), items));
    }

    private TagChips.Tagging tagging() {
        return new TagChips.Tagging(library, this::twin, actions, onFirstTag, onTags);
    }

    private Optional<Shelf.Folder> folder(Line.Header header) {
        return grouping != Grouping.FOLDER ? Optional.empty() : open.shelf().folders().stream()
                .filter(folder -> grouping.key(folder.id()).equals(header.group().key()))
                .findFirst();
    }

    private ContextMenu folderMenu(Shelf.Folder folder) {
        var move = new Menu(messages.get("folder.move"));
        var paths = paths(open.shelf());
        var own = paths.get(folder.id());
        paths.forEach((id, path) -> {
            if (!path.equals(own) && !path.startsWith(own + " / ")) {
                move.getItems().add(entry("menu-folder-move-" + id, path, () -> actions.moveFolder(folder.id(), id)));
            }
        });
        move.getItems().add(entry("menu-folder-move-", messages.get("folder.top"),
                () -> actions.moveFolder(folder.id(), "")));
        return new ContextMenu(
                entry("menu-folder-settings", messages.get("folder.settings"),
                        () -> onFolderSettings.accept(folder.id())),
                entry("menu-new-sub", messages.get("folder.new_sub"),
                        () -> ask("folder.name", "", name -> actions.createFolder(folder.id(), name))),
                entry("menu-rename", messages.get("folder.rename"),
                        () -> ask("folder.name", folder.name(), name -> actions.renameFolder(folder.id(), name))),
                move,
                entry("menu-delete", messages.get("folder.delete"), () -> actions.deleteFolder(folder.id())));
    }

    @Override
    public boolean accepts(Line.Header header) {
        return grouping == Grouping.FOLDER && !busy && !folder(header).map(Shelf.Folder::dynamic).orElse(false);
    }

    @Override
    public void drop(Line.Header header, List<String> keys) {
        if (accepts(header)) {
            actions.moveToFolder(items(keys), folder(header).map(Shelf.Folder::id).orElse(""));
        }
    }

    // The placeholder shows with nothing on screen: either there is nothing, or the filter hides it all.
    static String emptyKey(boolean busy, int total) {
        if (busy) {
            return "modpacks.loading";
        }
        return total == 0 ? "modpacks.empty" : "modpacks.no_match";
    }

    void photoSite(ModRecord.Source site) {
        photoSite = site;
    }

    private Map<String, String> photos(Installed item, List<String> creators) {
        var own = item.record().map(ModRecord::ref).orElse(null);
        var twin = open.twins().get(item.file());
        var preferred = own != null && own.source() == photoSite ? own : twin;
        var other = preferred == twin ? own : twin;
        return photos(creators, preferred == null ? null : open.about().get(preferred),
                other == null ? null : open.about().get(other));
    }

    /** A photo for each creator named, from the preferred site when it has one. */
    static Map<String, String> photos(List<String> creators, Catalog.About preferred, Catalog.About other) {
        var found = new LinkedHashMap<String, String>();
        for (var creator : creators) {
            Stream.of(preferred, other)
                    .filter(Objects::nonNull)
                    .flatMap(about -> about.photos().entrySet().stream())
                    .filter(entry -> entry.getKey().equalsIgnoreCase(creator))
                    .findFirst()
                    .ifPresent(entry -> found.put(creator, entry.getValue()));
        }
        return found;
    }

    static ItemRow row(Installed item, ProjectRef twin, InstallPlan.Item update, Catalog.About known,
            Insight.Facts facts, Map<Path, String> titles, Messages messages, List<Tag> tags) {
        var record = item.record();
        var warnings = new ArrayList<String>();
        if (facts != null && item.enabled()) {
            if (!facts.missing().isEmpty()) {
                warnings.add(messages.get("warning.missing",
                        facts.missing().stream().map(Insight.Link::title).collect(Collectors.joining(", "))));
            }
            if (!facts.conflicts().isEmpty()) {
                warnings.add(messages.get("warning.conflict", facts.conflicts().stream()
                        .map(file -> titles.getOrDefault(file,
                                facts.names().getOrDefault(file, file.getFileName().toString())))
                        .collect(Collectors.joining(", "))));
            }
            if (facts.unusedLibrary()) {
                warnings.add(messages.get("warning.unused"));
            }
        }
        return new ItemRow(item.file().toString(), item.title(), item.filename(), known == null ? "" : known.iconUrl(),
                record.map(ModRecord::source).orElse(ModRecord.Source.NONE),
                Optional.ofNullable(twin).map(ProjectRef::source).orElse(ModRecord.Source.NONE),
                record.map(ModRecord::versionNumber).orElse(""),
                record.map(ModRecord::loaders).orElse(List.of()), known == null ? List.of() : known.creators(),
                item.enabled(), record.filter(ModRecord::locked).isPresent(), update != null, List.copyOf(warnings),
                known == null ? List.of() : Categories.names(known.categories()), tags, "");
    }

    @Override
    public List<Node> actions(ItemRow row) {
        var item = files.get(row.key());
        return RowActions.of(item, row.update()).stream()
                .filter(action -> action != RowAction.TOGGLE)
                .<Node>map(action -> button(item, action))
                .toList();
    }

    @Override
    public Node toggle(ItemRow row) {
        var item = files.get(row.key());
        if (!RowActions.of(item, row.update()).contains(RowAction.TOGGLE)) {
            return null;
        }
        var toggle = new ToggleSwitch("toggle-" + item.filename(), messages.get("modpacks.enabled"), item.enabled(),
                on -> actions.enable(item, on));
        toggle.setDisable(busy);
        toggle.setMinWidth(USE_PREF_SIZE);
        return toggle;
    }

    private Button button(Installed item, RowAction action) {
        var button = switch (action) {
            case PAGE -> icon("page", item, Icon.PAGE, "mod.page", () -> page(item));
            case CHANGE_VERSION -> icon("version", item, Icon.SWAP, "mod.change_version", () -> versions(item));
            case UPDATE -> icon("update", item, Icon.UP, "modpacks.update", () -> actions.update(item));
            case LOCK -> icon("lock", item, Icon.UNLOCK, "modpacks.lock", () -> actions.lock(item, true));
            case UNLOCK -> icon("unlock", item, Icon.LOCK, "modpacks.unlock", () -> actions.lock(item, false));
            case REMOVE -> icon("remove", item, Icon.TRASH, "modpacks.remove", () -> actions.remove(item));
            case TOGGLE -> throw new IllegalStateException();
        };
        if (action == RowAction.UNLOCK) {
            button.getStyleClass().add("locked");
        } else if (action == RowAction.UPDATE) {
            button.getStyleClass().add("update");
        }
        return button;
    }

    private Button icon(String prefix, Installed item, Icon icon, String key, Runnable action) {
        var button = Ui.icon(prefix + "-" + item.filename(), icon, messages.get(key), "ghost", busy, action);
        button.getStyleClass().add("row-action");
        return button;
    }

    private void page(Installed item) {
        known(item).ifPresent(record -> actions.view(record.ref(), twin(item)));
    }

    private void versions(Installed item) {
        known(item).ifPresent(record -> actions.versions(record.ref(), twin(item)));
    }

    private static Optional<ModRecord> known(Installed item) {
        return item.record().filter(record -> record.source() != ModRecord.Source.NONE);
    }

    private Optional<ProjectRef> twin(Installed item) {
        return Optional.ofNullable(open.twins().get(item.file()));
    }
}
