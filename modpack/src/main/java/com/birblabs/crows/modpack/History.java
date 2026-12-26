package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;

/**
 * Points an instance can be taken back to, kept in a git repository inside its folder. A point holds what
 * is installed as records, the settings, and whole only the files no site knows.
 */
public final class History {
    public static final String FOLDER = "crows-history";

    /** Path of the organisation file, seen from the game folder like every other path of a point. */
    public static final String ORGANIZE = "../" + Organization.FILE;

    public enum Kind { START, CHANGE, OTHER, NAMED, UNDO, RESTORE, ORGANIZE }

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

    private static final String LOCK = "crows-lock";
    private static final Object WRITING = new Object();

    static {
        ignoreUserSetup();
    }

    // What was found out about a file, so an unchanged one is neither hashed nor asked about again. Expected is
    // the sum of the record it was compared with; unsettled means a site still has to say what it is.
    private record Seen(long size, long modified, String record, String slug, String blob, String expected,
            boolean settled) {}

    // Where the bytes of a blob come from: a file, or what was made out of one.
    private record Source(Path file, byte[] bytes) {
        ObjectId insert(ObjectInserter inserter) throws IOException {
            if (bytes != null) {
                return inserter.insert(Constants.OBJ_BLOB, bytes);
            }
            try (var content = Files.newInputStream(file)) {
                return inserter.insert(Constants.OBJ_BLOB, Files.size(file), content);
            }
        }
    }

    private record Found(Snapshot snapshot, Map<String, Source> blobs) {}

    private final Planner planner;

    public History(Planner planner) {
        this.planner = planner;
    }

    public Snapshot current(Instance instance) {
        try {
            return scan(instance).snapshot();
        } catch (IOException | RuntimeException e) {
            throw failure(e);
        }
    }

    /** Makes a point when something differs from the last one; a named one is made regardless. */
    public Optional<Point> save(Instance instance, Kind kind, String detail) {
        synchronized (WRITING) {
            try (var repository = open(instance)) {
                var folder = Files.createDirectories(repository.getDirectory().toPath());
                try (var channel = FileChannel.open(folder.resolve(LOCK), StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE); var held = channel.lock()) {
                    if (!repository.getObjectDatabase().exists()) {
                        repository.create(true);
                    }
                    // Whoever held these was killed: every writer of this program waits for the lock above.
                    Files.deleteIfExists(folder.resolve(Constants.HEAD + ".lock"));
                    Files.deleteIfExists(folder.resolve(repository.getFullBranch() + ".lock"));
                    return commit(repository, instance, kind, detail);
                }
            } catch (IOException | RuntimeException e) {
                throw failure(e);
            }
        }
    }

    private Optional<Point> commit(Repository repository, Instance instance, Kind kind, String detail)
            throws IOException {
        var found = scan(instance);
        try (var inserter = repository.newObjectInserter(); var walk = new RevWalk(repository)) {
            var tree = write(repository, inserter, found);
            var head = repository.resolve(Constants.HEAD);
            if (head != null) {
                var last = walk.parseCommit(head).getTree();
                if (kind != Kind.NAMED && last.equals(tree)) {
                    return Optional.empty();
                }
                if (kind == Kind.OTHER && reorganisedOnly(state(repository, head), found.snapshot())) {
                    kind = Kind.ORGANIZE;
                }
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
    }

    private static boolean reorganisedOnly(Snapshot before, Snapshot after) {
        var old = new TreeMap<>(before.files());
        var now = new TreeMap<>(after.files());
        old.remove(ORGANIZE);
        now.remove(ORGANIZE);
        return old.equals(now) && before.items().equals(after.items())
                && before.minecraft().equals(after.minecraft()) && before.loader().equals(after.loader())
                && before.loaderVersion().equals(after.loaderVersion());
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
        } catch (IOException | RuntimeException e) {
            throw failure(e);
        }
    }

    public Snapshot read(Instance instance, String id) {
        try (var repository = open(instance)) {
            return state(repository, ObjectId.fromString(id));
        } catch (IOException | RuntimeException e) {
            throw failure(e);
        }
    }

    private static Snapshot state(Repository repository, ObjectId point) throws IOException {
        try (var walk = new RevWalk(repository);
                var found = TreeWalk.forPath(repository, STATE, walk.parseCommit(point).getTree())) {
            if (found == null) {
                throw new IOException("point without a state: " + point.name());
            }
            var json = new String(repository.open(found.getObjectId(0)).getBytes(), StandardCharsets.UTF_8);
            return GSON.fromJson(json, Snapshot.class);
        }
    }

    /** What a kept blob holds, copied as a stream: it may be too large to hold at once. */
    Change.Content content(Instance instance, String id) {
        try (var repository = open(instance)) {
            if (!repository.getObjectDatabase().has(ObjectId.fromString(id))) {
                throw new IOException("blob not kept: " + id);
            }
        } catch (IOException | RuntimeException e) {
            throw failure(e);
        }
        return target -> {
            try (var repository = open(instance); var out = Files.newOutputStream(target)) {
                repository.open(ObjectId.fromString(id), Constants.OBJ_BLOB).copyTo(out);
            }
        };
    }

    /** The organisation of a point, keeping the notes and the groups left open or closed as they are now. */
    Change.Content organisation(Instance instance, String id) {
        var stored = content(instance, id);
        return target -> {
            stored.writeTo(target);
            var file = instance.root().resolve(Organization.FILE);
            if (!Files.isRegularFile(file)) {
                return;
            }
            try {
                var wanted = GSON.fromJson(Files.readString(target), Organization.class);
                var current = GSON.fromJson(Files.readString(file), Organization.class);
                for (var kind : ContentKind.values()) {
                    var shelf = wanted.shelf(kind);
                    var now = current.shelf(kind);
                    wanted = wanted.with(kind, new Shelf(shelf.folders(), shelf.members(), now.closed(), now.notes()));
                }
                Files.writeString(target, GSON.toJson(wanted));
            } catch (RuntimeException e) {
                // One of the two cannot be read, so the stored one goes back as it is.
            }
        };
    }

    private static ModrinthException failure(Exception e) {
        return e instanceof ModrinthException known ? known : new ModrinthException("history_error", e);
    }

    // A git configured by the user must neither break the history nor be written to.
    private static void ignoreUserSetup() {
        SystemReader.setInstance(new SystemReader.Delegate(SystemReader.getInstance()) {
            @Override
            public FileBasedConfig openUserConfig(Config parent, FS fs) {
                return nothing(parent, fs);
            }

            @Override
            public FileBasedConfig openSystemConfig(Config parent, FS fs) {
                return nothing(parent, fs);
            }

            @Override
            public FileBasedConfig openJGitConfig(Config parent, FS fs) {
                return nothing(parent, fs);
            }
        });
    }

    private static FileBasedConfig nothing(Config parent, FS fs) {
        return new FileBasedConfig(parent, null, fs) {
            @Override
            public void load() {
            }

            @Override
            public void save() {
            }

            @Override
            public boolean isOutdated() {
                return false;
            }
        };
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

    private static ObjectId write(Repository repository, ObjectInserter inserter, Found found) throws IOException {
        var paths = new TreeMap<String, ObjectId>();
        var snapshot = found.snapshot();
        for (var item : snapshot.items()) {
            if (item.blob() != null) {
                var path = "kept/" + item.kind().name() + "/" + item.filename() + (item.enabled() ? "" : ".off");
                paths.put(path, keep(repository, inserter, item.blob(), found.blobs().get(item.blob())));
            }
        }
        for (var file : snapshot.files().entrySet()) {
            var path = file.getKey().equals(ORGANIZE) ? "organize.json" : "files/" + file.getKey();
            paths.put(path, keep(repository, inserter, file.getValue(), found.blobs().get(file.getValue())));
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

    // Compressing a jar already kept would cost seconds on every save.
    private static ObjectId keep(Repository repository, ObjectInserter inserter, String blob, Source source)
            throws IOException {
        var id = ObjectId.fromString(blob);
        if (!repository.getObjectDatabase().has(id) && !source.insert(inserter).equals(id)) {
            throw new IOException("file changed while being saved: " + source.file());
        }
        return id;
    }

    private static String id(Path file) throws IOException {
        try (var content = Files.newInputStream(file); var formatter = new ObjectInserter.Formatter()) {
            return formatter.idFor(Constants.OBJ_BLOB, Files.size(file), content).name();
        }
    }

    private Found scan(Instance instance) throws IOException {
        var blobs = new LinkedHashMap<String, Source>();
        var cache = instance.root().resolve(FOLDER).resolve(CACHE);
        var seen = seen(cache);
        var now = new TreeMap<String, Seen>();
        var items = new ArrayList<Item>();
        for (var kind : ContentKind.values()) {
            // A link that leads nowhere is not there.
            var listed = Library.list(instance, kind).stream()
                    .filter(item -> !item.directory() && Files.isRegularFile(item.file()))
                    .toList();
            var identified = identify(listed.stream()
                    .filter(item -> item.record().isEmpty() && Files.isReadable(item.file()))
                    .filter(item -> {
                        var cached = unchanged(seen.get(key(kind, item)), item.file());
                        return cached == null || !cached.settled();
                    })
                    .toList());
            for (var item : listed) {
                var file = item.file();
                var size = Files.size(file);
                var modified = Files.getLastModifiedTime(file).toMillis();
                var readable = Files.isReadable(file);
                var cached = unchanged(seen.get(key(kind, item)), file);
                var record = item.record().map(ModRecord::toToml).orElse(null);
                var slug = item.record().map(ModRecord::slug).orElse(null);
                var settled = true;
                if (item.record().isEmpty()) {
                    var named = identified.records().get(file);
                    if (cached != null && cached.settled()) {
                        record = cached.record();
                        slug = cached.slug();
                    } else if (named != null) {
                        record = named.toToml();
                        slug = named.slug();
                    } else {
                        settled = readable && identified.complete();
                    }
                }
                var site = record == null
                        ? Optional.<ModRecord>empty()
                        : ModRecord.parse(record, slug).filter(parsed -> parsed.source() != ModRecord.Source.NONE);
                var expected = site.map(parsed -> parsed.hashFormat() + ":" + parsed.hash()).orElse("");
                String blob = null;
                // Only what no site can give back is kept whole.
                if (cached != null && expected.equals(cached.expected()) && (cached.blob() != null || site.isPresent())) {
                    blob = cached.blob();
                } else if (readable && size <= KEPT_LIMIT && !(site.isPresent() && matches(site.get(), file))) {
                    blob = id(file);
                }
                if (blob != null) {
                    blobs.put(blob, new Source(file, null));
                }
                now.put(key(kind, item), new Seen(size, modified, item.record().isEmpty() ? record : null,
                        item.record().isEmpty() ? slug : null, blob, expected, settled));
                items.add(new Item(kind, item.filename(), item.enabled(), record, slug, blob, size));
            }
        }
        items.sort(Comparator.comparing(Item::kind).thenComparing(Item::filename)
                .thenComparing(Item::enabled));
        if (!now.equals(seen) && Files.isDirectory(cache.getParent())) {
            var temporary = Files.createTempFile(cache.getParent(), CACHE, ".part");
            Files.writeString(temporary, GSON.toJson(now));
            AtomicFiles.move(temporary, cache, StandardCopyOption.REPLACE_EXISTING);
        }
        var files = new TreeMap<String, String>();
        for (var entry : settings(instance).entrySet()) {
            var source = entry.getValue();
            String blob;
            if (source.bytes() == null) {
                blob = id(source.file());
            } else {
                try (var formatter = new ObjectInserter.Formatter()) {
                    blob = formatter.idFor(Constants.OBJ_BLOB, source.bytes()).name();
                }
            }
            files.put(entry.getKey(), blob);
            blobs.put(blob, source);
        }
        return new Found(new Snapshot(instance.minecraft(), instance.loader().map(Enum::name).orElse(""),
                instance.loaderVersion(), List.copyOf(items), files), blobs);
    }

    // A record without a sum this program can take is believed.
    private static boolean matches(ModRecord record, Path file) throws IOException {
        if (record.hash().isEmpty() || !Set.of("sha512", "sha1", "md5").contains(record.hashFormat())) {
            return true;
        }
        return Sums.of(file, record.hashFormat()).equalsIgnoreCase(record.hash());
    }

    private static String key(ContentKind kind, Installed item) {
        return kind.name() + "/" + item.file().getFileName();
    }

    // What was seen of the file, or null when it has changed since.
    private static Seen unchanged(Seen seen, Path file) {
        try {
            return seen != null && seen.size() == Files.size(file)
                    && seen.modified() == Files.getLastModifiedTime(file).toMillis() ? seen : null;
        } catch (IOException e) {
            return null;
        }
    }

    private Planner.Identified identify(List<Installed> unnamed) {
        try {
            if (!unnamed.isEmpty()) {
                return planner.identify(unnamed);
            }
            return new Planner.Identified(Map.of(), Map.of(), true);
        } catch (RuntimeException e) {
            // Without an answer the files are kept whole, and asked about again next time.
            return new Planner.Identified(Map.of(), Map.of(), false);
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

    private static Map<String, Source> settings(Instance instance) throws IOException {
        var found = new LinkedHashMap<String, Source>();
        var game = instance.gameDir();
        var config = game.resolve("config");
        if (Files.isDirectory(config, LinkOption.NOFOLLOW_LINKS)) {
            // One file or folder that cannot be read must not cost the history of all the others.
            Files.walkFileTree(config, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    var path = game.relativize(file).toString().replace('\\', '/');
                    if (storable(path) && kept(file)) {
                        found.put(path, new Source(file, null));
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException failure) {
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path folder, IOException failure) {
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        for (var name : List.of("options.txt", "servers.dat")) {
            if (kept(game.resolve(name))) {
                found.put(name, new Source(game.resolve(name), null));
            }
        }
        var organize = instance.root().resolve(Organization.FILE);
        if (kept(organize)) {
            arrangement(organize).ifPresent(bytes -> found.put(ORGANIZE, new Source(organize, bytes)));
        }
        return found;
    }

    // Which groups are open is how the list is being looked at, not how it is organised.
    private static Optional<byte[]> arrangement(Path file) throws IOException {
        var raw = Files.readAllBytes(file);
        try {
            var read = GSON.fromJson(new String(raw, StandardCharsets.UTF_8), Organization.class);
            var arranged = Organization.empty();
            var empty = true;
            for (var kind : ContentKind.values()) {
                var shelf = read == null ? Shelf.EMPTY : read.shelf(kind);
                empty &= shelf.folders().isEmpty() && shelf.members().isEmpty();
                arranged = arranged.with(kind,
                        new Shelf(shelf.folders(), new TreeMap<>(shelf.members()), Set.of()));
            }
            return empty ? Optional.empty() : Optional.of(GSON.toJson(arranged).getBytes(StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return Optional.of(raw);
        }
    }

    // Git refuses some names, such as a folder called .git.
    private static boolean storable(String path) {
        try {
            new DirCacheEntry("files/" + path);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean kept(Path file) throws IOException {
        return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= CONFIG_LIMIT
                && Files.isReadable(file);
    }

    /** Whether an organisation file holds no folder, so writing over it loses nothing. */
    static boolean unarranged(Path file) throws IOException {
        return kept(file) && arrangement(file).isEmpty();
    }
}
