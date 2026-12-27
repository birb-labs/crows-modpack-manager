package com.birblabs.crows.app.view;

import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ModrinthException;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Chooses one icon among the drawn, the pixel art and the user's own. */
final class IconPicker extends VBox {
    private enum Style { LINE, PIXEL, MINE }

    private final IconLibrary library;
    private final UserIcons users;
    private final Messages messages;
    private final Supplier<Optional<Path>> chooseFile;
    private final Consumer<String> chosen;
    private final TextField search = new TextField();
    private final VBox shelves = new VBox(8);
    private final Label error;
    private ToggleGroup group;
    private Style style;
    private String selected;

    IconPicker(IconLibrary library, UserIcons users, Messages messages, Supplier<Optional<Path>> chooseFile,
            String selected, Consumer<String> chosen) {
        super(8);
        this.library = library;
        this.users = users;
        this.messages = messages;
        this.chooseFile = chooseFile;
        this.chosen = chosen;
        this.selected = selected;
        this.style = selected.startsWith("pixel.") ? Style.PIXEL : selected.startsWith("user.") ? Style.MINE : Style.LINE;
        getStyleClass().add("icon-picker");

        search.setId("icon-search");
        search.setPromptText(messages.get("icon.search"));
        search.textProperty().addListener((observable, before, value) -> draw());
        HBox.setHgrow(search, Priority.ALWAYS);
        var styles = new SegmentedControl<>("icon-style", List.of(Style.values()), style,
                value -> messages.get("icon.style." + value.name()), value -> {
                    style = value;
                    draw();
                });
        var bar = new HBox(8, search, styles);
        bar.setAlignment(Pos.CENTER_LEFT);

        var scroll = new ScrollPane(shelves);
        scroll.setFitToWidth(true);
        scroll.setMinHeight(160);
        scroll.setPrefHeight(220);
        scroll.setMaxHeight(320);

        error = Ui.label(messages.get("error.icon_file"), "warning-text");
        error.setId("icon-error");
        error.managedProperty().bind(error.visibleProperty());
        error.setVisible(false);

        getChildren().setAll(bar, scroll, error);
        draw();
    }

    private void draw() {
        group = new ToggleGroup();
        shelves.getChildren().clear();
        if (style == Style.MINE) {
            mine();
            return;
        }
        var prefix = style == Style.PIXEL ? "pixel." : "line.";
        for (var category : IconLibrary.CATEGORIES) {
            var choices = library.entries().stream()
                    .filter(entry -> entry.category().equals(category) && entry.key().startsWith(prefix))
                    .map(IconLibrary.Entry::key)
                    .filter(this::matches)
                    .map(this::choice)
                    .toList();
            if (!choices.isEmpty()) {
                var pane = new FlowPane(6, 6);
                pane.getChildren().setAll(choices);
                shelves.getChildren().addAll(Ui.label(messages.get("icon.category." + category), "muted", "small"), pane);
            }
        }
    }

    private void mine() {
        var upload = Ui.button("icon-upload", messages.get("icon.upload"), "ghost", false, this::upload);
        var pane = new FlowPane(10, 6);
        users.keys().stream().filter(this::matches).forEach(key -> {
            var remove = Ui.icon("icon-remove-" + key, Icon.TRASH, messages.get("icon.remove"), "ghost", false,
                    () -> remove(key));
            var cell = new HBox(2, choice(key), remove);
            cell.setAlignment(Pos.CENTER_LEFT);
            pane.getChildren().add(cell);
        });
        shelves.getChildren().addAll(upload, pane);
    }

    private boolean matches(String key) {
        return plain(library.name(messages, key)).contains(plain(search.getText().strip()));
    }

    private static String plain(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private Node choice(String key) {
        var button = new ToggleButton();
        button.setId("icon-" + key);
        button.getStyleClass().add("icon-choice");
        button.setGraphic(library.node(key, 18, ""));
        button.setToggleGroup(group);
        button.setSelected(key.equals(selected));
        var name = library.name(messages, key);
        if (!name.isEmpty()) {
            button.setAccessibleText(name);
            button.setTooltip(Ui.tip(name));
        }
        button.setOnAction(event -> pick(button.isSelected() ? key : ""));
        return button;
    }

    private void pick(String key) {
        selected = key;
        chosen.accept(key);
    }

    private void upload() {
        chooseFile.get().ifPresent(file -> {
            try {
                var key = users.add(file);
                error.setVisible(false);
                pick(key);
                draw();
            } catch (ModrinthException e) {
                error.setVisible(true);
            }
        });
    }

    private void remove(String key) {
        users.remove(key);
        if (key.equals(selected)) {
            pick("");
        }
        draw();
    }
}
