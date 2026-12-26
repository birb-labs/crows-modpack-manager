package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.TreeWalk;

/**
 * Points an instance can be taken back to, kept in a git repository inside its folder. A point holds what
 * is installed as records, the settings, and whole only the files no site knows.
 */
public final class History {
    public static final String FOLDER = "crows-history";

    /** Path of the organisation file, seen from the game folder like every other path of a point. */
    public static final String ORGANIZE = "../" + Organization.FILE;

    public enum Kind { START, CHANGE, OTHER, NAMED, UNDO, RESTORE }

    public record Point(String id, Kind kind, String detail, Instant at) {}

    /** One installed file; blob is set when the file itself is kept. */
    public record Item(ContentKind kind, String filename, boolean enabled, String record, String slug, String blob,
            long size) {
        public Optional<ModRecord> recorded() {
            return record == null ? Optional.empty() : ModRecord.parse(record, slug);
        }
    }

    public record Snapshot(String minecraft, String loader, String loaderVersion, List<Item> items,
            Map<String, String> files) {}

    private static final long KEPT_LIMIT = 64L * 1024 * 1024;
    private static final long CONFIG_LIMIT = 2L * 1024 * 1024;
    private static final String STATE = "state.json";
    private static final String CACHE = "crows-cache.json";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    // What was found out about a file, so an unchanged one is neither hashed nor asked about again.
    private record Seen(long size, long modified, String record, String slug, String blob) {}

    private record Found(Snapshot snapshot, Map<String, Path> blobs) {}

    private final Planner planner;

    public History(Planner planner) {
        this.planner = planner;
    }

    public Snapshot current(Instance instance) {
        try {
            return scan(instance).snapshot();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Makes a point when something differs from the last one; a named one is made regardless. */
    public synchronized Optional<Point> save(Instance instance, Kind kind, String detail) {
        try (var repository = open(instance)) {
            if (!repository.getObjectDatabase().exists()) {
                repository.create(true);
            }
            var found = scan(instance);
            try (var inserter = repository.newObjectInserter(); var walk = new RevWalk(repository)) {
                var tree = write(inserter, found);
                var head = repository.resolve(Constants.HEAD);
                if (head != null && kind != Kind.NAMED && walk.parseCommit(head).getTree().equals(tree)) {
                    return Optional.empty();
                }
                var commit = new CommitBuilder();
                commit.setTreeId(tree);
                if (head != null) {
                    commit.setParentId(head);
                }
                var author = new PersonIdent("Crow's Modpack Manager", "");
                commit.setAuthor(author);
                commit.setCommitter(author);
                commit.setMessage(kind.name() + "\n" + detail);
                var id = inserter.insert(commit);
                inserter.flush();
                var update = repository.updateRef(Constants.HEAD);
                update.setNewObjectId(id);
                update.setExpectedOldObjectId(head == null ? ObjectId.zeroId() : head);
                var result = update.update();
                if (result != RefUpdate.Result.NEW && result != RefUpdate.Result.FAST_FORWARD) {
                    throw new IOException("history not updated: " + result);
                }
                return Optional.of(point(walk.parseCommit(id)));
            }
        } catch (IOException e) {
            throw new ModrinthException("history_error", e);
        }
    }

    /** Newest first. */
    public List<Point> points(Instance instance) {
        try (var repository = open(instance)) {
            var points = new ArrayList<Point>();
            var head = repository.resolve(Constants.HEAD);
            if (head == null) {
                return points;
            }
            try (var walk = new RevWalk(repository)) {
                walk.markStart(walk.parseCommit(head));
                walk.forEach(commit -> points.add(point(commit)));
            }
            return points;
        } catch (IOException e) {
            throw new ModrinthException("history_error", e);
        }
    }

    public Snapshot read(Instance instance, String id) {
        try (var repository = open(instance); var walk = new RevWalk(repository)) {
            var tree = walk.parseCommit(ObjectId.fromString(id)).getTree();
            try (var found = TreeWalk.forPath(repository, STATE, tree)) {
                var json = new String(repository.open(found.getObjectId(0)).getBytes(), StandardCharsets.UTF_8);
                return GSON.fromJson(json, Snapshot.class);
            }
        } catch (IOException | IllegalArgumentException | JsonParseException e) {
            throw new ModrinthException("history_error", e);
        }
    }

    public byte[] blob(Instance instance, String id) {
        try (var repository = open(instance)) {
            return repository.open(ObjectId.fromString(id), Constants.OBJ_BLOB).getBytes();
        } catch (IOException | IllegalArgumentException e) {
            throw new ModrinthException("history_error", e);
        }
    }

    private static Repository open(Instance instance) throws IOException {
        var folder = instance.root().resolve(FOLDER);
        if (Files.exists(folder) && !Files.isDirectory(folder)) {
            throw new IOException("not a repository: " + folder);
        }
        return new FileRepositoryBuilder().setGitDir(folder.toFile()).setBare().build();
    }

    private static Point point(RevCommit commit) {
        var message = commit.getFullMessage();
        var split = message.indexOf('\n');
        Kind kind;
        try {
            kind = Kind.valueOf(split < 0 ? message : message.substring(0, split));
        } catch (IllegalArgumentException e) {
            kind = Kind.OTHER;
        }
        return new Point(commit.getName(), kind, split < 0 ? "" : message.substring(split + 1),
                commit.getCommitterIdent().getWhenAsInstant());
    }

    private static ObjectId write(ObjectInserter inserter, Found found) throws IOException {
        var paths = new TreeMap<String, ObjectId>();
        var snapshot = found.snapshot();
        for (var item : snapshot.items()) {
            if (item.blob() != null) {
                var path = "kept/" + item.kind().name() + "/" + item.filename() + (item.enabled() ? "" : ".off");
                paths.put(path, store(inserter, found.blobs().get(item.blob())));
            }
        }
        for (var file : snapshot.files().entrySet()) {
            var path = file.getKey().equals(ORGANIZE) ? "organize.json" : "files/" + file.getKey();
            paths.put(path, store(inserter, found.blobs().get(file.getValue())));
        }
        paths.put(STATE, inserter.insert(Constants.OBJ_BLOB, GSON.toJson(snapshot).getBytes(StandardCharsets.UTF_8)));

        var index = DirCache.newInCore();
        var builder = index.builder();
        paths.forEach((path, id) -> {
            var entry = new DirCacheEntry(path);
            entry.setFileMode(FileMode.REGULAR_FILE);
            entry.setObjectId(id);
            builder.add(entry);
        });
        builder.finish();
        return index.writeTree(inserter);
    }

    private static ObjectId store(ObjectInserter inserter, Path file) throws IOException {
        try (var content = Files.newInputStream(file)) {
            return inserter.insert(Constants.OBJ_BLOB, Files.size(file), content);
        }
    }

    private static String id(Path file) throws IOException {
        try (var content = Files.newInputStream(file); var formatter = new ObjectInserter.Formatter()) {
            return formatter.idFor(Constants.OBJ_BLOB, Files.size(file), content).name();
        }
    }

    private Found scan(Instance instance) throws IOException {
        var blobs = new LinkedHashMap<String, Path>();
        var cache = instance.root().resolve(FOLDER).resolve(CACHE);
        var seen = seen(cache);
        var now = new TreeMap<String, Seen>();
        var items = new ArrayList<Item>();
        for (var kind : ContentKind.values()) {
            var listed = Library.list(instance, kind).stream().filter(item -> !item.directory()).toList();
            var unnamed = listed.stream()
                    .filter(item -> item.record().isEmpty() && !unchanged(seen.get(key(kind, item)), item.file()))
                    .toList();
            var named = identify(unnamed);
            for (var item : listed) {
                var size = Files.size(item.file());
                var modified = Files.getLastModifiedTime(item.file()).toMillis();
                var record = item.record().map(ModRecord::toToml).orElse(null);
                var slug = item.record().map(ModRecord::slug).orElse(null);
                var cached = seen.get(key(kind, item));
                var known = item.record().isEmpty() && unchanged(cached, item.file());
                if (known) {
                    record = cached.record();
                    slug = cached.slug();
                } else if (item.record().isEmpty() && named.containsKey(item.file())) {
                    record = named.get(item.file()).toToml();
                    slug = named.get(item.file()).slug();
                }
                // Only what no site can give back is kept whole.
                var site = record != null && ModRecord.parse(record, slug)
                        .filter(parsed -> parsed.source() != ModRecord.Source.NONE).isPresent();
                String blob = null;
                if (!site && size <= KEPT_LIMIT) {
                    blob = known && cached.blob() != null ? cached.blob() : id(item.file());
                    blobs.put(blob, item.file());
                }
                if (item.record().isEmpty()) {
                    now.put(key(kind, item), new Seen(size, modified, record, slug, blob));
                }
                items.add(new Item(kind, item.filename(), item.enabled(), record, slug, blob, size));
            }
        }
        items.sort(Comparator.comparing(Item::kind).thenComparing(Item::filename)
                .thenComparing(Item::enabled));
        if (!now.equals(seen) && Files.isDirectory(cache.getParent())) {
            var temporary = Files.writeString(cache.resolveSibling(CACHE + ".part"), GSON.toJson(now));
            AtomicFiles.move(temporary, cache, StandardCopyOption.REPLACE_EXISTING);
        }
        var files = new TreeMap<String, String>();
        for (var entry : settings(instance).entrySet()) {
            var blob = id(entry.getValue());
            files.put(entry.getKey(), blob);
            blobs.put(blob, entry.getValue());
        }
        return new Found(new Snapshot(instance.minecraft(), instance.loader().map(Enum::name).orElse(""),
                instance.loaderVersion(), List.copyOf(items), files), blobs);
    }

    private static String key(ContentKind kind, Installed item) {
        return kind.name() + "/" + item.file().getFileName();
    }

    private static boolean unchanged(Seen seen, Path file) {
        try {
            return seen != null && seen.size() == Files.size(file)
                    && seen.modified() == Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return false;
        }
    }

    private Map<Path, ModRecord> identify(List<Installed> unnamed) {
        if (unnamed.isEmpty()) {
            return Map.of();
        }
        try {
            return planner.identify(unnamed).records();
        } catch (ModrinthException e) {
            // Without an answer the files are kept whole.
            return Map.of();
        }
    }

    private static Map<String, Seen> seen(Path cache) {
        try {
            Map<String, Seen> read = GSON.fromJson(Files.readString(cache),
                    new TypeToken<TreeMap<String, Seen>>() {}.getType());
            return read == null ? Map.of() : read;
        } catch (IOException | JsonParseException e) {
            return Map.of();
        }
    }

    private static Map<String, Path> settings(Instance instance) throws IOException {
        var found = new LinkedHashMap<String, Path>();
        var game = instance.gameDir();
        var config = game.resolve("config");
        if (Files.isDirectory(config, LinkOption.NOFOLLOW_LINKS)) {
            try (Stream<Path> paths = Files.walk(config)) {
                for (var path : paths.sorted().toList()) {
                    if (plain(path, CONFIG_LIMIT)) {
                        found.put(game.relativize(path).toString().replace('\\', '/'), path);
                    }
                }
            }
        }
        for (var name : List.of("options.txt", "servers.dat")) {
            if (plain(game.resolve(name), CONFIG_LIMIT)) {
                found.put(name, game.resolve(name));
            }
        }
        var organize = instance.root().resolve(Organization.FILE);
        if (plain(organize, CONFIG_LIMIT)) {
            found.put(ORGANIZE, organize);
        }
        return found;
    }

    private static boolean plain(Path file, long limit) throws IOException {
        return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= limit;
    }
}
