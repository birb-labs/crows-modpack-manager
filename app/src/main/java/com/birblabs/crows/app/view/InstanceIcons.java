package com.birblabs.crows.app.view;

import com.birblabs.crows.app.PrismAssets;
import com.birblabs.crows.modpack.Instance;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;

/** The pictures of instances and loaders, read away from the screen's thread and then kept. */
public final class InstanceIcons {
    private static final Map<String, String> LOADERS = Map.of("fabric", "fabricmc", "forge", "forge",
            "neoforge", "neoforged", "quilt", "quiltmc", "liteloader", "liteloader");
    private static final Map<String, String> NAMES = Map.of("fabric", "Fabric", "forge", "Forge",
            "neoforge", "NeoForge", "quilt", "Quilt", "liteloader", "LiteLoader");

    private final PrismAssets assets;
    private final Executor background;
    private final Map<String, Image> loaded = new HashMap<>();
    private final Map<String, List<Consumer<Image>>> waiting = new HashMap<>();

    public InstanceIcons(PrismAssets assets, Executor background) {
        this.assets = assets;
        this.background = background;
    }

    /** Without any pictures: initials and names only. */
    static InstanceIcons none() {
        return new InstanceIcons(null, Runnable::run);
    }

    /** The user's own file wins over the icon built into Prism; the initial stands for what neither has. */
    Node node(Instance instance, Optional<Path> own, double size) {
        return picture(instance.iconKey().isEmpty() ? "default" : instance.iconKey(),
                instance.name().isBlank() ? "?" : instance.name(), own, size);
    }

    Node picture(String key, String name, Optional<Path> own, double size) {
        var box = new StackPane(Ui.avatar(name, null, (int) size));
        box.setMinSize(size, size);
        box.setMaxSize(size, size);
        Consumer<Image> show = image -> box.getChildren().setAll(view(image, size));
        if (own.isPresent()) {
            load("file:" + own.get(), () -> own, show);
        } else if (assets != null) {
            load("builtin:" + key, () -> assets.png(key), show);
        }
        return box;
    }

    /** A loader by its logo, naming itself on hover; by its name while there is no logo. */
    Label loader(String id, double size) {
        var key = id.toLowerCase(Locale.ROOT);
        var name = NAMES.getOrDefault(key, key.isEmpty()
                ? key
                : key.substring(0, 1).toUpperCase(Locale.ROOT) + key.substring(1));
        var label = new Label(name);
        label.setId("loader-" + key);
        label.setAccessibleText(name);
        label.setTooltip(Ui.tip(name));
        var builtin = LOADERS.get(key);
        if (builtin != null && assets != null) {
            load("builtin:" + builtin, () -> assets.png(builtin), image -> {
                label.setGraphic(view(image, size));
                label.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            });
        }
        return label;
    }

    private void load(String key, Supplier<Optional<Path>> source, Consumer<Image> show) {
        if (loaded.containsKey(key)) {
            var image = loaded.get(key);
            if (image != null) {
                show.accept(image);
            }
            return;
        }
        var queue = waiting.get(key);
        if (queue != null) {
            queue.add(show);
            return;
        }
        waiting.put(key, new ArrayList<>(List.of(show)));
        background.execute(() -> {
            var image = source.get().map(InstanceIcons::read).orElse(null);
            Runnable deliver = () -> {
                loaded.put(key, image);
                var shown = waiting.remove(key);
                if (image != null) {
                    shown.forEach(consumer -> consumer.accept(image));
                }
            };
            if (Platform.isFxApplicationThread()) {
                deliver.run();
            } else {
                Platform.runLater(deliver);
            }
        });
    }

    private static Image read(Path file) {
        try {
            return Icons.decode(PrismAssets.drawable(file), 128);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static Node view(Image image, double size) {
        var view = new ImageView(image);
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        return view;
    }
}
