package com.birblabs.crows.starter;

import com.birblabs.crows.core.Channel;
import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.State;
import com.birblabs.crows.core.Version;
import com.birblabs.crows.core.update.ChannelClient;
import com.birblabs.crows.core.update.Installer;
import com.birblabs.crows.core.update.Manifest;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

public final class StarterFlow {
    public enum Outcome {
        CLOSED, CRASHED, FAILED_TO_START
    }

    public interface Launcher {
        Outcome run(Version version, Runnable onReady) throws IOException, InterruptedException;
    }

    private final DataDirs dirs;
    private final ChannelClient channels;
    private final Installer installer;
    private final Launcher launcher;
    private final StarterUi ui;
    private final Messages messages;
    private final Settings settings;
    private final StarterLog log;

    public StarterFlow(DataDirs dirs, ChannelClient channels, Installer installer, Launcher launcher, StarterUi ui,
            Messages messages, Settings settings) {
        this.dirs = dirs;
        this.channels = channels;
        this.installer = installer;
        this.launcher = launcher;
        this.ui = ui;
        this.messages = messages;
        this.settings = settings;
        this.log = new StarterLog(dirs);
    }

    public int run() {
        try {
            var lock = InstanceLock.acquire(dirs.lock());
            if (lock.isEmpty()) {
                ui.error(messages.get("starter.alreadyRunning"));
                return Protocol.EXIT_BLOCK;
            }
            try (var held = lock.get()) {
                log.rotate();
                start();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            e.printStackTrace();
            log.error(e);
            ui.error(messages.get("starter.startFailed", dirs.logs()));
        } finally {
            ui.close();
        }
        return Protocol.EXIT_BLOCK;
    }

    private void start() throws IOException, InterruptedException {
        var state = ensureCurrent(applyStaged(State.load(dirs.state())));
        if (state == null) {
            return;
        }
        state.save(dirs.state());
        installer.prune(state);
        var version = state.current();
        switch (launch(version)) {
            case CLOSED -> { }
            case CRASHED -> installNewer(version)
                    .ifPresent(newer -> State.load(dirs.state()).withStaged(newer).save(dirs.state()));
            case FAILED_TO_START -> recover(version);
        }
    }

    private State applyStaged(State state) {
        var staged = state.staged();
        if (staged == null) {
            return state;
        }
        if (state.bad().contains(staged) || !installer.isIntact(staged)) {
            return state.withStaged(null);
        }
        var replaced = staged.equals(state.current()) ? state.previous() : state.current();
        return state.withPrevious(replaced).withCurrent(staged).withStaged(null);
    }

    private State ensureCurrent(State state) {
        if (state.current() != null && installer.isIntact(state.current())) {
            return state;
        }
        if (state.previous() != null && installer.isIntact(state.previous())) {
            return state.withCurrent(state.previous()).withPrevious(null);
        }
        var found = installer.newestIntact(state.bad());
        if (found.isPresent()) {
            return state.withCurrent(found.get()).withPrevious(null);
        }
        return download(state);
    }

    private State download(State state) {
        while (true) {
            try {
                var progress = ui.progress();
                var manifest = firstRelease(state.bad());
                if (manifest.minStarter() > Protocol.STARTER) {
                    ui.error(messages.get("update.reimport"));
                    return null;
                }
                installer.install(manifest, progress);
                return state.withCurrent(manifest.version()).withPrevious(null);
            } catch (IOException e) {
                log.error(e);
                if (!ui.askRetry(messages.get("starter.downloadFailed",
                        Objects.requireNonNullElse(e.getMessage(), e.getClass().getSimpleName())))) {
                    return null;
                }
            }
        }
    }

    private Manifest firstRelease(Set<Version> bad) throws IOException {
        Predicate<Manifest> compatible = manifest -> manifest.minStarter() <= Protocol.STARTER;
        var channel = settings.channel();
        var found = channels.firstInstall(channel, compatible.and(manifest -> !bad.contains(manifest.version())));
        if (found.isEmpty()) {
            found = channels.firstInstall(channel, compatible);
        }
        if (found.isEmpty()) {
            found = channels.firstInstall(channel);
        }
        return found.orElseThrow(() -> new FileNotFoundException("No release available"));
    }

    private Optional<Version> installNewer(Version failed) {
        var selected = settings.channel();
        Channel widest = failed.channel().compareTo(selected) > 0 ? failed.channel() : selected;
        var bad = State.load(dirs.state()).bad();
        try {
            var newer = channels.latest(widest, manifest -> manifest.minStarter() <= Protocol.STARTER
                    && !bad.contains(manifest.version())
                    && manifest.version().compareTo(failed) > 0);
            if (newer.isEmpty()) {
                return Optional.empty();
            }
            installer.install(newer.get(), ui.progress());
            return Optional.of(newer.get().version());
        } catch (IOException e) {
            log.error(e);
            return Optional.empty();
        }
    }

    private Outcome launch(Version version) throws IOException, InterruptedException {
        ui.close();
        return launcher.run(version,
                () -> State.load(dirs.state()).withVerified(version).save(dirs.state()));
    }

    private void recover(Version failed) throws IOException, InterruptedException {
        var state = State.load(dirs.state());
        var previous = state.previous();
        if (!failed.equals(state.verified()) && previous != null && installer.isIntact(previous)) {
            withBad(state, failed).withCurrent(previous).withPrevious(null).save(dirs.state());
            if (launch(previous) != Outcome.FAILED_TO_START) {
                return;
            }
            failed = previous;
        }
        var newer = installNewer(failed);
        if (newer.isPresent()) {
            state = State.load(dirs.state());
            var fallback = failed.equals(state.verified()) ? failed : null;
            var updated = fallback == null ? withBad(state, failed) : state;
            updated.withCurrent(newer.get()).withPrevious(fallback).save(dirs.state());
            if (launch(newer.get()) != Outcome.FAILED_TO_START) {
                return;
            }
            if (fallback != null) {
                withBad(State.load(dirs.state()), newer.get()).withCurrent(fallback).withPrevious(null)
                        .save(dirs.state());
            }
        }
        ui.error(messages.get("starter.startFailed", dirs.logs()));
    }

    private static State withBad(State state, Version version) {
        var bad = new HashSet<>(state.bad());
        bad.add(version);
        return state.withBad(bad);
    }
}
