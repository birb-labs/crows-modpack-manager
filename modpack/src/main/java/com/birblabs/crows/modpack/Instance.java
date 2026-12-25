package com.birblabs.crows.modpack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

public record Instance(Path root, String name, String iconKey, String minecraft, Optional<Loader> loader,
        String loaderVersion) {
    public Path gameDir() {
        var plain = root.resolve("minecraft");
        var hidden = root.resolve(".minecraft");
        return Files.isDirectory(hidden) && !Files.isDirectory(plain) ? hidden : plain;
    }

    public Path folder(ContentKind kind) {
        return gameDir().resolve(kind.folder());
    }
}
