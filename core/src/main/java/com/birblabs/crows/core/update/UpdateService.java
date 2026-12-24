package com.birblabs.crows.core.update;

import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.State;
import com.birblabs.crows.core.Version;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

public final class UpdateService {
    private final ChannelClient channels;
    private final Installer installer;
    private final Path stateFile;

    public UpdateService(ChannelClient channels, Installer installer, Path stateFile) {
        this.channels = channels;
        this.installer = installer;
        this.stateFile = stateFile;
    }

    public UpdateResult checkOnStartup(Version running, Settings settings) {
        if (!settings.autoUpdate() && !settings.notifications()) {
            return new UpdateResult.Skipped();
        }
        return check(running, settings, settings.notifications());
    }

    public UpdateResult checkNow(Version running, Settings settings) {
        return check(running, settings, true);
    }

    public synchronized UpdateResult download(Manifest manifest, Progress progress) {
        return needsNewStarter(manifest)
                ? new UpdateResult.Reimport(manifest)
                : stage(manifest, progress, true);
    }

    private synchronized UpdateResult check(Version running, Settings settings, boolean notifyUser) {
        Manifest latest;
        try {
            latest = channels.latest(settings.channel()).orElse(null);
        } catch (ManifestException e) {
            return new UpdateResult.Failed(e.getMessage());
        } catch (IOException e) {
            return new UpdateResult.Offline();
        }
        if (latest == null || latest.version().compareTo(running) <= 0
                || State.load(stateFile).bad().contains(latest.version())) {
            return new UpdateResult.UpToDate();
        }
        if (needsNewStarter(latest)) {
            return new UpdateResult.Reimport(latest);
        }
        return settings.autoUpdate()
                ? stage(latest, (done, total) -> { }, notifyUser)
                : new UpdateResult.Available(latest);
    }

    private static boolean needsNewStarter(Manifest manifest) {
        return manifest.minStarter() > Protocol.STARTER;
    }

    private UpdateResult stage(Manifest manifest, Progress progress, boolean notifyUser) {
        try {
            if (!installer.isIntact(manifest.version())) {
                installer.install(manifest, progress);
            }
            State.load(stateFile).withStaged(manifest.version()).save(stateFile);
            return new UpdateResult.Downloaded(manifest, notifyUser);
        } catch (IOException | UncheckedIOException e) {
            return new UpdateResult.Failed(e.getMessage());
        }
    }
}
