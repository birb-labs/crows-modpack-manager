package com.birblabs.crows.app.view;

import com.birblabs.crows.app.Drafts;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

final class Ui {
    private Ui() {
    }

    static Label label(String text, String... styles) {
        var label = new Label(text);
        label.getStyleClass().addAll(styles);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    static Region spacer() {
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        return spacer;
    }

    static Button button(String id, String text, String style, boolean busy, Runnable action) {
        var button = new Button(text);
        button.setId(id);
        button.getStyleClass().add(style);
        button.setDisable(busy);
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setOnAction(event -> action.run());
        return button;
    }

    static TextField field(String id, Drafts drafts, String prompt) {
        return bind(new TextField(), id, drafts, prompt);
    }

    static PasswordField secret(String id, Drafts drafts, String prompt) {
        return bind(new PasswordField(), id, drafts, prompt);
    }

    static VBox notice(String text, String... styles) {
        var box = new VBox(label(text));
        box.getStyleClass().add("notice");
        box.getStyleClass().addAll(styles);
        return box;
    }

    static HBox line(Node left, Node right) {
        var row = new HBox(left, spacer(), right);
        row.getStyleClass().add("row");
        row.setAlignment(Pos.CENTER_LEFT);
        row.setFillHeight(false);
        return row;
    }

    static VBox titled(String title, String hint) {
        var text = new VBox(label(title));
        if (hint != null) {
            text.getChildren().add(label(hint, "muted", "small"));
        }
        return text;
    }

    static String message(ViewState state) {
        var key = state.account().messageKey();
        return state.messages().get(state.messages().has(key) ? key : "error.server_error");
    }

    private static <T extends TextField> T bind(T field, String id, Drafts drafts, String prompt) {
        field.setId(id);
        field.setPromptText(prompt);
        field.setText(drafts.get(id));
        field.textProperty().addListener((observable, before, value) -> drafts.set(id, value));
        return field;
    }
}
