package com.birblabs.crows.app.view;

import javafx.scene.Node;
import javafx.scene.Parent;

public final class Nodes {
    private Nodes() {
    }

    // Node.lookup reads ids as CSS selectors, so an id containing a dot is never found
    public static Node find(Node node, String id) {
        if (id.equals(node.getId())) {
            return node;
        }
        if (node instanceof Parent parent) {
            for (var child : parent.getChildrenUnmodifiable()) {
                var found = find(child, id);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
