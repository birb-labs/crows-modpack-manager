package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Writes the two files Prism needs; it downloads the game on the first launch. */
public final class NewInstance {
    static final String PENDING = ".new-";

    private NewInstance() {
    }

    public static Instance create(Path instancesFolder, String name, String minecraft, Optional<Loader> loader,
            String loaderVersion, String iconKey) {
        if (name.isBlank()) {
            throw new ModrinthException("invalid_name");
        }
        var config = new LinkedHashMap<String, String>();
        config.put("ConfigVersion", "1.3");
        config.put("InstanceType", "OneSix");
        config.put("name", name.strip());
        config.put("iconKey", iconKey.isBlank() || iconKey.contains("/") || iconKey.contains("\\")
                ? "default"
                : iconKey);
        var components = new ArrayList<Map<String, Object>>();
        components.add(Map.of("uid", "net.minecraft", "version", minecraft, "important", true));
        loader.ifPresent(chosen -> {
            if (chosen == Loader.FABRIC || chosen == Loader.QUILT) {
                components.add(Map.of("uid", "net.fabricmc.intermediary", "version", minecraft,
                        "dependencyOnly", true));
            }
            components.add(Map.of("uid", chosen.uid(), "version", loaderVersion));
        });
        var pack = new GsonBuilder().setPrettyPrinting().create()
                .toJson(Map.of("components", List.copyOf(components), "formatVersion", 1));

        Path temporary = null;
        try {
            Files.createDirectories(instancesFolder);
            temporary = Files.createDirectory(instancesFolder.resolve(PENDING + UUID.randomUUID()));
            Files.writeString(temporary.resolve("instance.cfg"), PrismIni.write(config));
            Files.writeString(temporary.resolve("mmc-pack.json"), pack);
            var folder = free(instancesFolder, folderName(name));
            AtomicFiles.move(temporary, folder);
            return Instances.read(folder);
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        } finally {
            if (temporary != null) {
                try {
                    Trees.delete(temporary);
                } catch (IOException e) {
                    // A hidden leftover does not show up as an instance.
                }
            }
        }
    }

    /** Copies a picture among Prism's icons and gives the key it is known by there. */
    public static String addIcon(Path instancesFolder, Path picture, String id) {
        var key = "crows-" + id;
        try {
            var icons = instancesFolder.toAbsolutePath().resolveSibling("icons");
            Files.createDirectories(icons);
            Files.copy(picture, icons.resolve(key + ".png"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        }
        return key;
    }

    private static String folderName(String name) {
        var plain = name.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "")
                .replaceAll("^[. ]+|[. ]+$", "");
        // File systems limit the bytes of a name, so it is cut on whole characters.
        var shortened = new StringBuilder();
        var bytes = 0;
        for (var character : (Iterable<String>) plain.codePoints().mapToObj(Character::toString)::iterator) {
            bytes += character.getBytes(StandardCharsets.UTF_8).length;
            if (bytes > 200 || shortened.length() + character.length() > 100) {
                break;
            }
            shortened.append(character);
        }
        plain = shortened.toString().replaceAll("[. ]+$", "");
        try {
            return SafeName.check(plain);
        } catch (ModrinthException e) {
            return "instance";
        }
    }

    private static Path free(Path parent, String name) {
        var folder = parent.resolve(name);
        for (var number = 2; Files.exists(folder); number++) {
            folder = parent.resolve(name + " (" + number + ")");
        }
        return folder;
    }
}
