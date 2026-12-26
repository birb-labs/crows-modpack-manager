package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import java.util.function.Consumer;
import javafx.scene.Node;

/** Asks for a color; apply is not called when the person gives up. */
interface ColorChooser {
    void choose(Node from, Messages messages, String initial, Consumer<String> apply);
}
