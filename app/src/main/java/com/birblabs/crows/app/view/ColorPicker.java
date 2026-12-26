package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

/** A color picked on a harmony wheel, typed, or taken from those kept. */
final class ColorPicker extends HBox {
    private static final int WHEEL = 340;
    private static final double RADIUS = WHEEL / 2.0;
    private static final int DISC = 178;
    private static final double HANDLES = (RADIUS + DISC / 2.0) / 2;
    private static final int DISC_HANDLE = -1;
    private static final String[] MODELS = {"RGB", "HSL", "HSV", "CMYK"};
    private static final String[][] CHANNELS = {
        {"red", "green", "blue"}, {"hue", "saturation", "lightness"}, {"hue", "saturation", "value"},
        {"cyan", "magenta", "yellow", "black"}
    };
    private static Image wheel;

    private final Messages messages;
    private final ColorStore store;
    private ColorScheme scheme;
    // Which of the palette is the color that will be applied.
    private int chosen;
    private int step;
    private String model = "RGB";
    private int dragging = DISC_HANDLE;

    private final ToggleGroup modes = new ToggleGroup();
    private final Label modeName = Ui.label("", "heading");
    private final CheckBox complement = new CheckBox();
    private final ComboBox<Integer> freeCount = new ComboBox<>(FXCollections.observableArrayList(1, 2, 3));
    private final Label shiftHint = Ui.label("", "muted");
    private final VBox fine = new VBox(5);
    private final TextField hex = new TextField();
    private final Label[] channelNames = new Label[4];
    private final TextField[] channels = new TextField[4];
    private final ImageView disc = new ImageView();
    private final Group handles = new Group();
    private final TextField dist = new TextField();
    private final VBox distBox;
    private final TextField hue = new TextField();
    private final GridPane saved = new GridPane();
    private final GridPane recent = new GridPane();
    private final HBox palette = new HBox();
    private double discHue = -1;

    ColorPicker(Messages messages, String initial, ColorStore store, Consumer<String> apply, Runnable cancel) {
        this.messages = messages;
        this.store = store;
        this.scheme = ColorScheme.of(ColorMath.parse(initial).orElse(0xA33643));
        getStyleClass().add("color-picker-pane");

        var modeRow = new HBox(6);
        for (var mode : ColorScheme.Mode.values()) {
            var button = new ToggleButton();
            button.setId("color-mode-" + mode.name());
            button.getStyleClass().add("color-mode");
            button.setGraphic(dial(mode));
            button.setUserData(mode);
            button.setToggleGroup(modes);
            var name = messages.get("colors.mode." + mode.name());
            button.setAccessibleText(name);
            button.setTooltip(Ui.tip(name));
            button.setOnAction(event -> change(scheme.mode(mode)));
            modeRow.getChildren().add(button);
        }
        complement.setId("color-complement");
        complement.setText(messages.get("colors.complement"));
        complement.setOnAction(event -> change(scheme.complement(complement.isSelected())));
        freeCount.setId("color-free-count");
        freeCount.setOnAction(event -> {
            if (freeCount.getValue() != scheme.count()) {
                change(scheme.count(freeCount.getValue()));
            }
        });
        shiftHint.setText(messages.get("colors.shift_hint"));
        var modeText = new VBox(4, modeName, complement, new HBox(8, freeCount), shiftHint);
        modeText.setAlignment(Pos.TOP_RIGHT);
        ((HBox) modeText.getChildren().get(2)).setAlignment(Pos.TOP_RIGHT);
        for (var node : List.of(complement, shiftHint, freeCount.getParent())) {
            node.managedProperty().bind(node.visibleProperty());
        }
        var head = new HBox(8, new VBox(6, Ui.label(messages.get("colors.mode"), "muted"), modeRow), Ui.spacer(),
                modeText);
        head.setMinHeight(96);

        var copy = Ui.button("color-copy", messages.get("colors.copy"), "ghost", false, this::copy);
        copy.setMaxWidth(Double.MAX_VALUE);
        hex.setId("color-hex");
        hex.setOnAction(event -> typed(hex, ColorMath.parse(hex.getText()).orElse(-1)));
        onLeave(hex);
        fine.getStyleClass().add("color-fine");
        fine.getChildren().addAll(Ui.label("HEX:", "muted"), hex, tabs());
        for (var i = 0; i < channels.length; i++) {
            channelNames[i] = Ui.label("", "muted");
            channels[i] = new TextField();
            channels[i].setId("color-field-" + i);
            var field = channels[i];
            field.setOnAction(event -> channel(field));
            onLeave(field);
            channelNames[i].managedProperty().bind(channelNames[i].visibleProperty());
            field.managedProperty().bind(field.visibleProperty());
            fine.getChildren().addAll(channelNames[i], field);
        }
        var gap = new Region();
        VBox.setVgrow(gap, Priority.ALWAYS);
        fine.getChildren().addAll(gap, copy);
        fine.managedProperty().bind(fine.visibleProperty());

        dist.setId("color-dist");
        // Leaving a field as it was must not apply its rounded figure.
        dist.setOnAction(event -> number(dist)
                .filter(value -> Math.round(value) != Math.round(scheme.dist()))
                .ifPresentOrElse(value -> change(scheme.dist(value)), this::show));
        onLeave(dist);
        hue.setId("color-hue");
        hue.setOnAction(event -> number(hue)
                .filter(value -> Math.round(value) != Math.round(scheme.angles().getFirst()) % 360)
                .ifPresentOrElse(value -> change(scheme.turnedTo(value)), this::show));
        onLeave(hue);
        distBox = new VBox(3, Ui.label(messages.get("colors.dist"), "muted"), dist);
        distBox.managedProperty().bind(distBox.visibleProperty());
        var opposite = Ui.button("color-opposite", messages.get("colors.opposite"), "ghost", false,
                () -> change(scheme.turnedTo(scheme.angles().getFirst() + 180)));
        var fineTune = Ui.button("color-fine", messages.get("colors.fine"), "link", false,
                () -> fine.setVisible(!fine.isVisible()));
        var below = new Region();
        VBox.setVgrow(below, Priority.ALWAYS);
        var side = new VBox(8, distBox, new VBox(3, Ui.label(messages.get("colors.hue"), "muted"), hue), opposite,
                below, fineTune);
        side.getStyleClass().add("color-side");

        var editor = new VBox(8, head, new HBox(10, fine, wheel(), side));
        editor.getStyleClass().add("color-editor");

        var save = Ui.icon("color-save", Icon.PLUS, messages.get("colors.save"), "ghost", false, () -> {
            store.save(ColorMath.hex(current()));
            show();
        });
        var savedHead = new HBox(8, Ui.label(messages.get("colors.saved"), "muted"), Ui.spacer(), save);
        savedHead.setAlignment(Pos.CENTER_LEFT);
        for (var grid : List.of(saved, recent)) {
            grid.setHgap(5);
            grid.setVgap(5);
            grid.setMinSize(8 * 44 + 7 * 5, 2 * 44 + 5);
        }
        var cancelButton = Ui.button("color-cancel", messages.get("colors.cancel"), "ghost", false, cancel);
        var applyButton = Ui.button("color-apply", messages.get("colors.apply"), "primary", false, () -> {
            var color = ColorMath.hex(current());
            store.used(color);
            apply.accept(color);
        });
        for (var button : List.of(cancelButton, applyButton)) {
            button.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(button, Priority.ALWAYS);
        }
        var end = new Region();
        VBox.setVgrow(end, Priority.ALWAYS);
        var preview = new VBox(8, savedHead, saved, Ui.label(messages.get("colors.recent"), "muted"), recent, end,
                Ui.label(messages.get("colors.palette"), "muted"), palette, new HBox(10, cancelButton, applyButton));
        preview.getStyleClass().add("color-preview");

        getChildren().addAll(editor, preview);
        show();
    }

    private int current() {
        return scheme.color(scheme.angles().get(chosen), step);
    }

    private void change(ColorScheme next) {
        scheme = next;
        if (chosen >= scheme.angles().size()) {
            chosen = 0;
        }
        show();
    }

    // What is typed or picked from the lists becomes the first color.
    private void typed(TextField from, int rgb) {
        if (rgb >= 0 && !ColorMath.hex(rgb).equals(ColorMath.hex(current()))) {
            use(rgb);
        } else {
            show();
        }
    }

    private void use(int rgb) {
        chosen = 0;
        step = 0;
        change(scheme.base(rgb));
    }

    private void channel(TextField field) {
        var rgb = current();
        var parts = parts(rgb);
        var at = java.util.Arrays.asList(channels).indexOf(field);
        var written = number(field);
        if (written.isEmpty() || Math.round(written.get()) == Math.round(parts[at])) {
            show();
            return;
        }
        parts[at] = written.get();
        use(switch (model) {
            case "HSL" -> ColorMath.fromHsl(parts[0], share(parts[1]), share(parts[2]));
            case "HSV" -> ColorMath.rgb(new ColorMath.Hsv(parts[0], share(parts[1]), share(parts[2])));
            case "CMYK" -> ColorMath.fromCmyk(share(parts[0]), share(parts[1]), share(parts[2]), share(parts[3]));
            default -> ColorMath.join(parts[0] / 255, parts[1] / 255, parts[2] / 255);
        });
    }

    private static double share(double percent) {
        return ColorMath.clamp(percent / 100);
    }

    // The values as written in the fields: channels, degrees or percents.
    private double[] parts(int rgb) {
        return switch (model) {
            case "HSL" -> shares(ColorMath.hsl(rgb));
            case "HSV" -> {
                var color = ColorMath.hsv(rgb);
                yield shares(new double[] {color.hue(), color.saturation(), color.value()});
            }
            case "CMYK" -> java.util.Arrays.stream(ColorMath.cmyk(rgb)).map(part -> part * 100).toArray();
            default -> new double[] {rgb >> 16 & 0xff, rgb >> 8 & 0xff, rgb & 0xff};
        };
    }

    private static double[] shares(double[] parts) {
        return new double[] {parts[0], parts[1] * 100, parts[2] * 100};
    }

    private String written(int at, double part) {
        var unit = model.equals("RGB") ? "" : at == 0 && !model.equals("CMYK") ? "°" : "%";
        return Math.round(part) + unit;
    }

    private void copy() {
        var content = new ClipboardContent();
        var parts = parts(current());
        var text = new ArrayList<String>();
        for (var i = 0; i < parts.length; i++) {
            text.add(written(i, parts[i]));
        }
        content.putString(String.join(", ", text));
        Clipboard.getSystemClipboard().setContent(content);
    }

    private static java.util.Optional<Double> number(TextField field) {
        var digits = field.getText().replace(',', '.').replaceAll("[^0-9.-]", "");
        try {
            var value = Double.parseDouble(digits);
            return Double.isFinite(value) ? java.util.Optional.of(value) : java.util.Optional.empty();
        } catch (NumberFormatException e) {
            return java.util.Optional.empty();
        }
    }

    private static void onLeave(TextField field) {
        field.focusedProperty().addListener((observable, before, focused) -> {
            if (!focused) {
                field.fireEvent(new javafx.event.ActionEvent());
            }
        });
    }

    private VBox tabs() {
        var group = new ToggleGroup();
        var row = new HBox();
        var alone = new HBox();
        for (var name : MODELS) {
            var tab = new ToggleButton(name);
            tab.setId("color-tab-" + name);
            tab.getStyleClass().add("color-tab");
            tab.setToggleGroup(group);
            tab.setSelected(name.equals(model));
            tab.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(tab, Priority.ALWAYS);
            tab.setOnAction(event -> {
                tab.setSelected(true);
                model = name;
                show();
            });
            (name.equals("CMYK") ? alone : row).getChildren().add(tab);
        }
        return new VBox(alone, row);
    }

    private Pane wheel() {
        if (wheel == null) {
            wheel = wheelImage();
        }
        var pane = new Pane(new ImageView(wheel));
        pane.setId("color-wheel");
        pane.setMinSize(WHEEL, WHEEL);
        pane.setMaxSize(WHEEL, WHEEL);
        for (var ring : new double[] {HANDLES, HANDLES + 18, HANDLES - 18}) {
            var line = new Circle(RADIUS, RADIUS, ring, Color.TRANSPARENT);
            line.setStroke(Color.rgb(255, 255, 255, 0.18));
            pane.getChildren().add(line);
        }
        disc.setLayoutX(RADIUS - DISC / 2.0);
        disc.setLayoutY(RADIUS - DISC / 2.0);
        // They are drawn again while dragged, and a node that is gone stops getting the drag.
        handles.setMouseTransparent(true);
        pane.getChildren().addAll(disc, handles);
        pane.setOnMousePressed(event -> {
            dragging = handleAt(event.getX() - RADIUS, event.getY() - RADIUS);
            drag(event);
        });
        pane.setOnMouseDragged(this::drag);
        return pane;
    }

    private int handleAt(double x, double y) {
        if (Math.hypot(x, y) <= DISC / 2.0) {
            return DISC_HANDLE;
        }
        var at = angleAt(x, y);
        var angles = scheme.angles();
        var nearest = 0;
        for (var i = 1; i < angles.size(); i++) {
            if (apart(angles.get(i), at) < apart(angles.get(nearest), at)) {
                nearest = i;
            }
        }
        return nearest;
    }

    private void drag(MouseEvent event) {
        var x = event.getX() - RADIUS;
        var y = event.getY() - RADIUS;
        if (dragging == DISC_HANDLE) {
            var darker = (x + y) / Math.sqrt(2) / (DISC / 2.0);
            var vivid = (x - y) / Math.sqrt(2) / (DISC / 2.0);
            var out = Math.max(1, Math.hypot(darker, vivid));
            var shade = ColorScheme.shadeAt(darker / out, vivid / out);
            step = 0;
            change(scheme.shade(shade[0], shade[1]));
        } else {
            change(scheme.drag(dragging, angleAt(x, y), event.isShiftDown()));
        }
    }

    // Zero at the top, growing clockwise.
    private static double angleAt(double x, double y) {
        return ColorMath.turn(Math.toDegrees(Math.atan2(x, -y)));
    }

    private static double apart(double one, double other) {
        var difference = ColorMath.turn(one - other);
        return Math.min(difference, 360 - difference);
    }

    private static Image wheelImage() {
        var image = new WritableImage(WHEEL, WHEEL);
        var writer = image.getPixelWriter();
        for (var y = 0; y < WHEEL; y++) {
            for (var x = 0; x < WHEEL; x++) {
                var dx = x + 0.5 - RADIUS;
                var dy = y + 0.5 - RADIUS;
                var cover = ColorMath.clamp(RADIUS - Math.hypot(dx, dy));
                if (cover == 0) {
                    continue;
                }
                var angle = angleAt(dx, dy);
                var rgb = ColorMath.rgb(new ColorMath.Hsv(ColorMath.hue(angle), 1, ColorMath.wheelValue(angle)));
                writer.setArgb(x, y, (int) (cover * 255) << 24 | rgb);
            }
        }
        return image;
    }

    private static Image discImage(double hue, double brightness) {
        var image = new WritableImage(DISC, DISC);
        var writer = image.getPixelWriter();
        var radius = DISC / 2.0;
        for (var y = 0; y < DISC; y++) {
            for (var x = 0; x < DISC; x++) {
                var dx = x + 0.5 - radius;
                var dy = y + 0.5 - radius;
                var cover = ColorMath.clamp(radius - Math.hypot(dx, dy));
                if (cover == 0) {
                    continue;
                }
                var shade = ColorScheme.shadeAt((dx + dy) / Math.sqrt(2) / radius,
                        (dx - dy) / Math.sqrt(2) / radius);
                var rgb = ColorMath.rgb(new ColorMath.Hsv(hue, shade[0], ColorMath.clamp(shade[1] * brightness)));
                writer.setArgb(x, y, (int) (cover * 255) << 24 | rgb);
            }
        }
        return image;
    }

    private void show() {
        var angles = scheme.angles();
        var mode = scheme.mode();
        modes.getToggles().forEach(toggle -> toggle.setSelected(toggle.getUserData() == mode));
        modeName.setText(messages.get("colors.mode." + mode.name()));
        complement.setSelected(scheme.complemented() || mode == ColorScheme.Mode.TETRAD);
        complement.setDisable(mode == ColorScheme.Mode.TETRAD);
        complement.setVisible(mode != ColorScheme.Mode.FREE);
        freeCount.getParent().setVisible(mode == ColorScheme.Mode.FREE);
        freeCount.setValue(scheme.count());
        shiftHint.setVisible(mode == ColorScheme.Mode.FREE);

        hex.setText(ColorMath.hex(current()));
        var parts = parts(current());
        var at = java.util.Arrays.asList(MODELS).indexOf(model);
        for (var i = 0; i < channels.length; i++) {
            var used = i < parts.length;
            channelNames[i].setVisible(used);
            channels[i].setVisible(used);
            if (used) {
                channelNames[i].setText(messages.get("colors.channel." + CHANNELS[at][i]));
                channels[i].setText(written(i, parts[i]));
            }
        }

        distBox.setVisible(mode == ColorScheme.Mode.ADJACENT || mode == ColorScheme.Mode.TRIAD
                || mode == ColorScheme.Mode.TETRAD);
        dist.setText(Math.round(scheme.dist()) + "°");
        hue.setText(Math.round(angles.getFirst()) % 360 + "°");

        var primary = ColorMath.hue(angles.getFirst());
        var brightness = ColorMath.wheelValue(angles.getFirst());
        if (primary != discHue) {
            discHue = primary;
            disc.setImage(discImage(primary, brightness));
        }
        handles.getChildren().clear();
        for (var i = -2; i <= 2; i++) {
            var point = ColorScheme.discAt(ColorMath.clamp(scheme.saturation() * (1 + 0.25 * i)),
                    ColorMath.clamp(scheme.value() * (1 - 0.25 * i)));
            var x = (point[0] + point[1]) / Math.sqrt(2);
            var y = (point[0] - point[1]) / Math.sqrt(2);
            var out = Math.max(1, Math.hypot(x, y));
            handles.getChildren().add(dot(RADIUS + x / out * DISC / 2, RADIUS + y / out * DISC / 2,
                    i == 0 ? 7 : 5, scheme.color(angles.getFirst(), i)));
        }
        for (var i = 0; i < angles.size(); i++) {
            var radians = Math.toRadians(angles.get(i));
            handles.getChildren().add(dot(RADIUS + HANDLES * Math.sin(radians), RADIUS - HANDLES * Math.cos(radians),
                    i == 0 ? 10 : 8, scheme.color(angles.get(i), 0)));
        }

        var colors = store.load();
        swatches(saved, "saved", colors.saved(), true);
        swatches(recent, "recent", colors.recent(), false);
        palette.getChildren().setAll(columns(angles));
    }

    private static Circle dot(double x, double y, double radius, int rgb) {
        var dot = new Circle(x, y, radius, Color.web(ColorMath.hex(rgb)));
        dot.setStroke(ColorMath.light(rgb) ? Color.rgb(0, 0, 0, 0.7) : Color.rgb(255, 255, 255, 0.85));
        dot.setStrokeWidth(2);
        return dot;
    }

    private void swatches(GridPane grid, String list, List<String> colors, boolean removable) {
        grid.getChildren().clear();
        for (var i = 0; i < colors.size(); i++) {
            var color = colors.get(i);
            var button = swatch("color-swatch-" + list + "-" + i, color, color, 44, 44);
            button.setOnAction(event -> use(ColorMath.parse(color).orElseThrow()));
            if (removable) {
                var remove = new MenuItem(messages.get("colors.remove"));
                remove.setOnAction(event -> {
                    store.remove(color);
                    show();
                });
                button.setContextMenu(new ContextMenu(remove));
            }
            grid.add(button, i % 8, i / 8);
        }
    }

    private List<Node> columns(List<Double> angles) {
        var columns = new ArrayList<Node>();
        // Whole pixels, or the strips round up past the column.
        var width = 4 * Math.floor(387.0 / angles.size() / 4);
        for (var i = 0; i < angles.size(); i++) {
            var main = picked(i, 0, ColorMath.hex(scheme.color(angles.get(i), 0)), width, 34);
            var strips = new HBox();
            for (var shade : new int[] {-2, -1, 1, 2}) {
                strips.getChildren().add(
                        picked(i, shade, "", width / 4, 22));
            }
            columns.add(new VBox(main, strips));
        }
        return columns;
    }

    private Button picked(int column, int shade, String text, double width, double height) {
        var color = ColorMath.hex(scheme.color(scheme.angles().get(column), shade));
        var button = swatch("color-swatch-palette-" + column + "-" + shade, color, text, width, height);
        button.getStyleClass().add("flat");
        if (column == chosen && shade == step) {
            button.getStyleClass().add("chosen");
        }
        button.setOnAction(event -> {
            chosen = column;
            step = shade;
            show();
        });
        return button;
    }

    private static Button swatch(String id, String color, String text, double width, double height) {
        var button = new Button(text);
        button.setId(id);
        button.getStyleClass().add("color-swatch");
        button.setMinSize(width, height);
        button.setPrefSize(width, height);
        button.setMaxSize(width, height);
        var light = ColorMath.light(ColorMath.parse(color).orElse(0));
        button.setStyle("-fx-background-color: " + color.toLowerCase(Locale.ROOT) + "; -fx-text-fill: "
                + (light ? "#141414" : "white") + ";");
        button.setAccessibleText(color);
        button.setTooltip(Ui.tip(color));
        return button;
    }

    private static Pane dial(ColorScheme.Mode mode) {
        var pane = new Pane();
        pane.setMinSize(30, 30);
        pane.setMaxSize(30, 30);
        var face = new Circle(15, 15, 14);
        face.getStyleClass().add("color-dial");
        pane.getChildren().add(face);
        var places = mode == ColorScheme.Mode.FREE
                ? List.of(40.0, 250.0)
                : ColorScheme.standard().mode(mode).angles();
        for (var i = 0; i < places.size(); i++) {
            var radians = Math.toRadians(places.get(i));
            var mark = new Circle(15 + 9 * Math.sin(radians), 15 - 9 * Math.cos(radians),
                    mode == ColorScheme.Mode.FREE ? 4.5 - i * 1.5 : 2.5);
            mark.getStyleClass().add("color-dial-mark");
            pane.getChildren().add(mark);
        }
        return pane;
    }
}
