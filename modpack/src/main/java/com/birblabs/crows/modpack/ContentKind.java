package com.birblabs.crows.modpack;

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

    public String folder() {
        return folder;
    }

    public String projectType() {
        return projectType;
    }
}
