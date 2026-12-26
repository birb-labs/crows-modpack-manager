package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

/** Asks for one name, above the list it is about. */
final class NameBar extends HBox {
    private final TextField field = new TextField();
    private Consumer<String> done = name -> {};

    NameBar() {
        getStyleClass().add("bar");
        setId("name-bar");
        setAlignment(Pos.CENTER_LEFT);
        field.setId("name-field");
        HBox.setHgrow(field, Priority.ALWAYS);
        field.setOnAction(event -> accept());
        field.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                close();
                event.consume();
            }
        });
        close();
    }

    void ask(Messages messages, String prompt, String initial, Consumer<String> answer) {
        done = answer;
        field.setPromptText(prompt);
        field.setAccessibleText(prompt);
        field.setText(initial);
        getChildren().setAll(field,
                Ui.icon("name-ok", Icon.CHECK, messages.get("name.ok"), "ghost", false, this::accept),
                Ui.icon("name-cancel", Icon.X, messages.get("modpacks.cancel"), "ghost", false, this::close));
        setVisible(true);
        setManaged(true);
        field.requestFocus();
        field.selectAll();
    }

    void close() {
        done = name -> {};
        setVisible(false);
        setManaged(false);
    }

    private void accept() {
        var name = field.getText().strip();
        var answer = done;
        if (!name.isEmpty()) {
            close();
            answer.accept(name);
        }
    }
}
