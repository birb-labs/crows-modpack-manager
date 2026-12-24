package com.birblabs.crows.starter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.State;
import com.birblabs.crows.core.Version;
import com.birblabs.crows.core.update.Installer;
import com.birblabs.crows.core.update.Progress;
import com.birblabs.crows.core.update.TestReleases;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StarterFlowTest {
    private static final Version OLD = Version.parse("1.0.0");
    private static final Version NEW = Version.parse("1.1.0");

    private final TestReleases releases = new TestReleases();
    private final List<Version> launched = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final Settings settings = Settings.defaults(Locale.US);
    private final Messages messages = Messages.load(Language.EN_US);
    private Predicate<Version> becomesReady = version -> true;
    private Predicate<Version> crashes = version -> false;
    private Runnable onRetry;
    private Integer requestsBeforeWindow;
    private DataDirs dirs;
    private Installer installer;

    @BeforeEach
    void setUp(@TempDir Path root) {
        dirs = new DataDirs(root);
        installer = new Installer(dirs, releases, Os.LINUX, releases.keys.getPublic());
    }

    private int run() {
        StarterFlow.Launcher launcher = (version, onReady) -> {
            launched.add(version);
            if (!becomesReady.test(version)) {
                return StarterFlow.Outcome.FAILED_TO_START;
            }
            onReady.run();
            return crashes.test(version) ? StarterFlow.Outcome.CRASHED : StarterFlow.Outcome.CLOSED;
        };
        var ui = new StarterUi() {
            @Override
            public Progress progress() {
                if (requestsBeforeWindow == null) {
                    requestsBeforeWindow = releases.requests.size();
                }
                return (done, total) -> { };
            }

            @Override
            public boolean askRetry(String message) {
                errors.add(message);
                if (onRetry == null) {
                    return false;
                }
                onRetry.run();
                return true;
            }

            @Override
            public void error(String message) {
                errors.add(message);
            }

            @Override
            public void close() {
            }
        };
        return new StarterFlow(dirs, releases.client(), installer, launcher, ui, messages, settings).run();
    }

    private void install(String version) throws IOException {
        installer.install(releases.publish(version), (done, total) -> { });
    }

    private State state() {
        return State.load(dirs.state());
    }

    @Test
    void first_run_installs_launches_and_blocks_the_game() {
        releases.publish("1.0.0");
        assertEquals(Protocol.EXIT_BLOCK, run());
        assertEquals(List.of(OLD), launched);
        assertEquals(OLD, state().current());
        assertEquals(OLD, state().verified());
        assertTrue(errors.isEmpty());
    }

    @Test
    void the_first_run_shows_a_window_before_asking_the_server() {
        releases.publish("1.0.0");
        run();
        assertEquals(0, requestsBeforeWindow);
    }

    @Test
    void cancelled_download_blocks_the_game() {
        releases.offline = true;
        assertEquals(Protocol.EXIT_BLOCK, run());
        assertTrue(launched.isEmpty());
        assertEquals(1, errors.size());
    }

    @Test
    void download_failure_without_a_message_names_the_error() {
        releases.offline = true;
        releases.offlineMessage = null;
        run();
        assertEquals(List.of(messages.get("starter.downloadFailed", "IOException")), errors);
    }

    @Test
    void download_can_be_retried() {
        releases.publish("1.0.0");
        releases.offline = true;
        onRetry = () -> releases.offline = false;
        assertEquals(Protocol.EXIT_BLOCK, run());
        assertEquals(List.of(OLD), launched);
    }

    @Test
    void unexpected_launcher_error_blocks_the_game() {
        releases.publish("1.0.0");
        becomesReady = version -> {
            throw new IllegalStateException("boom");
        };
        assertEquals(Protocol.EXIT_BLOCK, run());
        assertEquals(1, errors.size());
    }

    @Test
    void second_run_shows_already_running_and_leaves_state_untouched() throws IOException {
        releases.publish("1.0.0");
        try (var held = InstanceLock.acquire(dirs.lock()).orElseThrow()) {
            assertEquals(Protocol.EXIT_BLOCK, run());
        }
        assertTrue(launched.isEmpty());
        assertEquals(List.of(messages.get("starter.alreadyRunning")), errors);
        assertEquals(State.empty(), state());
    }

    @Test
    void applies_a_staged_version() throws IOException {
        install("1.0.0");
        install("1.1.0");
        State.empty().withCurrent(OLD).withVerified(OLD).withStaged(NEW).save(dirs.state());
        run();
        assertEquals(List.of(NEW), launched);
        assertEquals(NEW, state().current());
        assertEquals(OLD, state().previous());
        assertEquals(null, state().staged());
    }

    @Test
    void rolls_back_a_new_version_that_never_became_ready() throws IOException {
        install("1.0.0");
        install("1.1.0");
        State.empty().withCurrent(OLD).withVerified(OLD).withStaged(NEW).save(dirs.state());
        becomesReady = version -> version.equals(OLD);
        run();
        assertEquals(List.of(NEW, OLD), launched);
        assertEquals(OLD, state().current());
        assertEquals(Set.of(NEW), state().bad());
        assertTrue(errors.isEmpty());
    }

    @Test
    void keeps_a_verified_version_that_fails_once() throws IOException {
        install("1.0.0");
        install("1.1.0");
        State.empty().withCurrent(NEW).withPrevious(OLD).withVerified(NEW).save(dirs.state());
        becomesReady = version -> false;
        run();
        assertEquals(List.of(NEW), launched);
        assertEquals(NEW, state().current());
        assertEquals(Set.of(), state().bad());
        assertEquals(List.of(messages.get("starter.startFailed", dirs.logs())), errors);
    }

    @Test
    void reinstalls_when_installed_files_were_tampered_with() throws IOException {
        install("1.0.0");
        State.empty().withCurrent(OLD).withVerified(OLD).save(dirs.state());
        var jar = dirs.version(OLD).resolve("crows-app.jar");
        Files.writeString(jar, "tampered");
        run();
        assertEquals(List.of(OLD), launched);
        assertEquals("app 1.0.0", Files.readString(jar));
    }

    @Test
    void falls_back_to_the_previous_version_when_the_current_one_is_gone() throws IOException {
        install("1.0.0");
        State.empty().withCurrent(NEW).withPrevious(OLD).save(dirs.state());
        releases.offline = true;
        run();
        assertEquals(List.of(OLD), launched);
    }

    @Test
    void a_broken_first_release_is_replaced_by_a_newer_one() throws IOException {
        install("1.0.0");
        State.empty().withCurrent(OLD).save(dirs.state());
        releases.publish("1.1.0");
        becomesReady = version -> version.equals(NEW);
        run();
        assertEquals(List.of(OLD, NEW), launched);
        assertEquals(NEW, state().current());
        assertEquals(Set.of(OLD), state().bad());
        assertTrue(errors.isEmpty());
    }

    @Test
    void a_rolled_back_version_is_kept_when_the_newer_one_fails_too() throws IOException {
        install("1.0.0");
        State.empty().withCurrent(OLD).withVerified(OLD).save(dirs.state());
        releases.publish("1.1.0");
        becomesReady = version -> false;
        run();
        assertEquals(List.of(OLD, NEW), launched);
        assertEquals(OLD, state().current());
        assertEquals(Set.of(NEW), state().bad());
        assertEquals(List.of(messages.get("starter.startFailed", dirs.logs())), errors);
    }

    @Test
    void a_crash_after_the_window_opened_stages_a_newer_version() throws IOException {
        install("1.0.0");
        State.empty().withCurrent(OLD).withVerified(OLD).save(dirs.state());
        releases.publish("1.1.0");
        crashes = version -> true;
        run();
        assertEquals(List.of(OLD), launched);
        assertEquals(NEW, state().staged());
        assertTrue(installer.isIntact(NEW));
        assertTrue(errors.isEmpty());
    }

    @Test
    void the_first_install_skips_versions_marked_bad() {
        releases.publish("1.1.0");
        releases.publish("1.0.0-beta.1");
        State.empty().withBad(Set.of(NEW)).save(dirs.state());
        run();
        assertEquals(List.of(Version.parse("1.0.0-beta.1")), launched);
    }

    @Test
    void a_release_that_needs_a_newer_starter_asks_to_reimport() {
        releases.publish("1.0.0", Protocol.STARTER + 1);
        run();
        assertTrue(launched.isEmpty());
        assertEquals(List.of(messages.get("update.reimport")), errors);
    }

    @Test
    void a_corrupted_state_file_does_not_hide_the_installed_version() throws IOException {
        install("1.0.0");
        Files.writeString(dirs.state(), "current=\\uZZZZ");
        releases.offline = true;
        run();
        assertEquals(List.of(OLD), launched);
        assertTrue(errors.isEmpty());
    }

    @Test
    void unexpected_errors_reach_the_log_file() throws IOException {
        releases.publish("1.0.0");
        becomesReady = version -> {
            throw new IllegalStateException("boom");
        };
        run();
        assertTrue(Files.readString(dirs.logs().resolve("crows.log")).contains("boom"));
    }
}
