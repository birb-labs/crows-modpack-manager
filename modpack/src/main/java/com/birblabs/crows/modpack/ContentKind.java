package com.birblabs.crows.modpack;

import java.util.Arrays;
import java.util.Optional;

public enum ContentKind {
    MOD("mods", "mod"),
    RESOURCE_PACK("resourcepacks", "resourcepack"),
    SHADER("shaderpacks", "shader");

    private final String folder;
    private final String projectType;

    ContentKind(String folder, String projectType) {
        this.folder = folder;
        this.projectType = projectType;
    }

    /** Null for a type that has no folder here. */
    static ContentKind ofProjectType(String type) {
        return Arrays.stream(values()).filter(kind -> kind.projectType.equals(type)).findFirst().orElse(null);
    }

    /** Told by the folder the item sits in. */
    public static Optional<ContentKind> of(Installed item) {
        var parent = item.file().getParent();
        return parent == null || parent.getFileName() == null
                ? Optional.empty()
                : Arrays.stream(values())
                        .filter(kind -> kind.folder.equals(parent.getFileName().toString()))
                        .findFirst();
    }

    public String folder() {
        return folder;
    }

    public String projectType() {
        return projectType;
    }
}
