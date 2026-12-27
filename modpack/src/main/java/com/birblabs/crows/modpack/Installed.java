package com.birblabs.crows.modpack;

import java.nio.file.Path;
import java.util.Optional;

public record Installed(Path file, boolean enabled, boolean directory, Optional<ModRecord> record,
        Optional<Path> recordFile) {
    public static final String DISABLED = ".disabled";

    public String filename() {
        var name = file.getFileName().toString();
        return enabled ? name : name.substring(0, name.length() - DISABLED.length());
    }

    public String title() {
        return record.map(ModRecord::name).filter(name -> !name.isBlank()).orElseGet(this::filename);
    }
}
