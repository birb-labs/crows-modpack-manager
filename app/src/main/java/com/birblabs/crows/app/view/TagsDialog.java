package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.UserLibrary;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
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
    private final VBox rows = new VBox(8);
    private final TextField name = new TextField();
    private final TextField group = new TextField();
    private Messages messages;
    private List<Tag> shown;

    TagsDialog(OrganizeActions actions, Runnable close) {
        this.actions = actions;
        this.close = close;
        getStyleClass().addAll("dialog", "tags-dialog");
        name.setId("tag-new-name");
        group.setId("tag-new-group");
        HBox.setHgrow(name, Priority.ALWAYS);
        group.setPrefWidth(130);
        name.setOnAction(event -> add());
        group.setOnAction(event -> add());
    }

    void update(Messages messages, UserLibrary library) {
        var relabel = this.messages != messages;
        this.messages = messages;
        // Drawing again would take the focus from the field being typed in.
        if (!relabel && library.tags().equals(shown)) {
            return;
        }
        shown = library.tags();
        name.setPromptText(messages.get("tags.new"));
        group.setPromptText(messages.get("tags.group"));
        rows.getChildren().setAll(shown.stream()
                .sorted(Comparator.comparing(Tag::group, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Tag::name, String.CASE_INSENSITIVE_ORDER))
                .map(this::row)
                .toList());
        if (shown.isEmpty()) {
            rows.getChildren().setAll(Ui.label(messages.get("tags.empty"), "muted"));
        }
        var scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setMaxHeight(360);
        var header = Ui.line(Ui.label(messages.get("tags.title"), "dialog-title"),
                Ui.icon("tags-close", Icon.X, messages.get("modpacks.close"), "ghost", false, close));
        var add = new HBox(8, name, group, Ui.icon("tag-add", Icon.PLUS, messages.get("tags.add"), "ghost", false,
                this::add));
        add.setAlignment(Pos.CENTER_LEFT);
        getChildren().setAll(header, scroll, add);
    }

    private void add() {
        var wanted = name.getText().strip();
        if (!wanted.isEmpty()) {
            actions.saveTag(new Tag("", wanted, shown.size(), group.getText()));
            name.clear();
        }
    }

    private Node row(Tag tag) {
        var color = new MenuButton();
        color.setId("tag-color-" + tag.id());
        color.getStyleClass().add("tool");
        color.setGraphic(swatch(tag.color()));
        color.setAccessibleText(messages.get("tags.color"));
        color.setTooltip(Ui.tip(messages.get("tags.color")));
        for (var choice = 0; choice < Tag.COLORS; choice++) {
            var value = choice;
            var entry = new MenuItem("", swatch(choice));
            entry.setId("tag-color-" + tag.id() + "-" + choice);
            entry.setOnAction(event -> actions.saveTag(new Tag(tag.id(), tag.name(), value, tag.group())));
            color.getItems().add(entry);
        }
        var title = field("tag-name-" + tag.id(), tag.name(), messages.get("tags.new"),
                value -> actions.saveTag(new Tag(tag.id(), value, tag.color(), tag.group())));
        HBox.setHgrow(title, Priority.ALWAYS);
        var family = field("tag-group-" + tag.id(), tag.group(), messages.get("tags.group"),
                value -> actions.saveTag(new Tag(tag.id(), tag.name(), tag.color(), value)));
        family.setPrefWidth(130);
        var delete = Ui.confirmedIcon("tag-delete-" + tag.id(), Icon.TRASH, messages.get("tags.delete"),
                messages.get("tags.delete"), false, () -> actions.deleteTag(tag.id()));
        var row = new HBox(8, color, title, family, delete);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    // What was typed is kept on Enter and on leaving the field.
    private static TextField field(String id, String value, String prompt, Consumer<String> save) {
        var field = new TextField(value);
        field.setId(id);
        field.setPromptText(prompt);
        field.setAccessibleText(prompt);
        Runnable commit = () -> {
            if (!field.getText().strip().equals(value)) {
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

    private static Region swatch(int color) {
        var swatch = new Region();
        swatch.getStyleClass().addAll("swatch", "tag-" + color);
        swatch.setMinSize(16, 16);
        swatch.setMaxSize(16, 16);
        return swatch;
    }
}
