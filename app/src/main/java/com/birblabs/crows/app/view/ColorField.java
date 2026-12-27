package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/** A color that may be left out, picked from the color chooser. */
final class ColorField extends HBox {
    private String color;

    ColorField(String id, String initial, Node owner, ColorChooser colors, Messages messages) {
        super(8);
        color = initial;
        setAlignment(Pos.CENTER_LEFT);
        var swatch = new Region();
        swatch.getStyleClass().add("swatch");
        swatch.setMinSize(16, 16);
        swatch.setMaxSize(16, 16);
        var picker = Ui.button(id, "", "ghost", false, () -> {});
        picker.setGraphic(swatch);
        var none = Ui.button(id + "-none", messages.get("folder.settings.no_color"), "link", false, () -> {});
        Runnable paint = () -> {
            swatch.setStyle(color.isEmpty() ? "" : "-fx-background-color: " + color + ";");
            swatch.setVisible(!color.isEmpty());
            picker.setText(color.isEmpty() ? messages.get("folder.settings.pick") : color);
            none.setVisible(!color.isEmpty());
        };
        none.setOnAction(event -> {
            color = "";
            paint.run();
        });
        picker.setOnAction(event -> colors.choose(owner, messages, color, chosen -> {
            color = chosen;
            paint.run();
        }));
        paint.run();
        getChildren().addAll(picker, none);
    }

    String color() {
        return color;
    }
}
