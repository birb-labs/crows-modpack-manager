package com.birblabs.crows.app.view;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

final class SegmentedControl<T extends Enum<T>> extends HBox {
    SegmentedControl(String id, List<T> values, T selected, Function<T, String> label, Consumer<T> onSelect) {
        getStyleClass().add("segmented");
        setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        setMinWidth(Region.USE_PREF_SIZE);
        var group = new ToggleGroup();
        var current = new AtomicReference<>(selected);
        for (var value : values) {
            var button = new ToggleButton(label.apply(value));
            button.setId(id + "-" + value.name());
            button.setToggleGroup(group);
            button.setSelected(value == selected);
            button.setOnAction(event -> {
                button.setSelected(true);
                if (current.getAndSet(value) != value) {
                    onSelect.accept(value);
                }
            });
            getChildren().add(button);
        }
    }

    static <T extends Enum<T>> SegmentedControl<T> icons(String id, List<T> values, T selected, Function<T, String> name,
            Function<T, Icon> icon, Consumer<T> onSelect) {
        var control = new SegmentedControl<>(id, values, selected, value -> "", onSelect);
        control.getStyleClass().add("icons");
        for (var i = 0; i < values.size(); i++) {
            var button = (ToggleButton) control.getChildren().get(i);
            var text = name.apply(values.get(i));
            button.setGraphic(icon.apply(values.get(i)).node(16));
            button.setAccessibleText(text);
            button.setTooltip(Ui.tip(text));
        }
        return control;
    }
}
