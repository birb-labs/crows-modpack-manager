package com.birblabs.crows.app.view;

import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Messages;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Optional;
import java.util.function.Supplier;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** The name, icon and color of one instance group or subgroup. Nothing changes before saving. */
final class GroupDialog extends VBox {
    interface Save {
        void save(String name, String color, String icon);
    }

    private final Runnable close;
    private final ColorChooser colors;
    private final IconLibrary library;
    private final UserIcons users;
    private final Supplier<Optional<Path>> chooseFile;
    private String icon;
    private TextField name;

    GroupDialog(Runnable close, ColorChooser colors, IconLibrary library, UserIcons users,
            Supplier<Optional<Path>> chooseFile) {
        this.close = close;
        this.colors = colors;
        this.library = library;
        this.users = users;
        this.chooseFile = chooseFile;
        getStyleClass().addAll("dialog", "folder-dialog");
    }

    /** A null delete is for one that does not exist yet; taken names cannot be saved over. */
    void show(Messages messages, String title, String initialName, String initialColor, String initialIcon,
            Collection<String> taken, Save save, Runnable delete) {
        name = new TextField(initialName);
        name.setId("group-dialog-name");
        icon = initialIcon;
        var icons = new IconPicker(library, users, messages, chooseFile, icon, key -> icon = key);
        var color = new ColorField("group-dialog-color", initialColor, this, colors, messages);
        var hint = Ui.label(messages.get("groups.prism_hint"), "muted", "small");
        hint.setWrapText(true);
        var clash = Ui.label(messages.get("error.group_name"), "muted", "small");
        clash.setWrapText(true);
        clash.managedProperty().bind(clash.visibleProperty());
        clash.setVisible(false);
        var fields = new VBox(12, Ui.label(messages.get("folder.settings.name"), "muted"), name, clash,
                Ui.label(messages.get("folder.settings.icon"), "muted"), icons,
                Ui.label(messages.get("folder.settings.color"), "muted"), color, hint);
        var accept = Ui.button("group-dialog-save", messages.get("folder.settings.save"), "primary",
                initialName.isBlank(), () -> {
                    save.save(name.getText().strip(), color.color(), icon);
                    close.run();
                });
        name.textProperty().addListener((observable, before, text) -> {
            var wanted = text.strip();
            clash.setVisible(!wanted.equals(initialName) && taken.stream()
                    .anyMatch(other -> !other.equals(initialName) && other.equalsIgnoreCase(wanted)));
            accept.setDisable(wanted.isEmpty() || clash.isVisible());
        });
        var buttons = new HBox(8);
        if (delete != null) {
            buttons.getChildren().add(Ui.confirmed("group-dialog-delete", messages.get("groups.delete"),
                    messages.get("groups.delete_confirm"), "danger", false, () -> {
                        delete.run();
                        close.run();
                    }));
        }
        buttons.getChildren().addAll(Ui.spacer(),
                Ui.button("group-dialog-cancel", messages.get("folder.settings.cancel"), "ghost", false, close), accept);
        var scroll = new ScrollPane(fields);
        scroll.setFitToWidth(true);
        scroll.setMinHeight(200);
        VBox.setVgrow(scroll, Priority.SOMETIMES);
        getChildren().setAll(Ui.label(title, "heading"), scroll, buttons);
    }

    TextField field() {
        return name;
    }
}
