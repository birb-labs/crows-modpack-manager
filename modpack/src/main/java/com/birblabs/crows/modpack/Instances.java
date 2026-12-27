package com.birblabs.crows.modpack;

import com.birblabs.crows.core.Os;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

public final class Instances {
    private static final String PRISM = "PrismLauncher/instances";
    private static final String FLATPAK = ".var/app/org.prismlauncher.PrismLauncher/data/" + PRISM;

    private final Path folder;
    private final Path own;

    public Instances(Path folder, Path own) {
        this.folder = folder;
        this.own = own;
    }

    public static Path locate(Map<String, String> env, Os os, Path home) {
        var current = env.getOrDefault("INST_DIR", "");
        if (!current.isBlank()) {
            return Path.of(current).getParent();
        }
        var variable = env.getOrDefault(os == Os.WINDOWS ? "APPDATA" : "XDG_DATA_HOME", "");
        var base = variable.isBlank()
                ? home.resolve(os == Os.WINDOWS ? "AppData/Roaming" : ".local/share")
                : Path.of(variable);
        var usual = base.resolve(PRISM);
        var flatpak = home.resolve(FLATPAK);
        return os == Os.LINUX && !Files.isDirectory(usual) && Files.isDirectory(flatpak) ? flatpak : usual;
    }

    public Path folder() {
        return folder;
    }

    public List<Instance> list() {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.filter(root -> Files.isRegularFile(root.resolve("instance.cfg")) && !isOwn(root)
                            && !root.getFileName().toString().startsWith(NewInstance.PENDING))
                    .map(Instances::read)
                    .sorted(Comparator.comparing(Instance::name, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Optional<Path> icon(Instance instance) {
        var icons = folder.resolveSibling("icons");
        var key = instance.iconKey();
        if (key.contains("/") || key.contains("\\")) {
            return Optional.empty();
        }
        return Stream.of("png", "svg", "webp", "jpg", "jpeg", "gif")
                .flatMap(extension -> {
                    try {
                        return Stream.of(icons.resolve(key + "." + extension));
                    } catch (InvalidPathException e) {
                        return Stream.empty();
                    }
                })
                .filter(Files::isRegularFile)
                .findFirst();
    }

    private boolean isOwn(Path root) {
        try {
            return Files.exists(own) && Files.isSameFile(root, own);
        } catch (IOException e) {
            return false;
        }
    }

    static Instance read(Path root) {
        Map<String, String> config;
        try {
            config = PrismIni.read(root.resolve("instance.cfg"));
        } catch (IOException e) {
            config = Map.of();
        }
        var name = config.getOrDefault("name", root.getFileName().toString());
        var iconKey = config.getOrDefault("iconKey", "default");
        var minecraft = "";
        Optional<Loader> loader = Optional.empty();
        var loaderVersion = "";
        try {
            var pack = JsonParser.parseString(Files.readString(root.resolve("mmc-pack.json"))).getAsJsonObject();
            for (var element : pack.getAsJsonArray("components")) {
                var component = element.getAsJsonObject();
                var uid = component.get("uid").getAsString();
                var version = component.has("version") ? component.get("version").getAsString() : "";
                if (uid.equals("net.minecraft")) {
                    minecraft = version;
                }
                for (var known : Loader.values()) {
                    if (known.uid().equals(uid)) {
                        loader = Optional.of(known);
                        loaderVersion = version;
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            return new Instance(root, name, iconKey, "", Optional.empty(), "");
        }
        return new Instance(root, name, iconKey, minecraft, loader, loaderVersion);
    }
}
