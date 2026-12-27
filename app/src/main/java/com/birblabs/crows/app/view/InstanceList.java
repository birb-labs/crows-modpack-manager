package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.InstanceGroups;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** The instances as cards, in sections by group when there are groups. */
final class InstanceList extends VBox {
    /** Where the dialogs of a section are opened; a null subgroup is a new one. */
    interface Editing {
        void group(InstanceGroups.View group);

        void subgroup(String parent, InstanceGroups.View subgroup);
    }

    private final ModpackActions actions;
    private final InstanceIcons pictures;
    private final IconLibrary icons;
    private final Editing editing;
    private final Set<String> closed = new HashSet<>();
    private final Map<String, ModpacksState.Summary> found = new LinkedHashMap<>();
    private Messages messages;
    private List<InstanceGroups.View> groups = List.of();
    private String wanted = "";
    private boolean busy;

    InstanceList(ModpackActions actions, InstanceIcons pictures, IconLibrary icons, Editing editing) {
        super(10);
        this.actions = actions;
        this.pictures = pictures;
        this.icons = icons;
        this.editing = editing;
    }

    void update(Messages messages, List<ModpacksState.Summary> summaries, List<InstanceGroups.View> groups,
            String filter, boolean busy) {
        this.messages = messages;
        this.groups = groups;
        this.busy = busy;
        wanted = filter.strip().toLowerCase(Locale.ROOT);
        found.clear();
        summaries.forEach(summary -> found.put(summary.instance().root().getFileName().toString(), summary));
        draw();
    }

    private void draw() {
        var nodes = new ArrayList<Node>();
        if (groups.stream().allMatch(group -> group.name().isEmpty())) {
            var cards = cards(List.copyOf(found.keySet()), false);
            if (!cards.getChildren().isEmpty()) {
                nodes.add(cards);
            }
        } else {
            groups.forEach(group -> {
                var section = section(group);
                if (section != null) {
                    nodes.add(section);
                }
            });
        }
        if (nodes.isEmpty()) {
            nodes.add(Ui.label(messages.get(busy ? "modpacks.loading" : "modpacks.no_instances"), "muted"));
        }
        getChildren().setAll(nodes);
    }

    // Null when a search leaves nothing to show in it.
    private Node section(InstanceGroups.View group) {
        var name = group.name();
        var within = group.subgroups().stream().map(sub -> subsection(name, sub)).filter(Objects::nonNull).toList();
        var cards = cards(group.instances(), true);
        if (!wanted.isEmpty() && within.isEmpty() && cards.getChildren().isEmpty()) {
            return null;
        }
        var title = name.isEmpty() ? messages.get("groups.none") : name;
        var count = group.instances().size()
                + group.subgroups().stream().mapToInt(sub -> sub.instances().size()).sum();
        var key = "g:" + name;
        var header = header("group-toggle-" + name, key, title, count, group);
        if (!name.isEmpty()) {
            header.getChildren().addAll(
                    action("subgroup-new-" + name, Icon.FOLDER_PLUS, "groups.new_sub",
                            () -> editing.subgroup(name, null)),
                    action("group-edit-" + name, Icon.PENCIL, "groups.edit", () -> editing.group(group)));
        }
        var section = new VBox(8, header);
        section.setId("group-" + name);
        if (open(key)) {
            if (!cards.getChildren().isEmpty()) {
                section.getChildren().add(cards);
            }
            section.getChildren().addAll(within);
        }
        return section;
    }

    private Node subsection(String parent, InstanceGroups.View sub) {
        var cards = cards(sub.instances(), true);
        if (!wanted.isEmpty() && cards.getChildren().isEmpty()) {
            return null;
        }
        var key = "s:" + sub.id();
        var header = header("subgroup-toggle-" + sub.id(), key, sub.name(), sub.instances().size(), sub);
        header.getChildren().add(action("subgroup-edit-" + sub.id(), Icon.PENCIL, "groups.edit_sub",
                () -> editing.subgroup(parent, sub)));
        var section = new VBox(8, header);
        section.setId("subgroup-" + sub.id());
        section.setPadding(new Insets(0, 0, 0, 24));
        if (open(key)) {
            section.getChildren().add(cards);
        }
        return section;
    }

    // What is searched for is shown even in a closed section.
    private boolean open(String key) {
        return !wanted.isEmpty() || !closed.contains(key);
    }

    private HBox header(String id, String key, String title, int count, InstanceGroups.View group) {
        var toggle = new ToggleButton(title + "  " + count);
        toggle.setId(id);
        toggle.setMnemonicParsing(false);
        toggle.getStyleClass().add("section-title");
        toggle.setSelected(open(key));
        var mark = new HBox(6, (open(key) ? Icon.CHEVRON_DOWN : Icon.CHEVRON_RIGHT).node(10),
                icons.node(group.icon().isEmpty() ? Icon.FOLDER.name() : group.icon(), 16, group.color()));
        mark.setAlignment(Pos.CENTER);
        toggle.setGraphic(mark);
        if (group.color().matches("#[0-9a-fA-F]{6}")) {
            toggle.setStyle("-fx-text-fill: " + group.color() + ";");
        }
        toggle.setOnAction(event -> {
            if (!closed.remove(key)) {
                closed.add(key);
            }
            draw();
        });
        var header = new HBox(4, toggle);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private Button action(String id, Icon icon, String key, Runnable chosen) {
        var button = Ui.icon(id, icon, messages.get(key), "ghost", busy, chosen);
        button.getStyleClass().add("row-action");
        return button;
    }

    private FlowPane cards(List<String> folders, boolean movable) {
        var pane = new FlowPane(14, 14);
        pane.getStyleClass().add("cards");
        for (var folder : folders) {
            var summary = found.get(folder);
            if (summary == null || !summary.instance().name().toLowerCase(Locale.ROOT).contains(wanted)) {
                continue;
            }
            var card = card(summary);
            if (!movable) {
                pane.getChildren().add(card);
                continue;
            }
            var move = move(folder, summary);
            var stack = new StackPane(card, move);
            StackPane.setAlignment(move, Pos.TOP_RIGHT);
            StackPane.setMargin(move, new Insets(4));
            pane.getChildren().add(stack);
        }
        return pane;
    }

    private Button card(ModpacksState.Summary summary) {
        var instance = summary.instance();
        var title = new Label(instance.name());
        var details = new Label(summary.mods() < 0
                ? ModpacksView.version(instance)
                : ModpacksView.version(instance) + ", " + messages.count("modpacks.mod_count", summary.mods()));
        details.getStyleClass().addAll("muted", "small");
        var text = new VBox(title, details);
        text.setMinWidth(0);
        var row = new HBox(12, pictures.node(instance, summary.icon(), 40), text);
        row.setAlignment(Pos.CENTER_LEFT);
        var card = new Button();
        card.setId("instance-" + instance.root().getFileName());
        card.setAccessibleText(instance.name());
        card.getStyleClass().add("instance-card");
        card.setGraphic(row);
        card.setPrefWidth(300);
        card.setMaxWidth(300);
        card.setDisable(busy);
        card.setOnAction(event -> actions.open(instance));
        return card;
    }

    private MenuButton move(String folder, ModpacksState.Summary summary) {
        var menu = new MenuButton();
        menu.setId("move-" + folder);
        menu.getStyleClass().addAll("row-action", "icon-button");
        menu.setGraphic(Icon.GROUP.node(14));
        menu.setAccessibleText(messages.get("groups.move"));
        menu.setTooltip(Ui.tip(messages.get("groups.move")));
        menu.setDisable(busy);
        var instance = summary.instance();
        for (var group : groups) {
            if (group.name().isEmpty()) {
                continue;
            }
            menu.getItems().add(target("to-" + group.name(), group.name(),
                    () -> actions.moveInstance(instance, group.name(), "")));
            for (var sub : group.subgroups()) {
                menu.getItems().add(target("to-sub-" + sub.id(), group.name() + " / " + sub.name(),
                        () -> actions.moveInstance(instance, group.name(), sub.id())));
            }
        }
        menu.getItems().add(target("to-", messages.get("groups.none"),
                () -> actions.moveInstance(instance, "", "")));
        return menu;
    }

    private static MenuItem target(String id, String text, Runnable chosen) {
        var item = new MenuItem(text);
        item.setId(id);
        item.setMnemonicParsing(false);
        item.setOnAction(event -> chosen.run());
        return item;
    }
}
