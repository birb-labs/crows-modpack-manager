package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.UserLibrary;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Where tags are made, renamed, coloured, grouped and deleted. */
final class TagsDialog extends VBox {
    private final OrganizeActions actions;
    private final Runnable close;
    private final ColorChooser colors;
    private final VBox rows = new VBox(8);
    private final TextField name = new TextField();
    private final TextField group = new TextField();
    private final Label title = Ui.label("", "heading");
    // Kept between redraws, so what is being typed for a new tag stays where it is.
    private final HBox header = new HBox(8);
    private final HBox adding = new HBox(8);
    private final Map<String, Line> lines = new HashMap<>();
    private Messages messages;
    private List<Tag> shown;

    TagsDialog(OrganizeActions actions, Runnable close) {
        this(actions, close, new ColorWindow(ColorStore.inMemory()));
    }

    TagsDialog(OrganizeActions actions, Runnable close, ColorChooser colors) {
        this.actions = actions;
        this.close = close;
        this.colors = colors;
        getStyleClass().addAll("dialog", "tags-dialog");
        name.setId("tag-new-name");
        group.setId("tag-new-group");
        HBox.setHgrow(name, Priority.ALWAYS);
        group.setPrefWidth(130);
        name.setOnAction(event -> add());
        group.setOnAction(event -> add());
        header.setAlignment(Pos.CENTER_LEFT);
        adding.setAlignment(Pos.CENTER_LEFT);
        var scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setMaxHeight(360);
        getChildren().setAll(header, scroll, adding);
    }

    void update(Messages messages, UserLibrary library) {
        var relabel = this.messages != messages;
        this.messages = messages;
        // Drawing again would take the focus from the field being typed in.
        if (!relabel && library.tags().equals(shown)) {
            return;
        }
        shown = library.tags();
        if (relabel) {
            relabel();
            lines.clear();
            rows.getChildren().clear();
        }
        lines.keySet().retainAll(shown.stream().map(Tag::id).toList());
        place(shown.stream()
                .sorted(Comparator.comparing(Tag::group, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Tag::name, String.CASE_INSENSITIVE_ORDER))
                .map(tag -> {
                    var line = lines.computeIfAbsent(tag.id(), id -> new Line(tag));
                    line.show(tag);
                    return (Node) line.row;
                })
                .toList());
    }

    // Moving a row takes the focus from it, so while one is in use the order stays as it is.
    private void place(List<Node> wanted) {
        if (wanted.isEmpty()) {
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
            name.requestFocus();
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

    private void relabel() {
        title.setText(messages.get("tags.title"));
        name.setPromptText(messages.get("tags.new"));
        group.setPromptText(messages.get("tags.group"));
        header.getChildren().setAll(title, Ui.spacer(),
                Ui.icon("tags-close", Icon.X, messages.get("modpacks.close"), "ghost", false, close));
        adding.getChildren().setAll(name, group,
                Ui.icon("tag-add", Icon.PLUS, messages.get("tags.add"), "ghost", false, this::add));
    }

    private void add() {
        var wanted = name.getText().strip();
        if (!wanted.isEmpty()) {
            // A name already taken is refused, so it stays to be corrected.
            var taken = shown.stream().anyMatch(tag -> tag.name().equalsIgnoreCase(wanted));
            actions.saveTag(new Tag("", wanted, shown.size(), group.getText()));
            if (!taken) {
                name.clear();
            }
            name.requestFocus();
        }
    }

    /** The controls of one tag. */
    private final class Line {
        private final Button color = new Button();
        private final TextField name;
        private final TextField family;
        private final HBox row;
        private Tag tag;

        Line(Tag first) {
            tag = first;
            var id = first.id();
            color.setId("tag-color-" + id);
            color.getStyleClass().addAll("ghost", "icon-button");
            color.setGraphic(swatch(first.shade()));
            color.setAccessibleText(messages.get("tags.color"));
            color.setTooltip(Ui.tip(messages.get("tags.color")));
            color.setOnAction(event -> colors.choose(TagsDialog.this, messages, tag.shade(),
                    hex -> actions.paintTag(id, hex)));
            name = field("tag-name-" + id, first.name(), messages.get("tags.new"), () -> tag.name(),
                    value -> actions.editTag(id, value, null, null));
            HBox.setHgrow(name, Priority.ALWAYS);
            family = field("tag-group-" + id, first.group(), messages.get("tags.group"), () -> tag.group(),
                    value -> actions.editTag(id, null, null, value));
            family.setPrefWidth(130);
            var delete = Ui.confirmedIcon("tag-delete-" + id, Icon.TRASH, messages.get("tags.delete"),
                    messages.get("tags.delete"), false, () -> actions.deleteTag(id));
            row = new HBox(8, color, name, family, delete);
            row.setAlignment(Pos.CENTER_LEFT);
        }

        // A field is written over only when its value changed, so what is half typed stays.
        void show(Tag now) {
            var before = tag;
            tag = now;
            if (!now.name().equals(before.name())) {
                name.setText(now.name());
            }
            if (!now.group().equals(before.group())) {
                family.setText(now.group());
            }
            if (!now.shade().equals(before.shade())) {
                color.setGraphic(swatch(now.shade()));
            }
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
