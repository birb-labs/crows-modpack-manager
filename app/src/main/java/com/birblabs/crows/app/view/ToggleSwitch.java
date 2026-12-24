package com.birblabs.crows.app.view;

import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

final class ToggleSwitch extends ToggleButton {
    ToggleSwitch(String id, String name, boolean on, Consumer<Boolean> onChange) {
        setId(id);
        setAccessibleText(name);
        getStyleClass().add("switch");
        setSelected(on);
        var thumb = new Region();
        thumb.getStyleClass().add("thumb");
        thumb.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        var track = new StackPane(thumb);
        track.setMinSize(38, 18);
        track.setMaxSize(38, 18);
        track.setAlignment(on ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        setGraphic(track);
        setOnAction(event -> onChange.accept(isSelected()));
    }
}
