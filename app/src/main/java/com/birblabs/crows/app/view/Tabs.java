package com.birblabs.crows.app.view;

import com.birblabs.crows.app.Drafts;
import java.util.List;
import java.util.function.Function;
import javafx.scene.Node;
import javafx.scene.layout.VBox;

/** Tabs that swap only their own content and come back to the last one after a redraw. */
final class Tabs<T extends Enum<T>> extends VBox {
    Tabs(String id, List<T> values, Drafts drafts, Function<T, String> label, Function<T, Node> content) {
        super(10);
        var selected = values.stream().filter(value -> value.name().equals(drafts.get(id))).findFirst()
                .orElse(values.getFirst());
        var shown = new VBox(content.apply(selected));
        var bar = new SegmentedControl<>(id, values, selected, label, value -> {
            drafts.set(id, value.name());
            shown.getChildren().setAll(content.apply(value));
        });
        getChildren().addAll(bar, shown);
    }
}
