package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.birblabs.crows.core.Os;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Changes the content of an instance all at once: every download happens first, what will be touched is
 * copied aside, and a failure puts it back. The last change stays undoable.
 */
public final class Changes {
    private static final String RECORD = ".pw.toml";

    private final Path undoRoot;
    private final ModrinthClient client;
    private final Predicate<Instance> running;

    public Changes(Path undoRoot, ModrinthClient client, Predicate<Instance> running) {
        this.undoRoot = undoRoot;
        this.client = client;
        this.running = running;
    }

    public void apply(Instance instance, ContentKind kind, List<Change> changes, String label) {
        refuseWhileRunning(instance);
        var slot = slot(instance);
        var staging = slot.resolve("staging");
        var pending = slot.resolve("new");
        try {
            Trees.delete(staging);
            Trees.delete(pending);
            Files.createDirectories(staging);
            var target = new LinkedHashMap<Path, Path>();
            for (var change : changes) {
                plan(target, instance.folder(kind), change, staging);
            }
            refuseWhileRunning(instance);
            swap(instance.gameDir(), target, pending, label);
            Trees.delete(slot.resolve("last"));
            AtomicFiles.move(pending, slot.resolve("last"));
        } catch (IOException e) {
            throw failure(e);
        } finally {
            discard(staging);
            discard(pending);
        }
    }

    public Optional<String> undoable(Instance instance) {
        return Journal.read(slot(instance).resolve("last")).map(Journal::label);
    }

    public void undo(Instance instance) {
        refuseWhileRunning(instance);
        var slot = slot(instance);
        var last = slot.resolve("last");
        var journal = Journal.read(last);
        if (journal.isEmpty()) {
            return;
        }
        var pending = slot.resolve("new");
        try {
            var target = new LinkedHashMap<Path, Path>();
            for (var entry : journal.get().entries()) {
                var path = instance.gameDir().resolve(entry.path());
                var now = Trees.exists(path) ? Trees.digest(path) : null;
                if (!Objects.equals(now, entry.after())) {
                    throw new ModrinthException("undo_conflict");
                }
                target.put(path, entry.backup() == null ? null : last.resolve(entry.backup()));
            }
            Trees.delete(pending);
            swap(instance.gameDir(), target, pending, journal.get().label());
            Trees.delete(last);
        } catch (IOException e) {
            throw failure(e);
        } finally {
            discard(pending);
        }
    }

    public void lock(Instance instance, ContentKind kind, Installed target, boolean locked) {
        var record = target.record().orElseThrow();
        record.setLocked(locked);
        try {
            var file = target.recordFile().isPresent()
                    ? target.recordFile().get()
                    : freeRecord(instance.folder(kind).resolve(".index"), SafeName.check(record.slug()), Map.of());
            createParent(file);
            var temporary = Files.createTempFile(file.getParent(), "record", ".part");
            Files.writeString(temporary, record.toToml());
            AtomicFiles.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw failure(e);
        }
    }

    // The target maps every path to touch to what it must hold, or null to remove it.
    private void plan(Map<Path, Path> target, Path folder, Change change, Path staging) throws IOException {
        switch (change) {
            case Change.Remove(var installed) -> remove(target, installed);
            case Change.Toggle(var installed, var enabled) -> {
                if (installed.enabled() != enabled) {
                    rename(target, installed, enabled, staging);
                    keepIdentified(target, folder, installed, staging);
                }
            }
            case Change.Put(var item) -> {
                if (item.action() == InstallPlan.Action.ENABLE) {
                    rename(target, item.current().orElseThrow(), true, staging);
                } else {
                    put(target, folder, item, staging);
                }
            }
        }
    }

    private void put(Map<Path, Path> target, Path folder, InstallPlan.Item item, Path staging) throws IOException {
        var name = SafeName.check(item.version().file().filename());
        var slug = SafeName.check(item.project().slug());
        var record = ModRecord.modrinth(item.project(), item.version(), name);
        var enabled = item.current().map(Installed::enabled).orElse(true);
        if (item.current().isPresent()) {
            item.current().get().record().ifPresent(old -> record.setLocked(old.locked()));
            remove(target, item.current().get());
        }
        var download = staging.resolve(UUID.randomUUID().toString());
        client.download(item.version().file(), download);

        // Whatever already holds this name is replaced, so two records never claim one file.
        var index = folder.resolve(".index");
        target.put(folder.resolve(name), null);
        target.put(folder.resolve(name + Installed.DISABLED), null);
        for (var holder : recordsFor(index, name)) {
            target.put(holder, null);
        }
        target.put(folder.resolve(enabled ? name : name + Installed.DISABLED), download);
        var toml = staging.resolve(UUID.randomUUID().toString());
        Files.writeString(toml, record.toToml());
        target.put(freeRecord(index, slug, target), toml);
    }

    // A record recognised by its sum is written down the first time the file is changed.
    private static void keepIdentified(Map<Path, Path> target, Path folder, Installed installed, Path staging)
            throws IOException {
        if (installed.record().isEmpty() || installed.recordFile().isPresent()) {
            return;
        }
        var record = installed.record().get();
        var toml = staging.resolve(UUID.randomUUID().toString());
        Files.writeString(toml, record.toToml());
        target.put(freeRecord(folder.resolve(".index"), SafeName.check(record.slug()), target), toml);
    }

    private static void remove(Map<Path, Path> target, Installed installed) {
        target.put(installed.file(), null);
        installed.recordFile().ifPresent(file -> target.put(file, null));
    }

    private static void rename(Map<Path, Path> target, Installed installed, boolean enabled, Path staging)
            throws IOException {
        var name = enabled ? installed.filename() : installed.filename() + Installed.DISABLED;
        var copy = staging.resolve(UUID.randomUUID().toString());
        Trees.copy(installed.file(), copy);
        target.put(installed.file(), null);
        target.put(installed.file().resolveSibling(name), copy);
    }

    private static List<Path> recordsFor(Path index, String filename) throws IOException {
        if (!Files.isDirectory(index)) {
            return List.of();
        }
        try (var files = Files.list(index)) {
            return files.filter(file -> file.getFileName().toString().endsWith(RECORD)
                            && ModRecord.read(file).filter(record -> record.filename().equals(filename)).isPresent())
                    .toList();
        }
    }

    private static Path freeRecord(Path index, String slug, Map<Path, Path> target) {
        var file = index.resolve(slug + RECORD);
        for (var number = 2; Files.exists(file) && !target.containsKey(file); number++) {
            file = index.resolve(slug + "-" + number + RECORD);
        }
        return file;
    }

    private static void swap(Path gameDir, Map<Path, Path> target, Path backups, String label) throws IOException {
        Files.createDirectories(backups);
        var saved = new LinkedHashMap<Path, Path>();
        for (var path : target.keySet()) {
            Path backup = null;
            if (Trees.exists(path)) {
                backup = backups.resolve(Integer.toString(saved.size()));
                Trees.copy(path, backup);
            }
            saved.put(path, backup);
        }
        try {
            // Removals come first: on Windows two names that differ only in case are one file.
            for (var path : target.keySet()) {
                Trees.delete(path);
            }
            for (var entry : target.entrySet()) {
                if (entry.getValue() != null) {
                    createParent(entry.getKey());
                    Trees.copy(entry.getValue(), entry.getKey());
                }
            }
            var entries = new ArrayList<Journal.Entry>();
            for (var entry : saved.entrySet()) {
                var path = entry.getKey();
                entries.add(new Journal.Entry(
                        gameDir.relativize(path).toString().replace('\\', '/'),
                        entry.getValue() == null ? null : entry.getValue().getFileName().toString(),
                        Trees.exists(path) ? Trees.digest(path) : null));
            }
            new Journal(label, entries).write(backups);
        } catch (IOException e) {
            restore(saved, backups, e);
            throw e;
        }
    }

    private static void restore(Map<Path, Path> saved, Path backups, IOException cause) {
        var complete = true;
        for (var entry : saved.entrySet()) {
            var path = entry.getKey();
            var backup = entry.getValue();
            try {
                if (backup == null) {
                    Trees.delete(path);
                } else if (!Trees.exists(path) || !Trees.digest(path).equals(Trees.digest(backup))) {
                    Trees.delete(path);
                    Trees.copy(backup, path);
                }
            } catch (IOException e) {
                cause.addSuppressed(e);
                complete = false;
            }
        }
        if (!complete) {
            // The copies are all that is left of these files, so they are not thrown away.
            try {
                AtomicFiles.move(backups, backups.resolveSibling("failed-" + UUID.randomUUID()));
            } catch (IOException e) {
                cause.addSuppressed(e);
            }
        }
    }

    private static void createParent(Path file) throws IOException {
        var parent = file.getParent();
        Files.createDirectories(parent);
        if (Os.current() == Os.WINDOWS && parent.getFileName().toString().equals(".index")) {
            Files.setAttribute(parent, "dos:hidden", true);
        }
    }

    private void refuseWhileRunning(Instance instance) {
        if (running.test(instance)) {
            throw new ModrinthException("instance_running");
        }
    }

    private Path slot(Instance instance) {
        try {
            var path = instance.root().toAbsolutePath().normalize().toString();
            return undoRoot.resolve(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(path.getBytes(StandardCharsets.UTF_8))));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void discard(Path folder) {
        try {
            Trees.delete(folder);
        } catch (IOException e) {
            // Leftovers are cleared before the next change.
        }
    }

    // Windows refuses to touch a file the running game holds open.
    private static ModrinthException failure(IOException e) {
        var held = Os.current() == Os.WINDOWS
                && (e instanceof AccessDeniedException || e.getClass() == FileSystemException.class);
        return new ModrinthException(held ? "instance_running" : "disk_error", e);
    }
}
