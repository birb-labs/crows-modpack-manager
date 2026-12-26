package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;

/** What can be done with several chosen rows. */
final class SelectionBar extends HBox {
    private final Label count = new Label();

    SelectionBar() {
        getStyleClass().add("bar");
        setId("selection-bar");
        setAlignment(Pos.CENTER_LEFT);
        show(false);
    }

    void update(Messages messages, int chosen, List<Node> actions, Runnable clear) {
        if (chosen < 2) {
            show(false);
            return;
        }
        count.setText(messages.get("selection.count", chosen));
        getChildren().setAll(count, Ui.spacer());
        getChildren().addAll(actions);
        getChildren().add(Ui.icon("selection-clear", Icon.X, messages.get("selection.clear"), "ghost", false, clear));
        show(true);
    }

    private void show(boolean visible) {
        setVisible(visible);
        setManaged(visible);
    }
}
