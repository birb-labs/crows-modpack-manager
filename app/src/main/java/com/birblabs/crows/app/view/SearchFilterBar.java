package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Environment;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.SearchFilters;
import com.birblabs.crows.modpack.SearchSort;
import com.birblabs.crows.modpack.SearchTag;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** What the sites are asked for, apart from the words searched. It opens and closes, to leave room for results. */
final class SearchFilterBar extends VBox {
    // Neither site takes more in one search.
    private static final int MOST_VERSIONS = 4;
    private static final double VERSION_STEP = 240;

    private final ModpackActions actions;
    private final Button toggle = new Button();
    private final VBox body = new VBox(8);
    private final ScrollPane scroll = new ScrollPane(body);
    private final HBox versionRow = new HBox(6);
    private final ScrollPane versionScroll = new ScrollPane(versionRow);
    private List<Object> revealed = List.of();
    private final Map<String, ToggleButton> choices = new HashMap<>();
    private InstanceIcons pictures = InstanceIcons.none();
    private Consumer<Boolean> onOpen = value -> {};
    private IntConsumer onSize = value -> {};
    private Messages messages;
    private ContentKind kind;
    private ModpacksState.Searching searching;
    private SearchFilters current;
    private int size;
    private boolean open;
    private Object shape;

    SearchFilterBar(ModpackActions actions) {
        super(8);
        this.actions = actions;
        getStyleClass().add("filter-bar");
        toggle.setId("search-filters-toggle");
        toggle.getStyleClass().add("ghost");
        toggle.setGraphic(Icon.FILTER.node(14));
        toggle.setOnAction(event -> {
            open(!open);
            onOpen.accept(open);
        });
        scroll.setId("search-filters");
        scroll.getStyleClass().add("filter-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setMaxHeight(380);
        scroll.setVisible(false);
        scroll.setManaged(false);
        versionScroll.getStyleClass().add("filter-scroll");
        versionScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        versionScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        versionScroll.setFitToHeight(true);
        versionScroll.setMinViewportHeight(30);
        versionScroll.addEventFilter(ScrollEvent.SCROLL, event -> {
            slide(-event.getDeltaY());
            event.consume();
        });
        HBox.setHgrow(versionScroll, Priority.ALWAYS);
        getChildren().addAll(new HBox(toggle), scroll);
    }

    void marks(InstanceIcons value) {
        pictures = value;
        shape = null;
    }

    void onOpen(Consumer<Boolean> listener) {
        onOpen = listener;
    }

    void onSize(IntConsumer listener) {
        onSize = listener;
    }

    void open(boolean value) {
        open = value;
        render();
    }

    void update(Messages messages, ContentKind kind, ModpacksState.Searching searching) {
        this.messages = messages;
        this.kind = kind;
        this.searching = searching;
        current = searching.filters();
        size = searching.size();
        render();
    }

    private void render() {
        scroll.setVisible(open);
        scroll.setManaged(open);
        if (searching == null) {
            return;
        }
        var changed = changed(current, searching.base());
        toggle.setText(changed == 0 ? messages.get("search.filters") : messages.get("search.filters.count", changed));
        // What is chosen stays offered even when the lists did not arrive.
        var versions = union(current.minecraft(), searching.versions());
        var tags = union(List.copyOf(current.tags()), searching.tags());
        var now = List.of(messages, kind, current, versions, tags, size);
        if (!open || now.equals(shape)) {
            return;
        }
        shape = now;
        var focused = choices.values().stream().filter(Node::isFocused).map(Node::getId).findFirst().orElse(null);
        choices.clear();
        var blocks = new ArrayList<Node>();
        blocks.add(new Halves(block("search.sort", sorts()), block("search.per_page", sizes())));
        blocks.add(block("search.versions", versions(versions)));
        if (kind == ContentKind.MOD) {
            blocks.add(new Halves(block("search.loaders", loaders()), block("search.environment", environments())));
        }
        blocks.add(new Halves(site(ModRecord.Source.MODRINTH, tags), site(ModRecord.Source.CURSEFORGE, tags)));
        var reset = Ui.button("search-reset", messages.get("search.reset"), "ghost", false, () -> actions.filters(null));
        blocks.add(reset);
        body.getChildren().setAll(blocks);
        if (focused != null && choices.containsKey(focused)) {
            choices.get(focused).requestFocus();
        }
    }

    private void send(SearchFilters next) {
        var differs = !next.equals(current);
        current = next;
        shape = null;
        render();
        if (differs) {
            actions.filters(next);
        }
    }

    private Node sorts() {
        var row = segmented();
        for (var sort : SearchSort.values()) {
            var icon = switch (sort) {
                case RELEVANCE -> Icon.SEARCH;
                case MODRINTH_DOWNLOADS -> Icon.MODRINTH;
                case CURSEFORGE_DOWNLOADS -> Icon.CURSEFORGE;
                case DOWNLOADS -> Icon.DOWN;
                case FOLLOWS -> Icon.STAR;
                case UPDATED -> Icon.CLOCK;
                case CREATED -> Icon.SPARKLE;
            };
            segment(row, choice("sort-" + sort.name(), "", icon.node(16), sort == current.sort(),
                    messages.get("search.sort." + sort.name()), () -> send(current.withSort(sort))));
        }
        return row;
    }

    private Node sizes() {
        var row = segmented();
        for (var value : List.of(20, 50, 100)) {
            segment(row, choice("per-page-" + value, String.valueOf(value), null, value == size, null, () -> {
                var differs = value != size;
                size = value;
                shape = null;
                render();
                if (differs) {
                    actions.pageSize(value);
                    onSize.accept(value);
                }
            }));
        }
        return row;
    }

    private Node versions(List<String> offered) {
        var chips = new ArrayList<Node>();
        chips.add(chip("version-all", messages.get("search.all_versions"), null, current.minecraft().isEmpty(),
                () -> send(current.withMinecraft(List.of()))));
        var full = current.minecraft().size() >= MOST_VERSIONS;
        for (var version : offered) {
            var on = current.minecraft().contains(version);
            var chip = chip("version-" + version, version, null, on,
                    () -> send(current.withMinecraft(List.copyOf(toggled(current.minecraft(), version, !on)))));
            chip.setDisable(full && !on);
            chips.add(chip);
        }
        versionRow.getChildren().setAll(chips);
        requestLayout();
        var left = Ui.icon("versions-left", Icon.CHEVRON_LEFT, messages.get("search.versions.earlier"), "ghost", false,
                () -> slide(-VERSION_STEP));
        var right = Ui.icon("versions-right", Icon.CHEVRON_RIGHT, messages.get("search.versions.later"), "ghost",
                false, () -> slide(VERSION_STEP));
        var row = new HBox(6, left, versionScroll, right);
        row.getStyleClass().add("version-strip");
        return row;
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        reveal();
    }

    // Brings the chosen version into sight once per choice, so that the arrows are not undone later.
    private void reveal() {
        var viewport = versionScroll.getViewportBounds().getWidth();
        if (current == null || viewport <= 0) {
            return;
        }
        var shownFor = List.<Object>of(current.minecraft(), versionRow.getChildren().size());
        if (shownFor.equals(revealed)) {
            return;
        }
        scroll.applyCss();
        scroll.layout();
        var hidden = versionRow.getWidth() - viewport;
        var chosen = versionRow.getChildren().stream()
                .filter(chip -> current.minecraft().stream().anyMatch(version -> ("version-" + version)
                        .equals(chip.getId())))
                .toList();
        revealed = shownFor;
        var from = versionScroll.getHvalue() * Math.max(0, hidden);
        var seen = chosen.stream().anyMatch(chip -> chip.getBoundsInParent().getMinX() >= from
                && chip.getBoundsInParent().getMaxX() <= from + viewport);
        if (!chosen.isEmpty() && !seen && hidden > 0) {
            var bounds = chosen.getFirst().getBoundsInParent();
            versionScroll.setHvalue(Math.clamp((bounds.getCenterX() - viewport / 2) / hidden, 0, 1));
        }
    }

    private void slide(double pixels) {
        var hidden = versionRow.getWidth() - versionScroll.getViewportBounds().getWidth();
        if (hidden > 0) {
            versionScroll.setHvalue(Math.clamp(versionScroll.getHvalue() + pixels / hidden, 0, 1));
        }
    }

    private Node loaders() {
        var row = segmented();
        for (var loader : Loader.values()) {
            var logo = pictures.loader(loader.id(), 18);
            var name = logo.getText();
            logo.setId(null);
            logo.setTooltip(null);
            logo.setMouseTransparent(true);
            var on = current.loaders().contains(loader);
            segment(row, choice("loader-" + loader.id(), "", logo, on, name,
                    () -> send(current.withLoaders(toggled(current.loaders(), loader, !on)))));
        }
        return row;
    }

    private Node environments() {
        var row = segmented();
        for (var environment : Environment.values()) {
            var icon = switch (environment) {
                case ANY -> Icon.GLOBE;
                case CLIENT -> Icon.MONITOR;
                case SERVER -> Icon.SERVER;
                case BOTH -> Icon.DEVICES;
            };
            var name = messages.get("search.environment." + environment.name());
            segment(row, choice("environment-" + environment.name(), "", icon.node(16),
                    environment == current.environment(), name,
                    () -> send(current.withEnvironment(environment))));
        }
        return row;
    }

    private Node site(ModRecord.Source source, List<SearchTag> tags) {
        var id = source.name().toLowerCase(Locale.ROOT);
        var name = Badges.name(source);
        var on = current.sites().contains(source);
        var modrinth = source == ModRecord.Source.MODRINTH;
        // Only Modrinth says where a mod runs.
        var excluded = !modrinth && kind == ContentKind.MOD && current.environment() != Environment.ANY;
        var power = new ToggleSwitch("site-toggle-" + id, messages.get("search.site", name), on,
                value -> send(current.withSites(toggled(current.sites(), source, value))));
        power.setTooltip(Ui.tip(messages.get("search.site", name)));
        power.setDisable(on && current.sites().size() == 1);
        choices.put(power.getId(), power);
        var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        var header = new HBox(6, (modrinth ? Icon.MODRINTH : Icon.CURSEFORGE).node(14), new Label(name),
                space, power);
        header.getStyleClass().add("site-header");
        var chips = new FlowPane();
        chips.getStyleClass().add("chips");
        for (var tag : tags) {
            if (modrinth ? tag.modrinth() == null : tag.curseforge() == null) {
                continue;
            }
            var chosen = current.tags().contains(tag);
            var picture = IconLibrary.builtin(CategoryIcons.key(source, tag.name()), 16);
            chips.getChildren().add(chip("category-" + id + "-" + tag.name(), tag.name(), picture, chosen,
                    () -> send(current.withTags(toggled(current.tags(), tag, !chosen)))));
        }
        chips.setDisable(!on || excluded);
        var panel = new VBox(header);
        panel.setId("site-" + id);
        panel.getStyleClass().add("filter-card");
        if (excluded) {
            var hint = Ui.label(messages.get("search.environment.hint"), "muted", "small");
            hint.setWrapText(true);
            panel.getChildren().add(hint);
        }
        panel.getChildren().add(chips);
        return panel;
    }

    private Node block(String key, Node content) {
        var block = new VBox(Ui.label(messages.get(key), "muted", "small"), content);
        block.getStyleClass().add("filter-card");
        return block;
    }

    private static HBox segmented() {
        var row = new HBox();
        row.getStyleClass().addAll("segmented", "icons", "stretched");
        return row;
    }

    private static void segment(HBox row, ToggleButton button) {
        button.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(button, Priority.ALWAYS);
        row.getChildren().add(button);
    }

    private ToggleButton chip(String id, String text, Node graphic, boolean selected, Runnable chosen) {
        var chip = choice(id, text, graphic, selected, null, chosen);
        chip.getStyleClass().add("chip");
        chip.setMinWidth(Region.USE_PREF_SIZE);
        return chip;
    }

    private ToggleButton choice(String id, String text, Node graphic, boolean selected, String name, Runnable chosen) {
        var button = new ToggleButton(text);
        button.setId(id);
        button.setMnemonicParsing(false);
        button.setGraphic(graphic);
        button.setSelected(selected);
        if (name != null) {
            button.setAccessibleText(name);
            button.setTooltip(Ui.tip(name));
        }
        button.setOnAction(event -> chosen.run());
        choices.put(id, button);
        return button;
    }

    private static int changed(SearchFilters now, SearchFilters base) {
        var count = 0;
        for (var same : new boolean[] {Set.copyOf(now.minecraft()).equals(Set.copyOf(base.minecraft())),
                now.loaders().equals(base.loaders()), now.tags().equals(base.tags()),
                now.environment() == base.environment(), now.sort() == base.sort(), now.sites().equals(base.sites())}) {
            count += same ? 0 : 1;
        }
        return count;
    }

    // The newest versions stay on top, and one the list does not know goes before them.
    private static <T> List<T> union(List<T> chosen, List<T> offered) {
        var all = new LinkedHashSet<T>(chosen);
        all.removeAll(offered);
        all.addAll(offered);
        return List.copyOf(all);
    }

    private static <T> LinkedHashSet<T> toggled(Iterable<T> chosen, T value, boolean on) {
        var next = new LinkedHashSet<T>();
        chosen.forEach(next::add);
        if (on) {
            next.add(value);
        } else {
            next.remove(value);
        }
        return next;
    }

    /** Two blocks side by side, one under the other when there is no room. */
    private static final class Halves extends FlowPane {
        private static final double NARROW = 620;
        private static final double GAP = 8;

        Halves(Node first, Node second) {
            setHgap(GAP);
            setVgap(GAP);
            getChildren().addAll(first, second);
            widthProperty().addListener((observable, before, after) -> {
                var width = after.doubleValue();
                var each = width < NARROW ? width : Math.floor((width - GAP) / 2);
                for (var child : getChildren()) {
                    ((Region) child).setPrefWidth(each);
                }
            });
        }
    }
}
