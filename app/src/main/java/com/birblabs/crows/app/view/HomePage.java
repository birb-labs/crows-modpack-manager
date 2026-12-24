package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Channel;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

final class HomePage extends VBox {
    HomePage(ViewState state, ViewActions actions) {
        var messages = state.messages();
        var locale = state.settings().language().locale();
        var version = new HBox(Ui.label(state.running().toString(), "version"));
        version.setAlignment(Pos.CENTER_LEFT);
        version.setSpacing(10);
        if (state.running().channel() != Channel.STABLE) {
            version.getChildren().add(Ui.label(state.running().channel().id(), "tag"));
        }
        getChildren().addAll(Ui.label(messages.get("home.installed").toUpperCase(locale), "heading"), version);

        state.notice().ifPresent(notice -> {
            var box = new VBox(Ui.label(messages.get(notice.key(), notice.argument())));
            box.getStyleClass().add("notice");
            if (notice.updateButton()) {
                var update = new Button(messages.get("update.button").toUpperCase(locale));
                update.setId("update");
                update.getStyleClass().add("primary");
                update.setDisable(state.busy());
                update.setOnAction(event -> actions.download());
                box.getChildren().add(update);
            }
            getChildren().add(box);
        });
        if (state.reimport()) {
            var box = new VBox(Ui.label(messages.get("update.reimport")));
            box.getStyleClass().add("notice");
            getChildren().add(box);
        }
        if (!state.notes().isEmpty()) {
            getChildren().add(Ui.label(
                    messages.get("home.notes", state.notesVersion()).toUpperCase(locale), "heading", "notes"));
            state.notes().forEach(note -> getChildren().add(Ui.label("\u2022  " + note, "muted")));
        }
    }
}
