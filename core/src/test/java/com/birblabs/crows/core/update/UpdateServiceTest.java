package com.birblabs.crows.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.Channel;
import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Provider;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.State;
import com.birblabs.crows.core.Theme;
import com.birblabs.crows.core.Version;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateServiceTest {
    private static final Version RUNNING = Version.parse("1.0.0");

    private final TestReleases releases = new TestReleases();
    private DataDirs dirs;
    private UpdateService updates;

    @BeforeEach
    void setUp(@TempDir Path root) {
        dirs = new DataDirs(root);
        var installer = new Installer(dirs, releases, Os.LINUX, releases.keys.getPublic());
        updates = new UpdateService(releases.client(), installer, dirs.state());
    }

    private static Settings settings(boolean autoUpdate, boolean notifications) {
        return new Settings(Language.PT_BR, Theme.SYSTEM, Channel.STABLE, autoUpdate, notifications, Provider.MODRINTH, Provider.MODRINTH);
    }

    private Version staged() {
        return State.load(dirs.state()).staged();
    }

    @Test
    void automatic_with_notifications_downloads_and_tells() {
        var manifest = releases.publish("1.1.0");
        assertEquals(new UpdateResult.Downloaded(manifest, true),
                updates.checkOnStartup(RUNNING, settings(true, true)));
        assertEquals(manifest.version(), staged());
    }

    @Test
    void automatic_without_notifications_downloads_silently() {
        var manifest = releases.publish("1.1.0");
        assertEquals(new UpdateResult.Downloaded(manifest, false),
                updates.checkOnStartup(RUNNING, settings(true, false)));
        assertEquals(manifest.version(), staged());
    }

    @Test
    void manual_with_notifications_only_tells() {
        var manifest = releases.publish("1.1.0");
        assertEquals(new UpdateResult.Available(manifest), updates.checkOnStartup(RUNNING, settings(false, true)));
        assertNull(staged());
        assertEquals(1, releases.requests.size());
    }

    @Test
    void manual_without_notifications_does_not_check() {
        releases.publish("1.1.0");
        assertEquals(new UpdateResult.Skipped(), updates.checkOnStartup(RUNNING, settings(false, false)));
        assertTrue(releases.requests.isEmpty());
    }

    @Test
    void check_now_looks_even_with_everything_off() {
        var manifest = releases.publish("1.1.0");
        assertEquals(new UpdateResult.Available(manifest), updates.checkNow(RUNNING, settings(false, false)));
    }

    @Test
    void never_downgrades_or_offers_the_running_version() {
        releases.publish("0.9.0");
        assertEquals(new UpdateResult.UpToDate(), updates.checkNow(RUNNING, settings(true, true)));
        releases.publish("1.0.0");
        assertEquals(new UpdateResult.UpToDate(), updates.checkNow(RUNNING, settings(true, true)));
    }

    @Test
    void skips_a_version_marked_bad() {
        releases.publish("1.1.0");
        State.empty().withBad(Set.of(Version.parse("1.1.0"))).save(dirs.state());
        assertEquals(new UpdateResult.UpToDate(), updates.checkNow(RUNNING, settings(true, true)));
    }

    @Test
    void reports_offline_and_bad_signatures_apart() {
        releases.offline = true;
        assertEquals(new UpdateResult.Offline(), updates.checkOnStartup(RUNNING, settings(true, true)));
        releases.offline = false;
        releases.put(TestReleases.channelFile("stable"), "garbage".getBytes());
        assertInstanceOf(UpdateResult.Failed.class, updates.checkOnStartup(RUNNING, settings(true, true)));
    }

    @Test
    void a_broken_download_is_a_failure_and_stages_nothing() {
        var manifest = releases.publish("1.1.0");
        releases.put(manifest.files().getFirst().url(), "x".getBytes());
        assertInstanceOf(UpdateResult.Failed.class, updates.checkOnStartup(RUNNING, settings(true, true)));
        assertNull(staged());
    }

    @Test
    void does_not_download_twice() {
        var manifest = releases.publish("1.1.0");
        updates.checkOnStartup(RUNNING, settings(true, true));
        releases.requests.clear();
        assertEquals(new UpdateResult.Downloaded(manifest, true), updates.download(manifest, (done, total) -> { }));
        assertTrue(releases.requests.isEmpty());
    }

    @Test
    void a_release_that_needs_a_newer_starter_is_not_downloaded() {
        var manifest = releases.publish("1.1.0", Protocol.STARTER + 1);
        assertEquals(new UpdateResult.Reimport(manifest), updates.checkOnStartup(RUNNING, settings(true, true)));
        assertEquals(new UpdateResult.Reimport(manifest), updates.download(manifest, (done, total) -> { }));
        assertNull(staged());
    }
}
