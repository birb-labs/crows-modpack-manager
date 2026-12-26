package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import java.util.function.Consumer;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.stage.Modality;
import javafx.stage.Stage;

/** The color picker in a window of its own, over the one that asked. */
final class ColorWindow implements ColorChooser {
    private final ColorStore store;

    ColorWindow(ColorStore store) {
        this.store = store;
    }

    @Override
    public void choose(Node from, Messages messages, String initial, Consumer<String> apply) {
        var stage = new Stage();
        var picker = new ColorPicker(messages, initial, store, color -> {
            stage.close();
            apply.accept(color);
        }, stage::close);
        var scene = new Scene(picker);
        var owner = from.getScene();
        if (owner != null) {
            stage.initOwner(owner.getWindow());
            scene.getStylesheets().setAll(owner.getStylesheets());
        }
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle(messages.get("colors.title"));
        scene.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                stage.close();
            }
        });
        stage.setScene(scene);
        stage.setResizable(false);
        stage.show();
    }
}
