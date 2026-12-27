package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.MetaClient;
import java.util.List;
import javafx.scene.layout.Priority;
import javafx.scene.control.ListCell;
import javafx.application.Platform;
import javafx.geometry.Pos;
import java.util.stream.IntStream;
import java.util.function.Supplier;
import java.util.Optional;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.nio.file.Path;
import com.birblabs.crows.modpack.InstanceGroups;
import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.app.PrismAssets;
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

    /** A release, or with no version the heading of an update. */
    record Line(String version, String heading) {}

    /** Where the instance goes; an empty group is none. */
    record Place(String group, String subId, String label) {}

    private static final Place NOWHERE = new Place("", "", "");

    private final ModpackActions actions;
    private final Label heading = Ui.label("", "heading");
    private final TextField name = new TextField();
    private final ComboBox<Line> minecraft = new ComboBox<>();
    private final ComboBox<Place> group = new ComboBox<>();
    private final Label groupLabel = Ui.label("", "muted");
    private final Button icon = new Button();
    private final VBox chooser = new VBox();
    private final UserIcons users;
    private final Supplier<Optional<Path>> chooseFile;
    private String iconKey = "default";
    private String last;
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
        this(actions, marks, UserIcons.none(), Optional::empty);
    }

    NewInstanceDialog(ModpackActions actions, InstanceIcons marks, UserIcons users,
            Supplier<Optional<Path>> chooseFile) {
        this.users = users;
        this.chooseFile = chooseFile;
        this.marks = marks;
        this.actions = actions;
        getStyleClass().add("dialog");
        name.setId("new-name");
        name.textProperty().addListener((observable, before, value) -> enable());
        name.setOnAction(event -> {
            if (!create.isDisabled()) {
                create();
            }
        });
        minecraft.setId("new-minecraft");
        minecraft.setMaxWidth(Double.MAX_VALUE);
        minecraft.setOnAction(event -> picked());
        minecraft.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Line line, boolean empty) {
                super.updateItem(line, empty);
                var heading = !empty && line.version() == null;
                setText(empty ? null : text(line));
                setDisable(heading);
                getStyleClass().remove("version-heading");
                if (heading) {
                    getStyleClass().add("version-heading");
                }
            }
        });
        minecraft.setConverter(new StringConverter<>() {
            @Override
            public String toString(Line line) {
                return line == null ? "" : text(line);
            }

            @Override
            public Line fromString(String text) {
                return null;
            }
        });
        group.setId("new-group");
        group.setMaxWidth(Double.MAX_VALUE);
        group.setConverter(new StringConverter<>() {
            @Override
            public String toString(Place place) {
                return place == null ? "" : place.group().isEmpty() ? messages.get("groups.none") : place.label();
            }

            @Override
            public Place fromString(String text) {
                return null;
            }
        });
        icon.setId("new-icon");
        icon.getStyleClass().add("ghost");
        icon.setOnAction(event -> {
            if (chooser.isVisible()) {
                show(chooser, false);
            } else {
                openChooser();
            }
        });
        show(chooser, false);
        versions.setId("new-loader-version");
        versions.setMaxWidth(Double.MAX_VALUE);
        versions.setOnAction(event -> {
            if (versions.getValue() != null) {
                choose(version(), loader(), versions.getValue().version());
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
        create.setOnAction(event -> create());
        HBox.setHgrow(name, Priority.ALWAYS);
        var named = new HBox(8, icon, name);
        named.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(heading, named, chooser, minecraft, loaders, versions, missing, groupLabel, group,
                startLabel, start, new HBox(10, Ui.spacer(), cancel, create));
    }

    void reset() {
        name.clear();
        draft = null;
        iconKey = "default";
        group.setValue(null);
        show(chooser, false);
    }

    void update(Messages messages, Locale locale, ModpacksState.Draft next, boolean busy) {
        update(messages, locale, next, List.of(), busy);
    }

    void update(Messages messages, Locale locale, ModpacksState.Draft next, List<InstanceGroups.View> groups,
            boolean busy) {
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
        var lines = lines(next.minecraftVersions());
        if (!minecraft.getItems().equals(lines)) {
            minecraft.getItems().setAll(lines);
        }
        last = next.minecraft();
        minecraft.setValue(lines.stream()
                .filter(line -> next.minecraft().equals(line.version()))
                .findFirst().orElse(null));
        icon.setGraphic(picture(iconKey, 32));
        icon.setTooltip(Ui.tip(messages.get("modpacks.icon")));
        icon.setAccessibleText(messages.get("modpacks.icon"));
        places(groups);
        groupLabel.setText(messages.get("modpacks.group"));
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
                choice -> choose(version(), choice.loader, null));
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

    private static List<Line> lines(List<String> versions) {
        var updates = new LinkedHashMap<String, List<String>>();
        versions.forEach(version -> updates
                .computeIfAbsent(UpdateNames.of(version).orElseGet(() -> UpdateNames.family(version)),
                        heading -> new ArrayList<>())
                .add(version));
        var lines = new ArrayList<Line>();
        updates.forEach((heading, found) -> {
            lines.add(new Line(null, heading));
            found.forEach(version -> lines.add(new Line(version, heading)));
        });
        return lines;
    }

    private static String text(Line line) {
        return line.version() == null ? line.heading() : line.version();
    }

    // The arrow keys reach headings too, so the choice moves on the way it was going.
    private void picked() {
        var line = minecraft.getValue();
        if (updating || line == null) {
            return;
        }
        if (line.version() == null) {
            var items = minecraft.getItems();
            var at = items.indexOf(line);
            var from = IntStream.range(0, items.size())
                    .filter(index -> items.get(index).version() != null && items.get(index).version().equals(last))
                    .findFirst().orElse(0);
            var next = from < at || at == 0 ? at + 1 : at - 1;
            // A choice made from inside the change it answers does not take.
            Platform.runLater(() -> {
                if (line.equals(minecraft.getValue())) {
                    minecraft.getSelectionModel().select(next);
                }
            });
            return;
        }
        last = line.version();
        choose(line.version(), loader(), null);
    }

    private String version() {
        var line = minecraft.getValue();
        return line == null ? null : line.version();
    }

    private void places(List<InstanceGroups.View> groups) {
        var places = new ArrayList<Place>();
        places.add(NOWHERE);
        groups.stream().filter(view -> !view.name().isEmpty()).forEach(view -> {
            places.add(new Place(view.name(), "", view.name()));
            view.subgroups().forEach(sub -> places.add(new Place(view.name(), sub.id(),
                    view.name() + " / " + sub.name())));
        });
        var chosen = group.getValue();
        if (!group.getItems().equals(places)) {
            group.getItems().setAll(places);
        }
        group.setValue(places.stream()
                .filter(place -> chosen != null && place.group().equals(chosen.group())
                        && place.subId().equals(chosen.subId()))
                .findFirst().orElse(NOWHERE));
        show(groupLabel, places.size() > 1);
        show(group, places.size() > 1);
    }

    private Node picture(String key, double size) {
        var own = users.file(key).or(() -> Optional.ofNullable(draft.prismIcons().get(key)));
        return marks.picture(key, prismName(key), own, size);
    }

    private static String prismName(String key) {
        return PrismAssets.BUILTIN.contains(key)
                ? Character.toUpperCase(key.charAt(0)) + key.substring(1).replace('_', ' ')
                : key;
    }

    private void openChooser() {
        var keys = new ArrayList<>(PrismAssets.BUILTIN);
        draft.prismIcons().keySet().stream().filter(key -> !keys.contains(key)).forEach(keys::add);
        chooser.getChildren().setAll(new IconPicker(new IconLibrary(users), users, messages, chooseFile, iconKey,
                key -> {
                    iconKey = key.isEmpty() ? "default" : key;
                    icon.setGraphic(picture(iconKey, 32));
                    show(chooser, false);
                }, new IconPicker.Prism(keys, NewInstanceDialog::prismName, key -> picture(key, 28))));
        show(chooser, true);
    }

    private void create() {
        var place = group.getValue() == null ? NOWHERE : group.getValue();
        actions.create(name.getText(), iconKey, place.group(), place.subId());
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
