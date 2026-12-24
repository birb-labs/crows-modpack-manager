package com.birblabs.crows.app;

import com.birblabs.crows.core.update.UpdateResult;
import java.util.Objects;
import java.util.Optional;

public record Notice(String key, String argument, boolean updateButton) {
    public static Optional<Notice> of(UpdateResult result, boolean manual, boolean notifications) {
        return switch (result) {
            case UpdateResult.Skipped skipped -> Optional.empty();
            case UpdateResult.Reimport reimport -> Optional.empty();
            case UpdateResult.UpToDate upToDate -> onDemand(manual, "update.upToDate");
            case UpdateResult.Offline offline -> onDemand(manual, "update.offline");
            case UpdateResult.Available available -> Optional.of(
                    new Notice("update.available", available.manifest().version().toString(), true));
            case UpdateResult.Downloaded downloaded -> downloaded.notifyUser()
                    ? Optional.of(new Notice("update.downloaded", downloaded.manifest().version().toString(), false))
                    : Optional.empty();
            case UpdateResult.Failed failed -> manual || notifications
                    ? Optional.of(new Notice("update.failed", Objects.requireNonNullElse(failed.reason(), "?"), false))
                    : Optional.empty();
        };
    }

    private static Optional<Notice> onDemand(boolean manual, String key) {
        return manual ? Optional.of(new Notice(key, "", false)) : Optional.empty();
    }
}
