package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Catalog;
import com.birblabs.crows.modpack.Categories;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ProjectRef;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import javafx.scene.Node;
import javafx.scene.control.Button;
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

    InstalledPane(ModpackActions actions, Function<String, Image> images) {
        this.actions = actions;
        this.table = new ItemTable("installed-list", true, images);
        table.onOpen(key -> actions.details(files.get(key).file()));
        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().add(table);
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
                    open.facts().get(item.file()), titles, messages);
            files.put(row.key(), item);
            rows.add(row);
        }
        var panel = open.panel();
        table.scope(List.of(open.instance().root(), open.kind()));
        table.viewing(panel == null || panel.file() == null ? null : panel.file().toString());
        table.update(messages, rows, columns, messages.get(emptyKey(busy, open.installed().size())), this);
    }

    // The placeholder shows with nothing on screen: either there is nothing, or the filter hides it all.
    static String emptyKey(boolean busy, int total) {
        if (busy) {
            return "modpacks.loading";
        }
        return total == 0 ? "modpacks.empty" : "modpacks.no_match";
    }

    static ItemRow row(Installed item, ProjectRef twin, InstallPlan.Item update, Catalog.About known,
            Insight.Facts facts, Map<Path, String> titles, Messages messages) {
        var record = item.record();
        var warnings = new ArrayList<String>();
        if (facts != null && item.enabled()) {
            if (!facts.missing().isEmpty()) {
                warnings.add(messages.get("warning.missing",
                        facts.missing().stream().map(Insight.Link::title).collect(Collectors.joining(", "))));
            }
            if (!facts.conflicts().isEmpty()) {
                warnings.add(messages.get("warning.conflict", facts.conflicts().stream()
                        .map(file -> titles.getOrDefault(file, file.getFileName().toString()))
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
                known == null ? List.of() : Categories.names(known.categories()));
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
