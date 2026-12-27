package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ModrinthClient;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ProjectVersion;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

final class VersionDialog extends VBox {
    private final ModpackActions actions;
    private final HBox heading = new HBox(10);
    private final ComboBox<String> minecraft = new ComboBox<>();
    private final ComboBox<Optional<Loader>> loader = new ComboBox<>();
    private final HBox filters = new HBox(10, minecraft, loader);
    private final ListView<ProjectVersion> list = new ListView<>();
    private final TextArea changelog = new TextArea();

    private Messages messages;
    private Locale locale;
    private ModpacksState.Open open;
    private ModpacksState.Chooser chooser;
    private boolean busy;
    private boolean filling;

    VersionDialog(ModpackActions actions) {
        this.actions = actions;
        getStyleClass().addAll("dialog", "versions-dialog");
        heading.setAlignment(Pos.CENTER_LEFT);
        minecraft.setId("chooser-minecraft");
        loader.setId("chooser-loader");
        minecraft.valueProperty().addListener((observable, before, value) -> narrow());
        loader.valueProperty().addListener((observable, before, value) -> narrow());
        list.setId("chooser-versions");
        list.setCellFactory(view -> new Row());
        list.getSelectionModel().selectedItemProperty()
                .addListener((observable, before, selected) -> changelog(selected));
        changelog.setId("chooser-changelog");
        changelog.setEditable(false);
        changelog.setWrapText(true);
        changelog.setPrefRowCount(5);
        VBox.setVgrow(list, Priority.ALWAYS);
        VBox.setVgrow(this, Priority.ALWAYS);
        getChildren().addAll(heading, filters, list, changelog);
    }

    void forget() {
        chooser = null;
    }

    void update(Messages messages, Locale locale, ModpacksState.Open open, boolean busy) {
        var before = chooser;
        var relabel = !locale.equals(this.locale);
        this.messages = messages;
        this.locale = locale;
        this.open = open;
        this.busy = busy;
        chooser = open.chooser();
        var fresh = before == null || !before.project().equals(chooser.project())
                && !Optional.of(before.project()).equals(chooser.other());
        heading(chooser);
        list.setPlaceholder(Ui.label(messages.get("modpacks.no_versions"), "muted"));
        if (fresh || relabel || before.versions() != chooser.versions()) {
            filters(fresh);
            changelog.clear();
            narrow();
        } else {
            list.refresh();
            changelog(list.getSelectionModel().getSelectedItem());
        }
    }

    static List<ProjectVersion> filtered(List<ProjectVersion> versions, ContentKind kind, String minecraft,
            Loader loader) {
        var wanted = kind == ContentKind.MOD && loader != null
                ? ModrinthClient.loaderIds(kind, Optional.of(loader))
                : List.<String>of();
        return versions.stream()
                .filter(version -> minecraft.isEmpty() || version.gameVersions().contains(minecraft))
                // Old files name no loader at all.
                .filter(version -> wanted.isEmpty() || version.loaders().isEmpty()
                        || version.loaders().stream().anyMatch(wanted::contains))
                .toList();
    }

    private void heading(ModpacksState.Chooser shown) {
        var title = Ui.label(messages.get("chooser.title", shown.title()), "heading");
        title.setMinWidth(0);
        HBox.setHgrow(title, Priority.ALWAYS);
        title.setMaxWidth(Double.MAX_VALUE);
        heading.getChildren().setAll(title);
        shown.other().ifPresent(other -> {
            var sides = SegmentedControl.icons("chooser-side",
                    List.of(ModRecord.Source.MODRINTH, ModRecord.Source.CURSEFORGE), shown.project().source(),
                    Badges::name, ModPage::logo,
                    value -> actions.versions(other, Optional.of(shown.project())));
            sides.setDisable(busy);
            heading.getChildren().add(sides);
        });
        heading.getChildren().add(Ui.icon("chooser-close", Icon.X, messages.get("modpacks.close"), "ghost", false,
                actions::cancel));
    }

    private void filters(boolean fresh) {
        var instance = open.instance();
        var game = fresh ? instance.minecraft() : minecraft.getValue();
        var chosen = fresh ? startingLoader() : loader.getValue();
        var games = new ArrayList<String>();
        games.add("");
        Stream.concat(Stream.of(instance.minecraft()),
                        chooser.versions().stream().flatMap(version -> version.gameVersions().stream()))
                .distinct()
                .sorted((first, second) -> Versions.compare(second, first))
                .forEach(games::add);
        filling = true;
        minecraft.setConverter(converter(value -> value.isEmpty() ? messages.get("filter.all") : value));
        loader.setConverter(converter(value -> value.map(found -> name(found.id()))
                .orElseGet(() -> messages.get("filter.all"))));
        minecraft.getItems().setAll(games);
        loader.getItems().setAll(Stream.concat(Stream.of(Optional.<Loader>empty()),
                Stream.of(Loader.values()).map(Optional::of)).toList());
        minecraft.setValue(game);
        loader.setValue(chosen);
        filling = false;
        var mods = open.kind() == ContentKind.MOD;
        loader.setVisible(mods);
        loader.setManaged(mods);
    }

    // Every loader, when none of the preferred ones has a version for this game.
    private Optional<Loader> startingLoader() {
        var instance = open.instance();
        if (instance.loader().isEmpty() || open.kind() != ContentKind.MOD) {
            return instance.loader();
        }
        return open.search().filters().preference(instance.loader().get()).stream()
                .filter(one -> !filtered(chooser.versions(), open.kind(), instance.minecraft(), one).isEmpty())
                .findFirst();
    }

    private static <T> StringConverter<T> converter(Function<T, String> label) {
        return new StringConverter<>() {
            @Override
            public String toString(T value) {
                return value == null ? "" : label.apply(value);
            }

            @Override
            public T fromString(String text) {
                throw new UnsupportedOperationException();
            }
        };
    }

    static String name(String loader) {
        return switch (loader) {
            case "neoforge" -> "NeoForge";
            default -> loader.substring(0, 1).toUpperCase(Locale.ROOT) + loader.substring(1);
        };
    }

    private void narrow() {
        if (filling || chooser == null || minecraft.getValue() == null || loader.getValue() == null) {
            return;
        }
        list.getItems().setAll(filtered(chooser.versions(), open.kind(), minecraft.getValue(),
                loader.getValue().orElse(null)));
        // Notes are on show from the start: the installed version's, or the newest one's.
        var installed = ModPage.installedVersion(open, chooser.project());
        list.getItems().stream()
                .filter(version -> version.id().equals(installed))
                .findFirst()
                .or(() -> list.getItems().stream().findFirst())
                .ifPresent(version -> {
                    list.getSelectionModel().select(version);
                    // Rows have no height before the first layout.
                    Platform.runLater(() -> list.scrollTo(version));
                });
    }

    private void changelog(ProjectVersion version) {
        if (messages == null || chooser == null) {
            return;
        }
        if (version == null) {
            changelog.clear();
            return;
        }
        var text = version.changelog();
        if (version.source() == ModRecord.Source.CURSEFORGE) {
            var fetched = chooser.changelogs().get(version.id());
            if (fetched == null) {
                changelog.setText(messages.get("modpacks.loading"));
                actions.selectVersion(version.id());
                return;
            }
            if (fetched.isEmpty()) {
                changelog.setText(messages.get("modpacks.changelog_failed"));
                return;
            }
            text = ModPage.plain(fetched.get());
        }
        changelog.setText(text.isBlank() ? messages.get("modpacks.no_changelog") : text);
    }

    private boolean fits(ProjectVersion version) {
        var instance = open.instance();
        return !filtered(List.of(version), open.kind(), instance.minecraft(), instance.loader().orElse(null))
                .isEmpty();
    }

    private final class Row extends ListCell<ProjectVersion> {
        Row() {
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(ProjectVersion version, boolean empty) {
            super.updateItem(version, empty);
            setText(null);
            if (empty || version == null) {
                setGraphic(null);
                return;
            }
            var details = new Label(Stream.of(
                            messages.has("modpacks.type." + version.type())
                                    ? messages.get("modpacks.type." + version.type())
                                    : version.type(),
                            ModPage.date(locale, version.published()),
                            version.loaders().stream().map(VersionDialog::name).collect(Collectors.joining(", ")),
                            String.join(", ", version.gameVersions()))
                    .filter(fact -> !fact.isEmpty())
                    .collect(Collectors.joining(" | ")));
            details.getStyleClass().addAll("muted", "small");
            var text = new VBox(new Label(version.number()), details);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            var row = new HBox(10, text);
            row.setAlignment(Pos.CENTER_LEFT);
            if (!fits(version)) {
                var mark = new StackPane(Icon.WARN.node(16));
                mark.getStyleClass().add("warning");
                mark.setAccessibleText(messages.get("chooser.incompatible"));
                Tooltip.install(mark, Ui.tip(messages.get("chooser.incompatible")));
                row.getChildren().add(mark);
            }
            var project = new ProjectRef(version.source(), version.projectId());
            var current = version.id().equals(ModPage.installedVersion(open, chooser.project()));
            row.getChildren().add(Ui.icon("install-version-" + version.id(), current ? Icon.CHECK : Icon.DOWN,
                    messages.get(current ? "modpacks.installed_already" : "modpacks.install"), "ghost",
                    busy || current, () -> actions.install(project, version.id())));
            setGraphic(row);
        }
    }
}
