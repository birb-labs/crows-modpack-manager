package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.birblabs.crows.core.Os;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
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
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String RECORD = ".pw.toml";
    private static final String PENDING = "new";

    /** One change and the folder it belongs to, none for a plain file. */
    public record Step(ContentKind kind, Change change) {
        // A dependency may be of another type than what was asked for, and goes to that type's folder.
        public Step {
            if (change instanceof Change.Put put) {
                kind = put.item().current().flatMap(ContentKind::of)
                        .or(() -> Optional.ofNullable(put.item().kind()))
                        .orElse(kind);
            }
        }

        public Step(Change.Write write) {
            this(null, write);
        }
    }

    private interface Work {
        void run(Path slot) throws IOException;
    }

    private final Object swapping = new Object();

    private final Path undoRoot;
    private final ModrinthClient client;
    private final Predicate<Instance> running;
    Runnable step = () -> {};

    public Changes(Path undoRoot, ModrinthClient client, Predicate<Instance> running) {
        this.undoRoot = undoRoot;
        this.client = client;
        this.running = running;
    }

    public void apply(Instance instance, ContentKind kind, List<Change> changes, String label) {
        apply(instance, changes.stream().map(change -> new Step(kind, change)).toList(), label);
    }

    public void apply(Instance instance, List<Step> steps, String label) {
        refuseWhileRunning(instance);
        recover(instance);
        var staging = slot(instance).resolve("staging");
        try {
            Trees.delete(staging);
            Files.createDirectories(staging);
            verify(instance, steps);
            var target = new LinkedHashMap<Path, Path>();
            for (var step : steps) {
                plan(target, instance, step, staging);
            }
            refuseWhileRunning(instance);
            exclusively(instance, slot -> {
                // Downloads take a while, and Prism may have been busy in the meantime.
                verify(instance, steps);
                swap(instance.gameDir(), target, label, slot, true);
            });
        } catch (IOException | UncheckedIOException e) {
            throw failure(e);
        } finally {
            discard(staging);
        }
    }

    /** Takes back a change that a crash or a kill left halfway. */
    public void recover(Instance instance) {
        if (Files.isDirectory(slot(instance).resolve(PENDING)) && !running.test(instance)) {
            exclusively(instance, slot -> rollback(instance.gameDir(), slot.resolve(PENDING)));
        }
    }

    /** Returns once no file of any instance is being replaced. */
    public void awaitIdle() {
        synchronized (swapping) {
            // Holding the monitor is the whole point.
        }
    }

    public Optional<String> undoable(Instance instance) {
        return Journal.read(slot(instance).resolve("last")).map(Journal::label);
    }

    public void undo(Instance instance) {
        refuseWhileRunning(instance);
        recover(instance);
        exclusively(instance, slot -> {
            var last = slot.resolve("last");
            var journal = Journal.read(last);
            if (journal.isEmpty()) {
                return;
            }
            var target = new LinkedHashMap<Path, Path>();
            var notes = slot.resolve("notes");
            for (var entry : journal.get().entries()) {
                var path = resolve(instance.gameDir(), entry.path());
                var backup = entry.backup() == null ? null : last.resolve(entry.backup());
                if (entry.path().equals(History.ORGANIZE)) {
                    target.put(path, keepingNotes(path, backup, notes));
                    continue;
                }
                if (!Objects.equals(digest(path), entry.after())) {
                    throw new ModrinthException("undo_conflict");
                }
                target.put(path, backup);
            }
            try {
                swap(instance.gameDir(), target, journal.get().label(), slot, false);
            } finally {
                Files.deleteIfExists(notes);
            }
        });
    }

    // Notes are no part of a change, so taking one back leaves them as they are now.
    private static Path keepingNotes(Path now, Path before, Path into) throws IOException {
        if (!Files.isRegularFile(now)) {
            return before;
        }
        try {
            var current = GSON.fromJson(Files.readString(now), Organization.class);
            var older = before == null
                    ? Organization.empty()
                    : GSON.fromJson(Files.readString(before), Organization.class);
            var merged = older.annotatedLike(current);
            // Untouched annotations leave the older copy byte for byte; with no file before, that is none.
            if (merged.equals(older)) {
                return before;
            }
            Files.writeString(into, GSON.toJson(merged));
            return into;
        } catch (RuntimeException e) {
            // One of the two cannot be read, so the older one goes back as it is.
            return before;
        }
    }

    public void lock(Instance instance, ContentKind kind, Installed target, boolean locked) {
        exclusively(instance, slot -> {
            var folder = instance.folder(kind);
            unchanged(folder, target);
            var record = target.recordFile().flatMap(ModRecord::read).orElseGet(() -> target.record().orElseThrow());
            var file = target.recordFile().isPresent()
                    ? target.recordFile().get()
                    : freeRecord(folder.resolve(".index"), SafeName.check(record.slug()), Map.of());
            var before = digest(file);
            record.setLocked(locked);
            createParent(file);
            var temporary = Files.createTempFile(file.getParent(), "record", ".part");
            Files.writeString(temporary, record.toToml());
            AtomicFiles.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            if (before != null) {
                acknowledge(instance.gameDir(), slot.resolve("last"), file, before, digest(file));
            }
        });
    }

    // A lock is the program's own edit, so undo must not take it for an outside change.
    private static void acknowledge(Path gameDir, Path last, Path file, String before, String after)
            throws IOException {
        var journal = Journal.read(last);
        if (journal.isEmpty()) {
            return;
        }
        var path = relative(gameDir, file);
        new Journal(journal.get().label(), journal.get().entries().stream()
                .map(entry -> entry.path().equals(path) && before.equals(entry.after())
                        ? new Journal.Entry(path, entry.backup(), after)
                        : entry)
                .toList()).write(last);
    }

    // What the user acted on must still be what is on disk.
    private static void verify(Instance instance, List<Step> steps) throws IOException {
        for (var step : steps) {
            switch (step.change()) {
                case Change.Remove(var installed) -> unchanged(instance.folder(step.kind()), installed);
                case Change.Toggle(var installed, var enabled) ->
                        unchanged(instance.folder(step.kind()), installed);
                case Change.Put put -> {
                    var item = put.item();
                    var folder = instance.folder(step.kind());
                    if (item.action() != InstallPlan.Action.ENABLE && put.local().isEmpty()
                            && item.version().file().url().isEmpty()) {
                        throw new ModrinthException("blocked");
                    }
                    if (item.current().isPresent()) {
                        unchanged(folder, item.current().get());
                    } else if (holds(folder, item.project().ref())) {
                        throw new ModrinthException("changed_outside");
                    }
                }
                case Change.Write write -> {
                    if (!writable(instance, write.file())) {
                        throw new ModrinthException("disk_error");
                    }
                }
            }
        }
    }

    // A path from a history or a linked folder must not lead a write out of the instance.
    static boolean writable(Instance instance, Path file) throws IOException {
        var root = instance.root().toAbsolutePath().normalize();
        var target = file.toAbsolutePath().normalize();
        if (!target.startsWith(root) || Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        var existing = target.getParent();
        while (!Files.exists(existing)) {
            existing = existing.getParent();
        }
        var real = existing.toRealPath();
        return Files.isDirectory(real)
                && (real.startsWith(root.toRealPath()) || real.startsWith(instance.gameDir().toRealPath()));
    }

    private static void unchanged(Path folder, Installed listed) throws IOException {
        var same = listed.recordFile().isPresent()
                ? ModRecord.read(listed.recordFile().get()).map(ModRecord::toToml)
                        .equals(listed.record().map(ModRecord::toToml))
                : recordsFor(folder.resolve(".index"), listed.filename()).isEmpty();
        if (!same || !Trees.exists(listed.file())) {
            throw new ModrinthException("changed_outside");
        }
    }

    private static boolean holds(Path folder, ProjectRef project) throws IOException {
        var index = folder.resolve(".index");
        if (!Files.isDirectory(index)) {
            return false;
        }
        try (var files = Files.list(index)) {
            return files.filter(file -> file.getFileName().toString().endsWith(RECORD))
                    .flatMap(file -> ModRecord.read(file).stream())
                    .filter(record -> record.ref().equals(project))
                    .anyMatch(record -> Files.exists(folder.resolve(record.filename()))
                            || Files.exists(folder.resolve(record.filename() + Installed.DISABLED)));
        }
    }

    private static String relative(Path gameDir, Path path) {
        return gameDir.relativize(path).toString().replace('\\', '/');
    }

    // The game folder may be a link, so ".." is dropped from the text and not followed on disk.
    private static Path resolve(Path gameDir, String path) {
        return gameDir.resolve(path).normalize();
    }

    // The target maps every path to touch to what it must hold, or null to remove it.
    private void plan(Map<Path, Path> target, Instance instance, Step step, Path staging) throws IOException {
        var folder = step.kind() == null ? null : instance.folder(step.kind());
        switch (step.change()) {
            case Change.Remove(var installed) -> {
                var twin = twin(installed);
                if (Trees.exists(twin) && !(target.containsKey(twin) && target.get(twin) == null)) {
                    target.put(installed.file(), null);
                } else {
                    remove(target, installed);
                }
            }
            case Change.Toggle(var installed, var enabled) -> {
                if (installed.enabled() != enabled) {
                    rename(target, installed, enabled, staging);
                    keepIdentified(target, folder, installed, staging);
                }
            }
            case Change.Put put -> {
                if (put.item().action() == InstallPlan.Action.ENABLE) {
                    rename(target, put.item().current().orElseThrow(), true, staging);
                } else {
                    put(target, folder, put, staging);
                }
            }
            case Change.Write write -> {
                var content = staging.resolve(UUID.randomUUID().toString());
                write.content().writeTo(content);
                target.put(write.file().toAbsolutePath().normalize(), content);
            }
        }
    }

    private void put(Map<Path, Path> target, Path folder, Change.Put put, Path staging) throws IOException {
        var item = put.item();
        var name = SafeName.check(put.record().map(ModRecord::filename)
                .orElseGet(() -> item.version().file().filename()));
        var slug = SafeName.check(put.record().map(ModRecord::slug).orElseGet(() -> item.project().slug()));
        var record = put.record().orElseGet(() -> ModRecord.of(item.project(), item.version(), name));
        var enabled = put.enabled().orElseGet(() -> item.current().map(Installed::enabled).orElse(true));
        if (item.current().isPresent()) {
            if (put.record().isEmpty()) {
                item.current().get().record().ifPresent(old -> record.setLocked(old.locked()));
            }
            remove(target, item.current().get());
        }
        var download = staging.resolve(UUID.randomUUID().toString());
        if (put.local().isPresent()) {
            copy(put.local().get(), item.version().file(), download);
        } else {
            client.download(item.version().file(), download);
        }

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

    // The copy is checked, so a file that changed after it was picked is not installed.
    private static void copy(Path local, FileRef file, Path target) throws IOException {
        Files.copy(local, target);
        var same = file.hash().isEmpty()
                ? Files.size(target) == file.size()
                : Sums.of(target, file.hashFormat()).equalsIgnoreCase(file.hash());
        if (!same) {
            throw new ModrinthException("bad_download");
        }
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
        var destination = installed.file().resolveSibling(name);
        var leaving = target.containsKey(destination) && target.get(destination) == null;
        if (!leaving && Trees.exists(destination)
                && !Trees.digest(destination).equals(Trees.digest(installed.file()))) {
            throw new ModrinthException("name_taken");
        }
        var copy = staging.resolve(UUID.randomUUID().toString());
        Trees.copy(installed.file(), copy);
        target.put(installed.file(), null);
        target.put(destination, copy);
    }

    // An enabled and a disabled file of one name share one record.
    private static Path twin(Installed installed) {
        var name = installed.enabled() ? installed.filename() + Installed.DISABLED : installed.filename();
        return installed.file().resolveSibling(name);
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

    // The journal is on disk before the first file is touched, so a kill at any point can be taken back.
    private void swap(Path gameDir, Map<Path, Path> target, String label, Path slot, boolean undoable)
            throws IOException {
        var pending = slot.resolve(PENDING);
        rollback(gameDir, pending);
        Files.createDirectories(pending);
        var entries = new ArrayList<Journal.Entry>();
        var saved = 0;
        for (var change : target.entrySet()) {
            var path = change.getKey();
            String backup = null;
            if (Trees.exists(path)) {
                backup = Integer.toString(saved++);
                Trees.copy(path, pending.resolve(backup));
            }
            entries.add(new Journal.Entry(relative(gameDir, path), backup,
                    change.getValue() == null ? null : Trees.digest(change.getValue())));
        }
        new Journal(label, entries).write(pending);
        var done = false;
        try {
            // Removals come first: on Windows two names that differ only in case are one file.
            var number = 0;
            for (var path : target.keySet()) {
                Trees.remove(path, aside(path, number++));
                step.run();
            }
            number = 0;
            for (var change : target.entrySet()) {
                var path = change.getKey();
                if (change.getValue() != null) {
                    createParent(path);
                    Trees.place(change.getValue(), path, part(path, number));
                    step.run();
                }
                number++;
            }
            var last = slot.resolve("last");
            if (undoable) {
                Trees.delete(last);
                AtomicFiles.move(pending, last);
            } else {
                Journal.delete(pending);
                discard(last);
                discard(pending);
            }
            done = true;
        } finally {
            if (!done) {
                rollback(gameDir, pending);
            }
        }
    }

    // Puts back what an unfinished change had touched. What someone else changed meanwhile is left alone.
    private static void rollback(Path gameDir, Path pending) throws IOException {
        if (!Trees.exists(pending)) {
            return;
        }
        var journal = Journal.read(pending);
        if (journal.isEmpty()) {
            if (Journal.exists(pending)) {
                setAside(pending);
            } else {
                // Without a journal nothing was touched yet.
                Trees.delete(pending);
            }
            return;
        }
        var entries = journal.get().entries();
        var complete = true;
        for (var number = 0; number < entries.size(); number++) {
            var entry = entries.get(number);
            var path = resolve(gameDir, entry.path());
            try {
                Trees.delete(part(path, number));
                Trees.delete(aside(path, number));
                var now = digest(path);
                if (now != null && now.equals(entry.after()) && !now.equals(before(pending, entry))) {
                    Trees.remove(path, aside(path, number));
                }
            } catch (IOException | UncheckedIOException e) {
                complete = false;
            }
        }
        for (var number = 0; number < entries.size(); number++) {
            var entry = entries.get(number);
            var path = resolve(gameDir, entry.path());
            try {
                var now = digest(path);
                if (Objects.equals(now, before(pending, entry))) {
                    continue;
                }
                if (now == null) {
                    createParent(path);
                    Trees.place(pending.resolve(entry.backup()), path, part(path, number));
                } else {
                    complete = false;
                }
            } catch (IOException | UncheckedIOException e) {
                complete = false;
            }
        }
        if (complete) {
            Trees.delete(pending);
        } else {
            setAside(pending);
        }
    }

    // The copies are all that is left of these files, so they are not thrown away.
    private static void setAside(Path pending) throws IOException {
        AtomicFiles.move(pending, pending.resolveSibling("failed-" + UUID.randomUUID()));
    }

    private static String before(Path pending, Journal.Entry entry) throws IOException {
        return entry.backup() == null ? null : Trees.digest(pending.resolve(entry.backup()));
    }

    private static String digest(Path path) throws IOException {
        return Trees.exists(path) ? Trees.digest(path) : null;
    }

    private static Path part(Path path, int number) {
        return path.resolveSibling(".crows-" + number + ".part");
    }

    private static Path aside(Path path, int number) {
        return path.resolveSibling(".crows-" + number + ".old");
    }

    // One writer at a time, also across two copies of the program: a recovery must not undo a change in progress.
    private void exclusively(Instance instance, Work work) {
        var slot = slot(instance);
        synchronized (swapping) {
            try {
                Files.createDirectories(slot);
                try (var channel = FileChannel.open(slot.resolve("lock"), StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE); var held = channel.lock()) {
                    work.run(slot);
                }
            } catch (IOException | UncheckedIOException e) {
                throw failure(e);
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
    private static ModrinthException failure(Exception e) {
        var cause = e instanceof UncheckedIOException unchecked ? unchecked.getCause() : e;
        var held = Os.current() == Os.WINDOWS
                && (cause instanceof AccessDeniedException || cause.getClass() == FileSystemException.class);
        return new ModrinthException(held ? "instance_running" : "disk_error", e);
    }
}
