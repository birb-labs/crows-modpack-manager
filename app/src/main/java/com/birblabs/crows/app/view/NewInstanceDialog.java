package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.MetaClient;
import java.util.List;
import java.util.Locale;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

final class NewInstanceDialog extends VBox {
    private enum Choice {
        NONE(null), FABRIC(Loader.FABRIC), FORGE(Loader.FORGE), NEOFORGE(Loader.NEOFORGE), QUILT(Loader.QUILT);

        private final Loader loader;

        Choice(Loader loader) {
            this.loader = loader;
        }

        private static Choice of(Loader loader) {
            for (var choice : values()) {
                if (choice.loader == loader) {
                    return choice;
                }
            }
            return NONE;
        }
    }

    private final ModpackActions actions;
    private final Label heading = Ui.label("", "heading");
    private final TextField name = new TextField();
    private final ComboBox<String> minecraft = new ComboBox<>();
    private final HBox loaders = new HBox();
    private final ComboBox<MetaClient.LoaderVersion> versions = new ComboBox<>();
    private final Label missing = Ui.label("", "muted");
    private final Label startLabel = Ui.label("", "muted");
    private final ComboBox<Start> start = new ComboBox<>();
    private final Button cancel = new Button();
    private final Button create = new Button();
    private Messages messages;
    private ModpacksState.Draft draft;
    private boolean updating;
    private boolean busy;

    private final InstanceIcons marks;

    NewInstanceDialog(ModpackActions actions) {
        this(actions, InstanceIcons.none());
    }

    NewInstanceDialog(ModpackActions actions, InstanceIcons marks) {
        this.marks = marks;
        this.actions = actions;
        getStyleClass().add("dialog");
        name.setId("new-name");
        name.textProperty().addListener((observable, before, value) -> enable());
        name.setOnAction(event -> {
            if (!create.isDisabled()) {
                actions.create(name.getText());
            }
        });
        minecraft.setId("new-minecraft");
        minecraft.setMaxWidth(Double.MAX_VALUE);
        minecraft.setOnAction(event -> choose(minecraft.getValue(), loader(), null));
        versions.setId("new-loader-version");
        versions.setMaxWidth(Double.MAX_VALUE);
        versions.setOnAction(event -> {
            if (versions.getValue() != null) {
                choose(minecraft.getValue(), loader(), versions.getValue().version());
            }
        });
        versions.setConverter(new StringConverter<>() {
            @Override
            public String toString(MetaClient.LoaderVersion version) {
                if (version == null) {
                    return "";
                }
                return version.recommended()
                        ? messages.get("modpacks.recommended", version.version())
                        : version.version();
            }

            @Override
            public MetaClient.LoaderVersion fromString(String text) {
                return null;
            }
        });
        start.setId("new-start");
        start.setMaxWidth(Double.MAX_VALUE);
        start.setOnAction(event -> {
            if (!updating && start.getValue() != null) {
                actions.startWith(start.getValue());
            }
        });
        start.setConverter(new StringConverter<>() {
            @Override
            public String toString(Start value) {
                return switch (value) {
                    case null -> "";
                    case Start.None none -> messages.get("modpacks.start.none");
                    case Start.Recommended list -> messages.get("modpacks.start.recommended", list.mods());
                    case Start.Copy copy -> messages.get("modpacks.start.copy", copy.source().name(),
                            ModpacksView.version(copy.source()));
                };
            }

            @Override
            public Start fromString(String text) {
                return null;
            }
        });
        cancel.setId("new-cancel");
        cancel.getStyleClass().add("ghost");
        cancel.setOnAction(event -> actions.cancel());
        create.setId("new-create");
        create.getStyleClass().add("primary");
        create.setOnAction(event -> actions.create(name.getText()));
        getChildren().addAll(heading, name, minecraft, loaders, versions, missing, startLabel, start,
                new HBox(10, Ui.spacer(), cancel, create));
    }

    void reset() {
        name.clear();
        draft = null;
    }

    void update(Messages messages, Locale locale, ModpacksState.Draft next, boolean busy) {
        var redraw = draft == null || this.messages == null
                || !this.messages.get("modpacks.create").equals(messages.get("modpacks.create"))
                || !draft.loader().equals(next.loader());
        this.messages = messages;
        this.draft = next;
        this.busy = busy;
        updating = true;
        heading.setText(messages.get("modpacks.new_title"));
        name.setPromptText(messages.get("modpacks.name"));
        cancel.setText(messages.get("modpacks.cancel").toUpperCase(locale));
        create.setText(messages.get("modpacks.create").toUpperCase(locale));
        if (!minecraft.getItems().equals(next.minecraftVersions())) {
            minecraft.getItems().setAll(next.minecraftVersions());
        }
        minecraft.setValue(next.minecraft());
        if (redraw) {
            loaders.getChildren().setAll(loaderChoices(next.loader().orElse(null)));
        }
        if (!versions.getItems().equals(next.loaderVersions())) {
            versions.getItems().setAll(next.loaderVersions());
        }
        versions.setValue(next.loaderVersions().stream()
                .filter(version -> version.version().equals(next.loaderVersion()))
                .findFirst().orElse(null));
        show(versions, next.loader().isPresent() && !next.loaderVersions().isEmpty());
        var none = next.loader().isPresent() && next.loaderVersions().isEmpty();
        missing.setText(messages.get(busy ? "modpacks.loading" : "modpacks.no_loader_version"));
        show(missing, none);
        startLabel.setText(messages.get("modpacks.start"));
        if (redraw || !start.getItems().equals(next.starts())) {
            start.getItems().setAll(next.starts());
        }
        start.setValue(next.start());
        show(startLabel, next.starts().size() > 1);
        show(start, next.starts().size() > 1);
        enable();
        updating = false;
    }

    private Node loaderChoices(Loader chosen) {
        var control = new SegmentedControl<>("loader", List.of(Choice.values()), Choice.of(chosen),
                choice -> choice == Choice.NONE ? messages.get("modpacks.loader.NONE") : "",
                choice -> choose(minecraft.getValue(), choice.loader, null));
        for (var choice : Choice.values()) {
            if (choice.loader == null) {
                continue;
            }
            var button = (ToggleButton) control.getChildren().get(choice.ordinal());
            var name = label(choice.loader);
            button.setGraphic(marks.loader(choice.loader.name(), 18));
            button.setAccessibleText(name);
            button.setTooltip(Ui.tip(name));
        }
        return control;
    }

    private static String label(Loader loader) {
        return switch (loader) {
            case FABRIC -> "Fabric";
            case FORGE -> "Forge";
            case NEOFORGE -> "NeoForge";
            case QUILT -> "Quilt";
        };
    }

    private Loader loader() {
        return draft == null ? null : draft.loader().orElse(null);
    }

    private void choose(String version, Loader loader, String loaderVersion) {
        if (!updating && version != null) {
            actions.choose(version, loader, loaderVersion);
        }
    }

    private void enable() {
        create.setDisable(busy || draft == null || name.getText().isBlank()
                || draft.loader().isPresent() && draft.loaderVersion().isEmpty());
    }

    private static void show(javafx.scene.Node node, boolean shown) {
        node.setVisible(shown);
        node.setManaged(shown);
    }
}
