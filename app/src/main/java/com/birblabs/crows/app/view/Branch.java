package com.birblabs.crows.app.view;

import java.util.ArrayList;
import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.PathElement;

/** A line's content, set in by its depth and tied to its parent and children by tree lines. */
final class Branch extends HBox {
    static final double STEP = 28;
    // The middle of the chevron that opens a group.
    private static final double TRUNK = 7.5;

    private final Line line;
    private final Path tree = new Path();

    Branch(Line line, Node content) {
        this.line = line;
        tree.getStyleClass().add("tree-line");
        tree.setManaged(false);
        var indent = new Pane(tree);
        indent.setMinWidth(line.depth() * STEP);
        indent.setPrefWidth(line.depth() * STEP);
        indent.setMaxWidth(line.depth() * STEP);
        setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(indent, content);
        HBox.setHgrow(content, Priority.ALWAYS);
    }

    /** Draws the lines over the whole height of the cell, which is taller than the content. */
    void span(double height) {
        var top = -getLayoutY();
        var middle = top + height / 2;
        // One past the cell, to cover the border between rows.
        var bottom = top + height + 1;
        var path = new ArrayList<PathElement>();
        var rails = line.rails();
        for (var level = 1; level <= rails.size(); level++) {
            var x = (level - 1) * STEP + TRUNK;
            var goesOn = rails.get(level - 1);
            if (level == rails.size()) {
                stroke(path, x, top, x, goesOn ? bottom : middle);
                stroke(path, x, middle, level * STEP - 4, middle);
            } else if (goesOn) {
                stroke(path, x, top, x, bottom);
            }
        }
        if (line.stem()) {
            var x = line.depth() * STEP + TRUNK;
            stroke(path, x, middle + 10, x, bottom);
        }
        tree.getElements().setAll(path);
    }

    private static void stroke(List<PathElement> path, double x, double y, double toX, double toY) {
        path.add(new MoveTo(x, y));
        path.add(new LineTo(toX, toY));
    }
}
