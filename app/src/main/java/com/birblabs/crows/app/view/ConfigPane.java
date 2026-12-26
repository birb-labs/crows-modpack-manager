package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ConfigFiles;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** The settings files of an instance, edited as text. */
final class ConfigPane extends VBox {
    // The text the change started from tells whether the file was changed by someone else meanwhile.
    private record Draft(String base, String text) {}

    private static final KeyCombination SAVE = new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN);

    private final ModpackActions actions;
    private final Label heading = Ui.label("", "heading");
    private final Button save = new Button();
    private final Button discard = new Button();
    private final Button close = new Button();
    private final TextField filter = new TextField();
    private final ListView<String> files = new ListView<>();
    private final Label empty = Ui.label("", "muted");
    private final VBox notice = new VBox();
    private final TextArea text = new TextArea();
    private final Map<Path, Map<String, Draft>> drafts = new HashMap<>();

    private Messages messages;
    private Path instance;
    private ModpacksState.Editor editor;
    private boolean busy;
    private String open;
    private String base = "";
    private String broken;
    private boolean loading;

    ConfigPane(ModpackActions actions) {
        this.actions = actions;
        setSpacing(12);
        heading.setWrapText(false);
        save.setId("config-save");
        save.getStyleClass().add("primary");
        save.setOnAction(event -> save());
        discard.setId("config-discard");
        discard.getStyleClass().add("ghost");
        discard.setOnAction(event -> discard());
        close.setId("config-close");
        close.getStyleClass().addAll("ghost", "icon-button");
        close.setGraphic(Icon.X.node(18));
        close.setOnAction(event -> actions.closeSettings());
        var bar = new HBox(heading, Ui.spacer(), discard, save, close);
        bar.getStyleClass().add("bar");

        filter.setId("config-filter");
        filter.textProperty().addListener((property, old, value) -> list());
        files.setId("config-files");
        files.setPlaceholder(empty);
        files.setCellFactory(list -> new Row());
        files.getSelectionModel().selectedItemProperty().addListener((property, old, path) -> {
            if (!loading && path != null && !path.equals(open)) {
                actions.openSetting(path);
            }
        });
        VBox.setVgrow(files, Priority.ALWAYS);
        var side = new VBox(8, filter, files);
        side.setPrefWidth(300);
        side.setMinWidth(220);

        text.setId("config-text");
        text.textProperty().addListener((property, old, value) -> typed(value));
        addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (SAVE.match(event)) {
                save();
                event.consume();
            }
        });
        VBox.setVgrow(text, Priority.ALWAYS);
        var right = new VBox(8, notice, text);
        right.setMinWidth(0);
        HBox.setHgrow(right, Priority.ALWAYS);
        var body = new HBox(14, side, right);
        VBox.setVgrow(body, Priority.ALWAYS);
        getChildren().setAll(bar, body);
    }

    /** Told is set while the screen says the file was changed outside the program. */
    void update(Messages messages, Path instance, ModpacksState.Editor editor, boolean busy, boolean told) {
        if (!instance.equals(this.instance)) {
            this.instance = instance;
            open = null;
            filter.clear();
        }
        this.messages = messages;
        this.editor = editor;
        this.busy = busy;
        heading.setText(messages.get("config.title"));
        discard.setText(messages.get("config.discard"));
        close.setAccessibleText(messages.get("config.close"));
        close.setTooltip(Ui.tip(messages.get("config.close")));
        filter.setPromptText(messages.get("config.filter"));
        empty.setText(messages.get(busy ? "modpacks.loading" : "config.empty"));
        text.setPromptText(messages.get("config.choose"));
        show(editor.selected(), editor.text(), told);
        list();
        controls();
    }

    boolean edited(String path) {
        return drafts().containsKey(path);
    }

    private Map<String, Draft> drafts() {
        return drafts.computeIfAbsent(instance, key -> new HashMap<>());
    }

    // A selected file without content is gone from the disk.
    private void show(String selected, String content, boolean told) {
        var shown = content == null ? "" : content;
        if (selected != null && content == null && !drafts().containsKey(selected)) {
            selected = null;
        }
        if (selected != null) {
            var draft = drafts().get(selected);
            if (draft != null && draft.text().equals(content)) {
                drafts().remove(selected);
                broken = null;
                notice.getChildren().clear();
            } else if (draft != null) {
                base = told ? content : draft.base();
                drafts().put(selected, new Draft(base, draft.text()));
                shown = draft.text();
            }
            if (!drafts().containsKey(selected)) {
                base = shown;
            }
        }
        var changed = selected == null || !selected.equals(open);
        open = selected;
        if (changed || !text.getText().equals(shown)) {
            loading = true;
            text.setText(shown);
            loading = false;
            broken = null;
            notice.getChildren().clear();
        }
    }

    private void typed(String value) {
        if (loading || open == null) {
            return;
        }
        var was = drafts().containsKey(open);
        if (value.equals(base)) {
            drafts().remove(open);
        } else {
            drafts().put(open, new Draft(base, value));
        }
        broken = null;
        notice.getChildren().clear();
        if (was != drafts().containsKey(open)) {
            files.refresh();
        }
        controls();
    }

    private void list() {
        if (editor == null) {
            return;
        }
        var typed = filter.getText().strip().toLowerCase(Locale.ROOT);
        var found = Stream.concat(editor.files().stream(),
                        // A file deleted meanwhile is still offered while there is something typed for it.
                        drafts().keySet().stream().filter(path -> !editor.files().contains(path)).sorted())
                .filter(path -> path.toLowerCase(Locale.ROOT).contains(typed))
                .toList();
        loading = true;
        if (!files.getItems().equals(found)) {
            files.getItems().setAll(found);
        }
        // While the next file is read, the row the user moved to stays selected.
        if (!busy || files.getSelectionModel().isEmpty()) {
            if (found.contains(open)) {
                files.getSelectionModel().select(open);
            } else {
                files.getSelectionModel().clearSelection();
            }
        }
        loading = false;
        files.refresh();
    }

    private void controls() {
        var changed = open != null && edited(open);
        text.setEditable(open != null && !busy);
        save.setDisable(busy || !changed);
        discard.setDisable(busy || !changed);
        close.setDisable(busy);
        save.setText(messages.get(broken == null ? "config.save" : "config.save_anyway"));
    }

    private void save() {
        if (save.isDisabled()) {
            return;
        }
        var draft = drafts().get(open);
        var problem = ConfigFiles.problem(open, draft.text());
        if (problem.isPresent() && !draft.text().equals(broken)) {
            broken = draft.text();
            notice.getChildren().setAll(Ui.notice(messages.get("config.syntax", problem.get()), "error"));
            controls();
            return;
        }
        actions.saveSetting(open, draft.base(), draft.text());
    }

    private void discard() {
        drafts().remove(open);
        show(open, editor.text(), false);
        files.refresh();
        controls();
    }

    private final class Row extends ListCell<String> {
        private final Label path = new Label();
        private final Label mark = Ui.label("", "muted", "small");
        private final HBox line = new HBox(6, path, Ui.spacer(), mark);

        Row() {
            path.setMinWidth(0);
            // The end of a path says which file it is.
            path.setTextOverrun(OverrunStyle.LEADING_ELLIPSIS);
            mark.setMinWidth(USE_PREF_SIZE);
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(String file, boolean none) {
            super.updateItem(file, none);
            if (none || file == null) {
                setGraphic(null);
                setAccessibleText(null);
                setTooltip(null);
                return;
            }
            path.setText(file);
            mark.setText(edited(file) ? messages.get("config.edited") : "");
            setAccessibleText(edited(file) ? file + ", " + mark.getText() : file);
            setTooltip(Ui.tip(file));
            setGraphic(line);
        }
    }
}
