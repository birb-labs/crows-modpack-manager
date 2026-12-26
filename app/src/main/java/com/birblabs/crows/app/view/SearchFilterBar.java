package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Environment;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.SearchFilters;
import com.birblabs.crows.modpack.SearchSort;
import com.birblabs.crows.modpack.SearchTag;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.CustomMenuItem;
import javafx.scene.control.MenuButton;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;

/** What the sites are asked for, apart from the words searched. */
final class SearchFilterBar extends FlowPane {
    // Neither site takes more in one search.
    private static final int MOST_VERSIONS = 4;

    private final ModpackActions actions;
    private final MenuButton loaders = menu("search-loaders");
    private final MenuButton versions = menu("search-versions");
    private final MenuButton tags = menu("search-tags");
    private final MenuButton environment = menu("search-environment");
    private final MenuButton sort = menu("search-sort");
    private final Button reset = new Button();
    private final Map<Loader, CheckBox> loaderBoxes = new HashMap<>();
    private final Map<String, CheckBox> versionBoxes = new HashMap<>();
    private final Map<SearchTag, CheckBox> tagBoxes = new HashMap<>();
    private final Map<Environment, RadioMenuItem> environmentChoices = new HashMap<>();
    private final Map<SearchSort, RadioMenuItem> sortChoices = new HashMap<>();
    private Messages messages;
    private SearchFilters current;
    private Object shape;
    private boolean complete;
    private Runnable latest;

    SearchFilterBar(ModpackActions actions) {
        this.actions = actions;
        getStyleClass().add("filter-bar");
        setAlignment(Pos.CENTER_LEFT);
        reset.setId("search-reset");
        reset.getStyleClass().add("ghost");
        reset.setOnAction(event -> actions.filters(null));
        getChildren().addAll(loaders, versions, tags, environment, sort, reset);
        for (var menu : List.of(versions, tags)) {
            menu.showingProperty().addListener((observable, before, showing) -> {
                if (!showing && latest != null) {
                    latest.run();
                }
            });
        }
    }

    void update(Messages messages, ContentKind kind, ModpacksState.Searching searching) {
        latest = () -> update(messages, kind, searching);
        this.messages = messages;
        current = searching.filters();
        // What is chosen stays offered even when the lists did not arrive.
        var offeredVersions = union(current.minecraft(), searching.versions());
        var offeredTags = union(List.copyOf(current.tags()), searching.tags());
        complete = searching.complete();
        var now = List.of(messages, offeredVersions, offeredTags, complete);
        // An open menu is not rebuilt under the pointer; it is once it closes.
        if (!now.equals(shape) && !versions.isShowing() && !tags.isShowing()) {
            shape = now;
            fill(offeredVersions, offeredTags);
        }
        var mods = kind == ContentKind.MOD;
        for (var node : List.<Node>of(loaders, environment)) {
            node.setVisible(mods);
            node.setManaged(mods);
        }
        show();
    }

    // The newest versions stay on top, and one the list does not know goes before them.
    private static <T> List<T> union(List<T> chosen, List<T> offered) {
        var all = new LinkedHashSet<T>(chosen);
        all.removeAll(offered);
        all.addAll(offered);
        return List.copyOf(all);
    }

    private void fill(List<String> offeredVersions, List<SearchTag> offeredTags) {
        loaderBoxes.clear();
        loaders.getItems().setAll(Arrays.stream(Loader.values())
                .map(loader -> check("search-loader-" + loader.id(), name(loader), loaderBoxes, loader,
                        on -> current.withLoaders(toggled(current.loaders(), loader, on))))
                .toList());
        versionBoxes.clear();
        versions.getItems().setAll(offeredVersions.stream()
                .map(version -> check("search-version-" + version, version, versionBoxes, version,
                        on -> current.withMinecraft(List.copyOf(toggled(current.minecraft(), version, on)))))
                .toList());
        tagBoxes.clear();
        tags.getItems().setAll(offeredTags.stream().map(this::tag).toList());
        choices(environment, "search-environment", Environment.values(), environmentChoices,
                value -> messages.get("search.environment." + value.name()), value -> current.withEnvironment(value));
        choices(sort, "search-sort", SearchSort.values(), sortChoices,
                value -> messages.get("search.sort." + value.name()), value -> current.withSort(value));
        tip(loaders, "search.loaders");
        tip(versions, "search.versions");
        tip(tags, "search.tags.hint");
        tip(environment, "search.environment.hint");
        tip(sort, "search.sort");
        reset.setText(messages.get("search.reset"));
    }

    // A category that only one site has says which.
    private CustomMenuItem tag(SearchTag tag) {
        var item = check("search-tag-" + tag.name(), tag.name(), tagBoxes, tag,
                on -> current.withTags(toggled(current.tags(), tag, on)));
        if (complete && (tag.modrinth() == null || tag.curseforge() == null)) {
            tagBoxes.get(tag).setGraphic((tag.modrinth() != null ? Icon.MODRINTH : Icon.CURSEFORGE).node(14));
        }
        return item;
    }

    private <T> CustomMenuItem check(String id, String text, Map<T, CheckBox> boxes, T key,
            Function<Boolean, SearchFilters> changed) {
        var box = new CheckBox(text);
        box.setId(id);
        box.setMnemonicParsing(false);
        box.setOnAction(event -> send(changed.apply(box.isSelected())));
        boxes.put(key, box);
        var item = new CustomMenuItem(box);
        item.setHideOnClick(false);
        return item;
    }

    private <T extends Enum<T>> void choices(MenuButton menu, String id, T[] values, Map<T, RadioMenuItem> items,
            Function<T, String> label, Function<T, SearchFilters> changed) {
        var group = new ToggleGroup();
        items.clear();
        var made = new ArrayList<RadioMenuItem>();
        for (var value : values) {
            var item = new RadioMenuItem(label.apply(value));
            item.setId(id + "-" + value.name());
            item.setToggleGroup(group);
            item.setOnAction(event -> send(changed.apply(value)));
            items.put(value, item);
            made.add(item);
        }
        menu.getItems().setAll(made);
    }

    private void send(SearchFilters next) {
        current = next;
        show();
        actions.filters(next);
    }

    private void show() {
        loaderBoxes.forEach((loader, box) -> box.setSelected(current.loaders().contains(loader)));
        var full = current.minecraft().size() >= MOST_VERSIONS;
        versionBoxes.forEach((version, box) -> {
            var on = current.minecraft().contains(version);
            box.setSelected(on);
            box.setDisable(full && !on);
        });
        tagBoxes.forEach((tag, box) -> box.setSelected(current.tags().contains(tag)));
        environmentChoices.get(current.environment()).setSelected(true);
        sortChoices.get(current.sort()).setSelected(true);
        loaders.setText(current.loaders().isEmpty()
                ? messages.get("search.any_loader")
                : current.loaders().stream().map(SearchFilterBar::name).collect(Collectors.joining(", ")));
        versions.setText(current.minecraft().isEmpty()
                ? messages.get("search.any_version")
                : String.join(", ", current.minecraft()));
        tags.setText(switch (current.tags().size()) {
            case 0 -> messages.get("search.tags");
            case 1 -> current.tags().iterator().next().name();
            default -> messages.get("search.tags.count", current.tags().size());
        });
        tags.setDisable(tagBoxes.isEmpty());
        environment.setText(messages.get("search.environment." + current.environment().name()));
        sort.setText(messages.get("search.sort." + current.sort().name()));
        active(tags, !current.tags().isEmpty());
        active(environment, current.environment() != Environment.ANY);
        active(sort, current.sort() != SearchSort.RELEVANCE);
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

    private static String name(Loader loader) {
        return loader == Loader.NEOFORGE ? "NeoForge"
                : loader.name().charAt(0) + loader.id().substring(1);
    }

    private static MenuButton menu(String id) {
        var menu = new MenuButton();
        menu.setId(id);
        menu.getStyleClass().add("tool");
        menu.setMnemonicParsing(false);
        return menu;
    }

    private void tip(MenuButton menu, String key) {
        menu.setTooltip(Ui.tip(messages.get(key)));
    }

    private static void active(MenuButton menu, boolean on) {
        menu.getStyleClass().remove("active");
        if (on) {
            menu.getStyleClass().add("active");
        }
    }
}
