package com.birblabs.crows.app.view;

import com.birblabs.crows.app.Drafts;
import javafx.geometry.Pos;
import javafx.scene.Node;
import java.io.ByteArrayInputStream;
import java.util.Locale;
import javafx.scene.control.Button;
import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

final class Ui {
    private Ui() {
    }

    static Label label(String text, String... styles) {
        var label = new Label(text);
        label.getStyleClass().addAll(styles);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    static Region spacer() {
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        return spacer;
    }

    static Button button(String id, String text, String style, boolean busy, Runnable action) {
        var button = new Button(text);
        button.setId(id);
        button.getStyleClass().add(style);
        button.setDisable(busy);
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setOnAction(event -> action.run());
        return button;
    }

    static Button confirmed(String id, String text, String confirm, String style, boolean busy, Runnable action) {
        var button = button(id, text, style, busy, action);
        button.setOnAction(event -> {
            if (button.getText().equals(confirm)) {
                action.run();
            } else {
                button.setText(confirm);
            }
        });
        return button;
    }

    static Tooltip tip(String text) {
        var tooltip = new Tooltip(text);
        tooltip.setShowDelay(Duration.seconds(1.5));
        return tooltip;
    }

    static Button icon(String id, Icon icon, String name, String style, boolean busy, Runnable action) {
        var button = button(id, "", style, busy, action);
        button.getStyleClass().add("icon-button");
        if (icon == Icon.TRASH) {
            button.getStyleClass().add("destructive");
        }
        button.setGraphic(icon.node(18));
        button.setAccessibleText(name);
        button.setTooltip(tip(name));
        return button;
    }

    /** The first click asks, in red; the second one acts. */
    static Button confirmedIcon(String id, Icon icon, String name, String confirm, boolean busy, Runnable action) {
        var button = icon(id, icon, name, "ghost", busy, action);
        button.setOnAction(event -> {
            if (button.getStyleClass().contains("confirming")) {
                action.run();
            } else {
                button.getStyleClass().add("confirming");
                button.setGraphic(null);
                button.setText(confirm);
            }
        });
        return button;
    }

    static TextField field(String id, Drafts drafts, String prompt) {
        return bind(new TextField(), id, drafts, prompt);
    }

    static TextField field(String id, Drafts drafts, String prompt, String initial) {
        var field = field(id, drafts, prompt);
        field.setText(drafts.get(id, initial));
        return field;
    }

    static TextArea area(String id, Drafts drafts, String initial) {
        var area = new TextArea(drafts.get(id, initial));
        area.setId(id);
        area.setWrapText(true);
        area.textProperty().addListener((observable, before, value) -> drafts.set(id, value));
        return area;
    }

    static <T extends Region> T wrap(T control) {
        control.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        return control;
    }

    static Node avatar(String name, byte[] photo, int size) {
        if (photo != null) {
            var view = new ImageView(new Image(new ByteArrayInputStream(photo)));
            view.setFitWidth(size);
            view.setFitHeight(size);
            return view;
        }
        var letter = new Label(initial(name));
        letter.getStyleClass().add("avatar");
        letter.setMinSize(size, size);
        letter.setMaxSize(size, size);
        return letter;
    }

    static String initial(String name) {
        return name.codePoints().filter(Character::isLetterOrDigit).findFirst().stream()
                .mapToObj(Character::toString).map(found -> found.toUpperCase(Locale.ROOT)).findFirst().orElse("?");
    }

    static void copy(String text) {
        var content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    static PasswordField secret(String id, Drafts drafts, String prompt) {
        return bind(new PasswordField(), id, drafts, prompt);
    }

    static VBox notice(String text, String... styles) {
        var box = new VBox(label(text));
        box.getStyleClass().add("notice");
        box.getStyleClass().addAll(styles);
        return box;
    }

    static HBox line(Node left, Node right) {
        var row = new HBox(left, spacer(), right);
        row.getStyleClass().add("row");
        row.setAlignment(Pos.CENTER_LEFT);
        row.setFillHeight(false);
        return row;
    }

    static VBox titled(String title, String hint) {
        var text = new VBox(label(title));
        if (hint != null) {
            text.getChildren().add(label(hint, "muted", "small"));
        }
        return text;
    }

    static String message(ViewState state) {
        var key = state.account().messageKey();
        return state.messages().get(state.messages().has(key) ? key : "error.server_error");
    }

    private static <T extends TextField> T bind(T field, String id, Drafts drafts, String prompt) {
        field.setId(id);
        field.setPromptText(prompt);
        field.setText(drafts.get(id));
        field.textProperty().addListener((observable, before, value) -> drafts.set(id, value));
        return field;
    }
}
