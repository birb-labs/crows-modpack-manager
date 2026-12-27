package com.birblabs.crows.app.view;

import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.TagGroup;
import com.birblabs.crows.modpack.UserLibrary;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/** Where tags and their groups are made, renamed, arranged and deleted. */
final class TagsDialog extends VBox {
    private enum Part { TAGS, GROUPS }

    private final OrganizeActions actions;
    private final Runnable close;
    private final ColorChooser colors;
    private final IconLibrary icons;
    private final UserIcons users;
    private final Supplier<Optional<Path>> chooseFile;
    private final VBox rows = new VBox(8);
    private final TextField name = new TextField();
    private final ComboBox<String> group = new ComboBox<>();
    private final TextField groupName = new TextField();
    private final Label title = Ui.label("", "heading");
    // Kept between redraws, so what is being typed stays where it is.
    private final HBox header = new HBox(8);
    private final HBox tabs = new HBox();
    private final HBox adding = new HBox(8);
    private final Map<String, TagLine> tagLines = new HashMap<>();
    private final Map<String, GroupLine> groupLines = new HashMap<>();
    private Messages messages;
    private UserLibrary shown;
    private Part part = Part.TAGS;
    // The group an icon is being picked for, when one is.
    private String picking;
    private Button addTag;
    private Button addGroup;

    TagsDialog(OrganizeActions actions, Runnable close) {
        this(actions, close, new ColorWindow(ColorStore.inMemory()), new IconLibrary(UserIcons.none()),
                UserIcons.none(), Optional::empty);
    }

    TagsDialog(OrganizeActions actions, Runnable close, ColorChooser colors, IconLibrary icons, UserIcons users,
            Supplier<Optional<Path>> chooseFile) {
        this.actions = actions;
        this.close = close;
        this.colors = colors;
        this.icons = icons;
        this.users = users;
        this.chooseFile = chooseFile;
        getStyleClass().addAll("dialog", "tags-dialog");
        name.setId("tag-new-name");
        group.setId("tag-new-group");
        group.setValue(TagGroup.GENERAL);
        groupName.setId("group-new-name");
        HBox.setHgrow(name, Priority.ALWAYS);
        HBox.setHgrow(groupName, Priority.ALWAYS);
        group.setPrefWidth(160);
        name.setOnAction(event -> addTag());
        groupName.setOnAction(event -> addGroup());
        header.setAlignment(Pos.CENTER_LEFT);
        adding.setAlignment(Pos.CENTER_LEFT);
        var scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setMaxHeight(360);
        getChildren().setAll(header, tabs, scroll, adding);
        adding.managedProperty().bind(adding.visibleProperty());
    }

    void update(Messages messages, UserLibrary library) {
        var relabel = this.messages != messages;
        this.messages = messages;
        // Drawing again would take the focus from the field being typed in.
        if (!relabel && library.tags().equals(shown.tags()) && library.groups().equals(shown.groups())) {
            return;
        }
        shown = library;
        if (relabel) {
            relabel();
        }
        draw();
    }

    /** One group was dragged onto another, taking its place. */
    void drop(String dragged, String onto) {
        var at = shown.groups().stream().map(TagGroup::id).toList().indexOf(onto);
        if (at >= 0 && !dragged.equals(onto)) {
            actions.moveGroup(dragged, at);
        }
    }

    private void relabel() {
        title.setText(messages.get("tags.title"));
        name.setPromptText(messages.get("tags.new"));
        groupName.setPromptText(messages.get("tags.group.new"));
        header.getChildren().setAll(title, Ui.spacer(),
                Ui.icon("tags-close", Icon.X, messages.get("modpacks.close"), "ghost", false, close));
        tabs.getChildren().setAll(new SegmentedControl<>("tags-tab", List.of(Part.values()), part,
                value -> messages.get("tags.tab." + value.name()), value -> {
                    part = value;
                    picking = null;
                    draw();
                }));
        addTag = Ui.icon("tag-add", Icon.PLUS, messages.get("tags.add"), "ghost", false, this::addTag);
        addGroup = Ui.icon("group-add", Icon.PLUS, messages.get("tags.group.add"), "ghost", false, this::addGroup);
        tagLines.clear();
        groupLines.clear();
        rows.getChildren().clear();
        adding.getChildren().clear();
    }

    private void draw() {
        var ids = shown.groups().stream().map(TagGroup::id).toList();
        offer(group, ids);
        if (group.getValue() == null || !ids.contains(group.getValue())) {
            group.setValue(TagGroup.GENERAL);
        }
        tagLines.keySet().retainAll(shown.tags().stream().map(Tag::id).toList());
        groupLines.keySet().retainAll(ids);
        List<Node> below = part == Part.TAGS ? List.of(name, group, addTag) : List.of(groupName, addGroup);
        if (!adding.getChildren().equals(below)) {
            adding.getChildren().setAll(below);
        }
        adding.setVisible(picking == null);
        if (part == Part.TAGS) {
            place(shown.ordered().stream()
                    .map(tag -> {
                        var line = tagLines.computeIfAbsent(tag.id(), id -> new TagLine(tag));
                        line.show(shown.tags().stream().filter(found -> found.id().equals(tag.id()))
                                .findFirst().orElse(tag));
                        return (Node) line.row;
                    })
                    .toList(), name);
        } else if (picking == null) {
            var lines = new java.util.ArrayList<Node>();
            for (var at = 0; at < shown.groups().size(); at++) {
                var found = shown.groups().get(at);
                var line = groupLines.computeIfAbsent(found.id(), id -> new GroupLine(found));
                line.show(found, at, shown.groups().size());
                lines.add(line.row);
            }
            var hint = Ui.label(messages.get("tags.groups.hint"), "muted", "small");
            hint.setId("groups-hint");
            lines.add(rows.getChildren().stream().filter(node -> "groups-hint".equals(node.getId()))
                    .findFirst().orElse(hint));
            place(lines, groupName);
        }
    }

    private void pick(String id) {
        picking = id;
        var picker = new IconPicker(icons, users, messages, chooseFile, grouped(id).icon(), key -> {
            var now = grouped(id);
            actions.saveGroup(new TagGroup(id, now.name(), now.hex(), key));
        });
        var done = Ui.button("group-icon-done", messages.get("tags.group.done"), "primary", false, () -> {
            picking = null;
            draw();
        });
        draw();
        rows.getChildren().setAll(picker, new HBox(Ui.spacer(), done));
    }

    private TagGroup grouped(String id) {
        return shown.groups().stream().filter(found -> found.id().equals(id)).findFirst()
                .orElseGet(() -> shown.groups().getLast());
    }

    private String title(TagGroup found) {
        return found.name().isEmpty() ? messages.get("tags.group.general") : found.name();
    }

    private void offer(ComboBox<String> box, List<String> ids) {
        if (!box.getItems().equals(ids)) {
            var chosen = box.getValue();
            box.getItems().setAll(ids);
            box.setValue(chosen);
        }
        // A new converter each time, as a group may have been renamed.
        box.setConverter(new StringConverter<>() {
            @Override
            public String toString(String id) {
                return id == null ? "" : title(grouped(id));
            }

            @Override
            public String fromString(String text) {
                return box.getValue();
            }
        });
    }

    // Moving a row takes the focus from it, so while one is in use the order stays as it is.
    private void place(List<Node> wanted, Node fallback) {
        if (part == Part.TAGS && shown.tags().isEmpty()) {
            rows.getChildren().setAll(Ui.label(messages.get("tags.empty"), "muted"));
            return;
        }
        var owner = getScene() == null ? null : getScene().getFocusOwner();
        if (!within(owner, rows)) {
            if (!rows.getChildren().equals(wanted)) {
                rows.getChildren().setAll(wanted);
            }
            return;
        }
        rows.getChildren().removeIf(node -> !wanted.contains(node));
        wanted.stream()
                .filter(node -> !rows.getChildren().contains(node))
                .forEach(node -> rows.getChildren().add(node));
        if (owner.getScene() == null) {
            fallback.requestFocus();
        }
    }

    private static boolean within(Node node, Node container) {
        for (var at = node; at != null; at = at.getParent()) {
            if (at == container) {
                return true;
            }
        }
        return false;
    }

    private void addTag() {
        var wanted = name.getText().strip();
        if (!wanted.isEmpty()) {
            // A name already taken is refused, so it stays to be corrected.
            var taken = shown.tags().stream().anyMatch(tag -> tag.name().equalsIgnoreCase(wanted));
            actions.saveTag(new Tag("", wanted, shown.tags().size(), group.getValue()));
            if (!taken) {
                name.clear();
            }
            name.requestFocus();
        }
    }

    private void addGroup() {
        var wanted = groupName.getText().strip();
        if (!wanted.isEmpty()) {
            var taken = shown.groups().stream().anyMatch(found -> found.name().equalsIgnoreCase(wanted));
            var color = Tag.PALETTE.get(shown.groups().size() % Tag.COLORS);
            actions.saveGroup(new TagGroup("", wanted, color, TagGroup.ICON));
            if (!taken) {
                groupName.clear();
            }
            groupName.requestFocus();
        }
    }

    /** The controls of one tag. */
    private final class TagLine {
        private final StackPane mark = new StackPane();
        private final TextField name;
        private final ComboBox<String> family = new ComboBox<>();
        private final HBox row;
        private Tag tag;

        TagLine(Tag first) {
            tag = first;
            var id = first.id();
            name = field("tag-name-" + id, first.name(), messages.get("tags.new"), () -> tag.name(),
                    value -> actions.editTag(id, value, null));
            HBox.setHgrow(name, Priority.ALWAYS);
            family.setId("tag-group-" + id);
            family.setPrefWidth(160);
            family.setAccessibleText(messages.get("tags.group"));
            family.setOnAction(event -> {
                var picked = family.getValue();
                if (picked != null && !picked.equals(tag.group())) {
                    actions.editTag(id, null, picked);
                }
            });
            var delete = Ui.confirmedIcon("tag-delete-" + id, Icon.TRASH, messages.get("tags.delete"),
                    messages.get("tags.delete"), false, () -> actions.deleteTag(id));
            row = new HBox(8, mark, name, family, delete);
            row.setAlignment(Pos.CENTER_LEFT);
        }

        // A field is written over only when its value changed, so what is half typed stays.
        void show(Tag now) {
            var before = tag;
            tag = now;
            if (!now.name().equals(before.name())) {
                name.setText(now.name());
            }
            offer(family, shown.groups().stream().map(TagGroup::id).toList());
            family.setValue(now.group());
            var found = shown.groupOf(now);
            mark.getChildren().setAll(icons.node(found.icon(), 16, found.hex()));
        }
    }

    /** The controls of one group. */
    private final class GroupLine {
        private final Button color = new Button();
        private final Button icon = new Button();
        private final TextField name;
        private final Button up;
        private final Button down;
        private final HBox row;
        private TagGroup found;

        GroupLine(TagGroup first) {
            found = first;
            var id = first.id();
            color.setId("group-color-" + id);
            color.getStyleClass().addAll("ghost", "icon-button");
            color.setAccessibleText(messages.get("tags.color"));
            color.setTooltip(Ui.tip(messages.get("tags.color")));
            color.setOnAction(event -> colors.choose(TagsDialog.this, messages, found.hex(),
                    hex -> actions.saveGroup(new TagGroup(id, found.name(), hex, found.icon()))));
            icon.setId("group-icon-" + id);
            icon.getStyleClass().addAll("ghost", "icon-button");
            icon.setAccessibleText(messages.get("tags.group.icon"));
            icon.setTooltip(Ui.tip(messages.get("tags.group.icon")));
            icon.setOnAction(event -> pick(id));
            name = field("group-name-" + id, first.name(), messages.get(id.equals(TagGroup.GENERAL)
                    ? "tags.group.general" : "tags.group"), () -> found.name(),
                    value -> actions.saveGroup(new TagGroup(id, value, found.hex(), found.icon())));
            HBox.setHgrow(name, Priority.ALWAYS);
            up = Ui.icon("group-up-" + id, Icon.CHEVRON_UP, messages.get("tags.group.up"), "ghost", false,
                    () -> move(id, -1));
            down = Ui.icon("group-down-" + id, Icon.CHEVRON_DOWN, messages.get("tags.group.down"), "ghost", false,
                    () -> move(id, 1));
            row = new HBox(8, color, icon, name, up, down);
            if (!id.equals(TagGroup.GENERAL)) {
                row.getChildren().add(Ui.confirmedIcon("group-delete-" + id, Icon.TRASH,
                        messages.get("tags.group.delete"), messages.get("tags.delete"), false,
                        () -> actions.deleteGroup(id)));
            }
            row.setAlignment(Pos.CENTER_LEFT);
            draggable(id);
        }

        private void draggable(String id) {
            row.setOnDragDetected(event -> {
                var content = new ClipboardContent();
                content.putString(id);
                row.startDragAndDrop(TransferMode.MOVE).setContent(content);
                event.consume();
            });
            row.setOnDragOver(event -> {
                if (event.getGestureSource() != row && event.getDragboard().hasString()) {
                    event.acceptTransferModes(TransferMode.MOVE);
                }
                event.consume();
            });
            row.setOnDragDropped(event -> {
                drop(event.getDragboard().getString(), id);
                event.setDropCompleted(true);
                event.consume();
            });
        }

        private void move(String id, int by) {
            actions.moveGroup(id, shown.groups().stream().map(TagGroup::id).toList().indexOf(id) + by);
        }

        void show(TagGroup now, int at, int size) {
            var before = found;
            found = now;
            if (!now.name().equals(before.name())) {
                name.setText(now.name());
            }
            color.setGraphic(swatch(now.hex()));
            icon.setGraphic(icons.node(now.icon(), 18, now.hex()));
            up.setDisable(at == 0);
            down.setDisable(at == size - 1);
        }
    }

    // What was typed is kept on Enter and on leaving the field.
    private static TextField field(String id, String value, String prompt, Supplier<String> current,
            Consumer<String> save) {
        var field = new TextField(value);
        field.setId(id);
        field.setPromptText(prompt);
        field.setAccessibleText(prompt);
        Runnable commit = () -> {
            if (!field.getText().strip().equals(current.get())) {
                save.accept(field.getText().strip());
            }
        };
        field.setOnAction(event -> commit.run());
        field.focusedProperty().addListener((observable, before, focused) -> {
            if (!focused) {
                commit.run();
            }
        });
        return field;
    }

    private static Region swatch(String color) {
        var swatch = new Region();
        swatch.getStyleClass().add("swatch");
        swatch.setStyle("-fx-background-color: " + color + ";");
        swatch.setMinSize(16, 16);
        swatch.setMaxSize(16, 16);
        return swatch;
    }
}
