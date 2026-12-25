package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import org.junit.jupiter.api.Test;

class NodesTest {
    @Test
    void findsAnIdThatContainsADot() {
        var field = new Region();
        field.setId("profile.pronouns");
        var root = new Pane(new Region(), new Pane(field));

        assertSame(field, Nodes.find(root, "profile.pronouns"));
    }

    @Test
    void findsNothingForAnUnknownId() {
        assertNull(Nodes.find(new Pane(new Region()), "profile.bio"));
    }
}
