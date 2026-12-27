package com.birblabs.crows.app.view;

import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Messages;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;

/** Every icon that can be chosen, by the key that is stored. */
public final class IconLibrary {
    public record Entry(String key, String category) {}

    public static final List<String> CATEGORIES = List.of("general", "organization", "adventure", "building", "nature",
            "creatures", "technology", "magic", "food", "transport", "symbols");

    private static final String RESOURCES = "/com/birblabs/crows/app/icons/";
    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();
    private static final Map<String, String> LINES = new HashMap<>();
    private static final Map<String, Image> PIXELS = new HashMap<>();
    // An uploaded file never changes under its name, so it is decoded once.
    private static final Map<Path, Image> UPLOADED = new HashMap<>();
    private static final int PIXEL_SCALE = 4;

    static {
        resource("line.tsv").lines().filter(row -> !row.isBlank()).forEach(row -> {
            var parts = row.split("\t");
            var key = "line." + parts[0];
            ENTRIES.put(key, new Entry(key, parts[1]));
            LINES.put(key, parts[2]);
        });
        for (var block : resource("pixel.txt").strip().split("\n\n")) {
            var rows = block.split("\n");
            var header = rows[0].split(" ");
            var key = "pixel." + header[0];
            ENTRIES.put(key, new Entry(key, header[1]));
            PIXELS.put(key, pixels(rows));
        }
    }

    private final UserIcons users;

    public IconLibrary(UserIcons users) {
        this.users = users;
    }

    /** Those that come with the program; the user's are listed by their own store. */
    public List<Entry> entries() {
        return List.copyOf(ENTRIES.values());
    }

    public String name(Messages messages, String key) {
        return ENTRIES.containsKey(key) ? messages.get("icon." + key) : users.name(key);
    }

    /** The color applies to line drawings only; what is unknown draws as a folder. */
    public Node node(String key, double size, String color) {
        if (ENTRIES.containsKey(key)) {
            var drawn = builtin(key, size);
            if (LINES.containsKey(key)) {
                paint(((Pane) drawn).getChildren().getFirst(), color);
            }
            return drawn;
        }
        var image = picture(key);
        if (image != null) {
            return framed(image, size);
        }
        var icon = Icon.FOLDER;
        for (var known : Icon.values()) {
            if (known.name().equals(key)) {
                icon = known;
            }
        }
        var drawn = icon.node(size);
        paint(((Pane) drawn).getChildren().getFirst(), color);
        return drawn;
    }

    /** One that comes with the program. */
    static Node builtin(String key, double size) {
        var path = LINES.get(key);
        return path != null ? line(path, size, null) : framed(PIXELS.get(key), size);
    }

    private Image picture(String key) {
        return users.file(key).map(file -> UPLOADED.computeIfAbsent(file, IconLibrary::decoded)).orElse(null);
    }

    private static Image decoded(Path file) {
        try {
            var image = new Image(new ByteArrayInputStream(Files.readAllBytes(file)));
            return image.isError() ? null : image;
        } catch (IOException e) {
            return null;
        }
    }

    private static Node line(String path, double size, String color) {
        var shape = new SVGPath();
        shape.setContent(path);
        shape.getStyleClass().add("icon");
        shape.getTransforms().add(new Scale(size / 24, size / 24, 0, 0));
        paint(shape, color);
        var box = new Pane(shape);
        sized(box, size);
        return box;
    }

    private static void paint(Node shape, String color) {
        if (color != null && color.matches("#[0-9a-fA-F]{6}")) {
            shape.setStyle("-fx-stroke: " + color + ";");
        }
    }

    private static Node framed(Image image, double size) {
        var view = new ImageView(image);
        view.setPreserveRatio(true);
        view.setFitWidth(size);
        view.setFitHeight(size);
        var box = new StackPane(view);
        sized(box, size);
        return box;
    }

    private static void sized(Pane box, double size) {
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        box.setMouseTransparent(true);
    }

    // Each cell is repeated, so shrinking to the size shown keeps hard edges.
    private static Image pixels(String[] rows) {
        var palette = new HashMap<Character, Color>();
        var grid = new ArrayList<String>();
        for (var at = 1; at < rows.length; at++) {
            if (rows[at].length() == 9 && rows[at].charAt(2) == '#') {
                palette.put(rows[at].charAt(0), Color.web(rows[at].substring(2)));
            } else {
                grid.add(rows[at]);
            }
        }
        var side = grid.size() * PIXEL_SCALE;
        var image = new WritableImage(side, side);
        for (var y = 0; y < side; y++) {
            for (var x = 0; x < side; x++) {
                var color = palette.get(grid.get(y / PIXEL_SCALE).charAt(x / PIXEL_SCALE));
                if (color != null) {
                    image.getPixelWriter().setColor(x, y, color);
                }
            }
        }
        return image;
    }

    private static String resource(String name) {
        try (var stream = IconLibrary.class.getResourceAsStream(RESOURCES + name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
