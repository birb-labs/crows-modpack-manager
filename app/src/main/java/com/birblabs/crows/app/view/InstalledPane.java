package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ProjectRef;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** What the instance has of one kind. The list only builds the rows on screen, so hundreds stay smooth. */
final class InstalledPane extends VBox {
    private final ModpackActions actions;
    private final ObservableList<Installed> items = FXCollections.observableArrayList();
    private final FilteredList<Installed> shown = new FilteredList<>(items);
    private final ListView<Installed> list = new ListView<>(shown);
    private Messages messages;
    private Map<Path, InstallPlan.Item> updates = Map.of();
    private Map<Path, ProjectRef> twins = Map.of();
    private boolean busy;

    InstalledPane(ModpackActions actions) {
        this.actions = actions;
        list.setId("installed-list");
        list.setCellFactory(view -> new Row());
        VBox.setVgrow(list, Priority.ALWAYS);
        getChildren().add(list);
    }

    void update(Messages messages, List<Installed> installed, Map<Path, InstallPlan.Item> updates,
            Map<Path, ProjectRef> twins, boolean busy) {
        this.messages = messages;
        this.updates = updates;
        this.twins = twins;
        this.busy = busy;
        list.setPlaceholder(Ui.label(messages.get(emptyKey(busy, installed.size())), "muted"));
        if (!items.equals(installed)) {
            items.setAll(installed);
        }
        holdFocus();
        list.refresh();
    }

    // refresh rebuilds the rows, and a focused button that leaves the scene hands focus to the navigation bar
    private void holdFocus() {
        var owner = getScene() == null ? null : getScene().getFocusOwner();
        for (var node = owner == null ? null : owner.getParent(); node != null; node = node.getParent()) {
            if (node == list) {
                list.requestFocus();
                return;
            }
        }
    }

    // The placeholder shows with nothing on screen: either there is nothing, or the filter hides it all.
    static String emptyKey(boolean busy, int total) {
        if (busy) {
            return "modpacks.loading";
        }
        return total == 0 ? "modpacks.empty" : "modpacks.no_match";
    }

    static List<ModRecord.Source> badges(Installed item, ProjectRef twin) {
        return Stream.concat(item.record().map(ModRecord::source).stream(),
                        Stream.ofNullable(twin).map(ProjectRef::source))
                .filter(source -> source != ModRecord.Source.NONE)
                .distinct()
                .sorted()
                .toList();
    }

    void filter(String text) {
        var wanted = text.strip().toLowerCase(Locale.ROOT);
        shown.setPredicate(wanted.isEmpty()
                ? null
                : item -> (item.title() + "\n" + item.filename()).toLowerCase(Locale.ROOT).contains(wanted));
    }

    private final class Row extends ListCell<Installed> {
        Row() {
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(Installed item, boolean empty) {
            super.updateItem(item, empty);
            setText(null);
            if (empty || item == null) {
                setGraphic(null);
                return;
            }
            var update = updates.get(item.file());
            var title = plain(item.title());
            var heading = new HBox(8, title);
            heading.setAlignment(Pos.CENTER_LEFT);
            heading.getChildren().addAll(Badges.of(badges(item, twins.get(item.file()))));
            var details = Stream.of(
                            item.record().map(ModRecord::versionNumber).filter(number -> !number.isBlank())
                                    .orElseGet(item::filename),
                            item.record().filter(ModRecord::locked).map(record -> messages.get("modpacks.locked"))
                                    .orElse(""),
                            update == null ? "" : messages.get("modpacks.new_version", update.version().number()))
                    .filter(part -> !part.isEmpty())
                    .collect(Collectors.joining(", "));
            var small = plain(details);
            small.getStyleClass().addAll("muted", "small");
            var text = new VBox(heading, small);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            var letter = Ui.avatar(item.title().isBlank() ? "?" : item.title(), null, 30);
            var row = new HBox(12, letter, text);
            row.setAlignment(Pos.CENTER_LEFT);
            if (!item.enabled()) {
                text.setOpacity(0.5);
                letter.setOpacity(0.5);
            }
            for (var action : RowActions.of(item, update != null)) {
                row.getChildren().add(control(item, action));
            }
            setGraphic(row);
        }

        private javafx.scene.control.ButtonBase control(Installed item, RowAction action) {
            if (action == RowAction.TOGGLE) {
                var toggle = new ToggleSwitch("toggle-" + item.filename(), messages.get("modpacks.enabled"),
                        item.enabled(), on -> actions.enable(item, on));
                toggle.setDisable(busy);
                toggle.setMinWidth(USE_PREF_SIZE);
                return toggle;
            }
            var button = switch (action) {
                case UPDATE -> small("modpacks.update", () -> actions.update(item));
                case VERSION -> small("modpacks.version",
                        () -> actions.view(item.record().orElseThrow().ref(),
                                Optional.ofNullable(twins.get(item.file()))));
                case LOCK -> small("modpacks.lock", () -> actions.lock(item, true));
                case UNLOCK -> small("modpacks.unlock", () -> actions.lock(item, false));
                case REMOVE -> small("modpacks.remove", () -> actions.remove(item));
                case TOGGLE -> throw new IllegalStateException();
            };
            if (action == RowAction.UPDATE) {
                button.getStyleClass().setAll("button", "primary", "compact");
            }
            return button;
        }

        private Button small(String key, Runnable action) {
            var button = Ui.button(null, messages.get(key), "ghost", busy, action);
            button.getStyleClass().add("compact");
            return button;
        }

        private Label plain(String text) {
            var label = new Label(text);
            label.setMinWidth(0);
            return label;
        }
    }
}
