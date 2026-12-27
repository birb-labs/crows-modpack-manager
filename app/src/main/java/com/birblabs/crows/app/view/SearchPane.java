package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Planner;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ProjectVersion;
import com.birblabs.crows.modpack.SearchPager;
import com.birblabs.crows.modpack.UserLibrary;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.stream.Stream;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.MenuButton;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** What a search found. What is already installed is dimmed. */
final class SearchPane extends VBox implements ItemTable.Cells {
    private final ModpackActions actions;
    private final SearchFilterBar filters;
    private final ItemTable table;
    private final HBox pager = new HBox(6);
    private final TextField pageField = new TextField();
    private Object pagerShape;
    private int total = 1;
    private final VBox missing = new VBox(8);
    private final HBox picks = new HBox(6);
    private Map<ProjectRef, String> picked = Map.of();
    private final Map<String, Discovery.Listing> found = new HashMap<>();
    private Messages messages;
    private List<Discovery.Listing> results = List.of();
    private Map<ProjectRef, ModRecord.Source> installed = Map.of();
    private List<Installed> items = List.of();
    private UserLibrary library = UserLibrary.empty();
    private boolean busy;

    SearchPane(ModpackActions actions, Function<String, Image> images) {
        super(8);
        this.actions = actions;
        this.filters = new SearchFilterBar(actions);
        this.table = new ItemTable("search-results", false, images);
        table.withoutFilter();
        table.onOpen(key -> page(found.get(key)));
        pager.setId("search-pages");
        pager.setAlignment(Pos.CENTER);
        pageField.setId("search-page-field");
        pageField.setPrefColumnCount(4);
        pageField.setOnAction(event -> typed());
        picks.setId("search-picks");
        picks.setAlignment(Pos.CENTER_LEFT);
        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(filters, missing, table, picks, pager);
    }

    void marks(InstanceIcons pictures) {
        table.marks(pictures);
        filters.marks(pictures);
    }

    void filtersOpen(boolean open) {
        filters.open(open);
    }

    void onFiltersOpen(Consumer<Boolean> listener) {
        filters.onOpen(listener);
    }

    void onPageSize(IntConsumer listener) {
        filters.onSize(listener);
    }

    HBox tools() {
        return table.tools();
    }

    void library(UserLibrary value) {
        library = value;
    }

    void onColumns(Consumer<Set<Column>> listener) {
        table.onColumns(listener);
    }

    void update(Messages messages, Locale locale, ModpacksState.Open open, Set<Column> columns, boolean busy) {
        this.messages = messages;
        this.busy = busy;
        installed = installed(open);
        items = open.installed();
        picked = open.picked();
        picks(messages);
        filters.update(messages, open.kind(), open.search());
        missing.getChildren().setAll(open.missing().entrySet().stream()
                .map(site -> Ui.notice(notice(messages, site.getKey(), site.getValue()), "error"))
                .toList());
        missing.setVisible(!open.missing().isEmpty());
        missing.setManaged(!open.missing().isEmpty());
        // Another page or search starts at the top.
        var changed = !shown(results).equals(shown(open.results()));
        results = open.results();
        found.clear();
        var rows = results.stream().map(entry -> {
            var version = open.latest().get(entry.shown().ref());
            var row = row(entry, version, from(entry).isPresent());
            found.put(row.key(), entry);
            return row;
        }).toList();
        table.viewing(open.page() == null ? null : key(open.page().project().ref()));
        table.update(messages, rows, columns, messages.get(busy ? "modpacks.loading" : rows.isEmpty() ? "modpacks.no_results" : "modpacks.no_match"),
                this);
        if (changed) {
            table.top();
        }
        pages(open);
    }

    private void picks(Messages messages) {
        var count = picked.size();
        picks.setVisible(count > 0);
        picks.setManaged(count > 0);
        if (count == 0) {
            picks.getChildren().clear();
            return;
        }
        var key = count == 1 ? "search.install_picked.one" : "search.install_picked";
        picks.getChildren().setAll(
                Ui.button("search-install-picked", messages.get(key, count), "primary", busy, actions::installPicked),
                Ui.button("search-clear-picked", messages.get("selection.clear"), "ghost", false,
                        actions::clearPicked));
    }

    private CheckBox pick(Discovery.Listing entry) {
        var project = entry.shown();
        var box = new CheckBox();
        box.setId("pick-" + project.slug());
        box.setSelected(picked.containsKey(project.ref()));
        box.setDisable(busy || from(entry).isPresent());
        var name = messages.get("search.pick", project.title());
        box.setAccessibleText(name);
        box.setTooltip(Ui.tip(name));
        box.setOnAction(event -> actions.pick(project.ref(), project.title(), box.isSelected()));
        return box;
    }

    private void pages(ModpacksState.Open open) {
        var current = open.search().page();
        total = open.search().pages();
        pager.setVisible(total > 1);
        pager.setManaged(total > 1);
        pageField.setPromptText(messages.get("modpacks.page_field"));
        pageField.setAccessibleText(messages.get("modpacks.page_field"));
        pageField.setDisable(busy);
        // Built again only when it changes, or typing a page number would be cut short.
        var shape = List.of(messages, current, total, busy);
        if (shape.equals(pagerShape)) {
            return;
        }
        pagerShape = shape;
        var buttons = new ArrayList<Node>();
        buttons.add(step("search-first", Icon.CHEVRONS_LEFT, "modpacks.first", current == 0, 0));
        buttons.add(step("search-prev", Icon.CHEVRON_LEFT, "modpacks.previous", current == 0, current - 1));
        SearchPager.window(current, total)
                .forEach(number -> buttons.add(Ui.button("search-page-" + number, String.valueOf(number + 1),
                        number == current ? "primary" : "ghost", busy, () -> actions.resultsPage(number))));
        buttons.add(step("search-next", Icon.CHEVRON_RIGHT, "modpacks.next", current >= total - 1, current + 1));
        buttons.add(step("search-last", Icon.CHEVRONS_RIGHT, "modpacks.last", current >= total - 1, total - 1));
        buttons.add(pageField);
        pager.getChildren().setAll(buttons);
    }

    private Button step(String id, Icon icon, String key, boolean end, int number) {
        return Ui.icon(id, icon, messages.get(key), "ghost", busy || end, () -> actions.resultsPage(number));
    }

    private void typed() {
        var text = pageField.getText().strip();
        if (!text.matches("\\d{1,9}")) {
            return;
        }
        pageField.clear();
        actions.resultsPage(Math.clamp(Integer.parseInt(text), 1, total) - 1);
    }

    static ItemRow row(Discovery.Listing entry, ProjectVersion latest, boolean present) {
        var project = entry.shown();
        return new ItemRow(key(project.ref()), project.title(), project.description(), project.iconUrl(),
                project.source(), entry.other().map(ProjectRef::source).orElse(ModRecord.Source.NONE),
                latest == null ? "" : latest.number(), latest == null ? List.of() : latest.loaders(),
                project.author().isBlank() ? List.of() : List.of(project.author()), !present, false, false, List.of(), List.of(),
                List.of(), "");
    }

    static String notice(Messages messages, String site, String code) {
        var source = site.equals("curseforge") ? ModRecord.Source.CURSEFORGE : ModRecord.Source.MODRINTH;
        if (source == ModRecord.Source.CURSEFORGE && code.equals("unauthorized")) {
            return messages.get("modpacks.missing.curseforge");
        }
        return code.startsWith("curseforge_")
                ? messages.get("error." + code)
                : messages.get("modpacks.no_answer", Badges.name(source)) + " " + messages.get("error." + code);
    }

    @Override
    public List<Node> actions(ItemRow row) {
        var entry = found.get(row.key());
        var slug = entry.shown().slug();
        var view = icon("page-" + slug, Icon.PAGE, messages.get("mod.page"), busy, () -> page(entry));
        var from = from(entry);
        if (from.isPresent()) {
            var name = entry.other().isPresent()
                    ? messages.get("modpacks.installed_from", Badges.name(from.get()))
                    : messages.get("modpacks.installed_already");
            return List.of(pick(entry), view, collect(entry), icon("present-" + slug, Icon.CHECK, name, true, () -> {}));
        }
        return List.of(pick(entry), view, collect(entry), icon("install-" + slug, Icon.DOWN, messages.get("modpacks.install"), busy,
                () -> actions.install(entry.shown().ref(), null)));
    }

    private MenuButton collect(Discovery.Listing entry) {
        var project = entry.shown();
        var menu = new MenuButton();
        menu.setId("collect-" + project.slug());
        menu.getStyleClass().addAll("row-action", "icon-button");
        menu.setGraphic(Icon.COLLECT.node(18));
        menu.setAccessibleText(messages.get("collections.add"));
        menu.setTooltip(Ui.tip(messages.get("collections.add")));
        table.hold(menu);
        menu.getItems().setAll(CollectionMenu.entries(library, messages,
                id -> actions.collectProject(id, messages.get("collections.new_name"), project.ref(),
                        project.title())));
        return menu;
    }

    void imagesArrived() {
        table.refresh();
    }

    private Button icon(String id, Icon icon, String name, boolean disabled, Runnable action) {
        var button = Ui.icon(id, icon, name, "ghost", disabled, action);
        button.getStyleClass().add("row-action");
        return button;
    }

    private Optional<ModRecord.Source> from(Discovery.Listing entry) {
        return Stream.concat(Stream.of(entry.shown().ref()), entry.other().stream())
                .map(installed::get).filter(Objects::nonNull).findFirst()
                // The two sites' files may differ, leaving nothing but the name to tie them.
                .or(() -> Planner.elsewhere(entry.shown(), items)
                        .map(item -> item.record().orElseThrow().source()));
    }

    // Each project the instance has, with the site it was installed from.
    private static Map<ProjectRef, ModRecord.Source> installed(ModpacksState.Open open) {
        var found = new HashMap<ProjectRef, ModRecord.Source>();
        open.installed().forEach(item -> item.record().ifPresent(record -> {
            found.put(record.ref(), record.source());
            var twin = open.twins().get(item.file());
            if (twin != null) {
                found.put(twin, record.source());
            }
        }));
        return found;
    }

    private static String key(ProjectRef ref) {
        return ref.source() + ":" + ref.id();
    }

    private static List<ProjectRef> shown(List<Discovery.Listing> entries) {
        return entries.stream().map(entry -> entry.shown().ref()).toList();
    }

    private void page(Discovery.Listing entry) {
        if (entry != null) {
            actions.view(entry.shown().ref(), entry.other());
        }
    }
}
