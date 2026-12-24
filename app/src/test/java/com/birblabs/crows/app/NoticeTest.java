package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.core.Channel;
import com.birblabs.crows.core.Version;
import com.birblabs.crows.core.update.Manifest;
import com.birblabs.crows.core.update.UpdateResult;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class NoticeTest {
    private final Manifest manifest =
            new Manifest(Channel.STABLE, Version.parse("1.1.0"), 1, Map.of(), List.of(), "");

    private static Optional<Notice> startup(UpdateResult result) {
        return Notice.of(result, false);
    }

    @Test
    void stays_quiet_on_startup_when_there_is_nothing_to_do() {
        assertEquals(Optional.empty(), startup(new UpdateResult.Skipped()));
        assertEquals(Optional.empty(), startup(new UpdateResult.UpToDate()));
        assertEquals(Optional.empty(), startup(new UpdateResult.Offline()));
        assertEquals(Optional.empty(), startup(new UpdateResult.Downloaded(manifest, false)));
    }

    @Test
    void answers_a_manual_check() {
        assertEquals(Optional.of(new Notice("update.upToDate", "", false)),
                Notice.of(new UpdateResult.UpToDate(), true));
        assertEquals(Optional.of(new Notice("update.offline", "", false)),
                Notice.of(new UpdateResult.Offline(), true));
    }

    @Test
    void announces_new_versions() {
        assertEquals(Optional.of(new Notice("update.available", "1.1.0", true)),
                startup(new UpdateResult.Available(manifest)));
        assertEquals(Optional.of(new Notice("update.downloaded", "1.1.0", false)),
                startup(new UpdateResult.Downloaded(manifest, true)));
        assertEquals(Optional.empty(), startup(new UpdateResult.Reimport(manifest)));
        assertEquals(Optional.of(new Notice("update.failed", "disk full", false)),
                startup(new UpdateResult.Failed("disk full")));
    }
}
