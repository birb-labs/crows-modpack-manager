package com.birblabs.crows.modpack;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** CurseForge, read through the program's server, which holds the key. */
public final class CurseForgeClient implements Catalog {
    private static final Gson GSON = new Gson();
    // The site lists no result past this one.
    private static final int MOST = 10_000;
    // One lookup for each entry of the largest page, so none is listed twice.
    private static final int MOST_MATCHES = 100;
    private static final int PAGE = 20;
    private static final int ALLOWED = 300;
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final int FILES = 50;
    private static final int FILE_PAGES = 10;
    private static final int BATCH = 500;
    private static final String SEARCH = "/search";
    private static final int LIBRARIES = 421;

    private final Web web;
    private final Supplier<URI> server;
    private final Supplier<String> token;
    private final Sums sums;
    private final Map<String, Boolean> offered = new ConcurrentHashMap<>();
    private final Queue<Instant> asked = new ConcurrentLinkedQueue<>();
    private final Supplier<Instant> clock;

    public CurseForgeClient(Supplier<URI> server, Supplier<String> token, String userAgent) {
        this(server, token, userAgent, new Sums());
    }

    public CurseForgeClient(Supplier<URI> server, Supplier<String> token, String userAgent, Sums sums) {
        this(server, token, userAgent, sums, Instant::now);
    }

    CurseForgeClient(Supplier<URI> server, Supplier<String> token, String userAgent, Sums sums,
            Supplier<Instant> clock) {
        this.clock = clock;
        this.server = server;
        this.token = token;
        this.web = new Web(userAgent);
        this.sums = sums;
    }

    private record Envelope<T>(T data, Pagination pagination) {}

    private record Pagination(long totalCount) {}

    private record Info(Boolean curseforge) {}

    private record Links(String websiteUrl, String wikiUrl, String issuesUrl, String sourceUrl) {}

    private record Named(String name) {}

    private record Author(String name, String avatarUrl) {}

    private record Logo(String thumbnailUrl) {}

    private record Picture(String url) {}

    private record Index(String gameVersion, long fileId, Integer modLoader) {}

    private record Mod(long id, String name, String slug, String summary, double downloadCount, Links links,
            List<Author> authors, List<Named> categories, Logo logo, List<Picture> screenshots, String dateModified,
            List<Index> latestFilesIndexes, int primaryCategoryId, String dateCreated, int classId) {}

    private record Category(int id, String name) {}

    private record Hash(String value, int algo) {}

    private record Relation(long modId, int relationType) {}

    private record RawFile(long id, long modId, String displayName, String fileName, int releaseType, String fileDate,
            long fileLength, String downloadUrl, List<Hash> hashes, List<String> gameVersions,
            List<Relation> dependencies, long fileFingerprint) {}

    private record Match(RawFile file) {}

    private record Matches(List<Match> exactMatches) {}

    @Override
    public ModRecord.Source source() {
        return ModRecord.Source.CURSEFORGE;
    }

    @Override
    public Slice slice(SearchQuery query, int limit) {
        var size = Math.min(limit, MOST - query.offset());
        if (size <= 0) {
            return new Slice(List.of(), MOST);
        }
        var answer = answer(search(query) + "&index=" + query.offset() + "&pageSize=" + size);
        var projects = answer.data().stream().map(mod -> project(mod, "")).toList();
        var total = answer.pagination() == null
                ? query.offset() + projects.size()
                : (int) Math.min(MOST, answer.pagination().totalCount());
        return new Slice(projects, total);
    }

    // The site is asked one address at a time.
    @Override
    public List<Project> matching(SearchQuery query, List<Project> others) {
        var path = search(query) + "&index=0&pageSize=" + PAGE + "&slug=";
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var found = others.stream()
                    .map(Project::slug)
                    .filter(slug -> !slug.isBlank())
                    .distinct()
                    .limit(MOST_MATCHES)
                    .map(slug -> CompletableFuture.supplyAsync(() -> found(path + encode(slug)), executor))
                    .toList();
            return found.stream().flatMap(answer -> answer.join().stream()).toList();
        } catch (CompletionException e) {
            throw e.getCause() instanceof ModrinthException reason ? reason : e;
        }
    }

    @Override
    public int allowance() {
        var past = clock.get().minus(WINDOW);
        asked.removeIf(when -> when.isBefore(past));
        return Math.max(0, ALLOWED - asked.size());
    }

    private Envelope<List<Mod>> answer(String path) {
        Envelope<List<Mod>> answer = web.json(request(path).build(),
                new TypeToken<Envelope<List<Mod>>>() {}.getType(), status -> refused(path, status));
        required(answer.data());
        return answer;
    }

    private String search(SearchQuery query) {
        var filters = query.filters();
        var path = new StringBuilder(SEARCH).append("?classId=").append(classId(query.kind()))
                .append("&searchFilter=").append(encode(query.text()));
        if (filters.minecraft().size() == 1) {
            path.append("&gameVersion=").append(encode(filters.minecraft().getFirst()));
        } else if (!filters.minecraft().isEmpty()) {
            path.append("&gameVersions=").append(encode(GSON.toJson(filters.minecraft())));
        }
        if (query.kind() == ContentKind.MOD && !filters.loaders().isEmpty()) {
            var loaders = filters.loaders().stream().map(loader -> loaderName(loader.id())).toList();
            path.append("&modLoaderTypes=").append(encode(GSON.toJson(loaders)));
        }
        var categories = filters.tags().stream().map(SearchTag::curseforge).filter(Objects::nonNull).toList();
        if (!categories.isEmpty()) {
            path.append("&categoryIds=").append(encode(GSON.toJson(categories)));
        }
        return path.append("&sortField=").append(sortField(filters.sort())).append("&sortOrder=desc").toString();
    }

    // 2 is popularity, the closest to relevance CurseForge offers; it has no count of followers.
    private static int sortField(SearchSort sort) {
        return switch (sort) {
            case RELEVANCE, FOLLOWS -> 2;
            case MODRINTH_DOWNLOADS, CURSEFORGE_DOWNLOADS, DOWNLOADS -> 6;
            case UPDATED -> 3;
            case CREATED -> 11;
        };
    }

    @Override
    public List<SearchTag> tags(ContentKind kind) {
        List<Category> found = get("/categories?classId=" + classId(kind), new TypeToken<Envelope<List<Category>>>() {});
        return found.stream()
                .flatMap(category -> Categories.names(List.of(required(category.name()))).stream()
                        .map(name -> new SearchTag(name, null, category.id())))
                .toList();
    }

    @Override
    public Project project(String id) {
        Mod mod = get("/mods/" + encode(id), new TypeToken<Envelope<Mod>>() {});
        String body = get("/mods/" + encode(id) + "/description", new TypeToken<Envelope<String>>() {});
        return project(mod, body);
    }

    @Override
    public List<Project> projects(List<String> ids) {
        return mods(ids).stream().map(mod -> project(mod, "")).toList();
    }

    @Override
    public Map<String, About> about(List<String> ids) {
        var about = new LinkedHashMap<String, About>();
        mods(ids).forEach(mod -> {
            var categories = names(mod);
            var library = library(mod, categories);
            about.put(Long.toString(mod.id()), new About(text(mod.name()),
                    mod.logo() == null ? "" : text(mod.logo().thumbnailUrl()),
                    list(mod.authors()).stream().map(Author::name).filter(Objects::nonNull).toList(), library,
                    library ? categories : Categories.notLibraries(categories), photos(mod)));
        });
        return about;
    }

    // An author who set no picture gets the site's placeholder, which says less than the initial.
    private static Map<String, String> photos(Mod mod) {
        return list(mod.authors()).stream()
                .filter(author -> author.name() != null && author.avatarUrl() != null
                        && !author.avatarUrl().isBlank() && !author.avatarUrl().contains("/404_user"))
                .collect(Collectors.toMap(Author::name, Author::avatarUrl, (first, second) -> first));
    }

    @Override
    public List<Project> bySlug(List<String> slugs, ContentKind kind) {
        return slugs.stream()
                .flatMap(slug -> found(SEARCH + "?classId=" + classId(kind) + "&slug=" + encode(slug)).stream())
                .toList();
    }

    @Override
    public List<ProjectVersion> versions(String projectId, ContentKind kind, Optional<Loader> loader,
            String minecraft) {
        var loaders = kind == ContentKind.MOD ? ModrinthClient.loaderIds(kind, loader) : List.<String>of();
        var path = "/mods/" + encode(projectId) + "/files?gameVersion=" + encode(minecraft) + "&pageSize=" + FILES
                // Several loaders cannot be asked for here, so those are sorted out afterwards.
                + (loaders.size() == 1 ? "&modLoaderType=" + loaderNumber(loaders.getFirst()) : "");
        return files(path).stream()
                .map(CurseForgeClient::version)
                .filter(version -> loaders.size() < 2 || version.loaders().stream().anyMatch(loaders::contains))
                .toList();
    }

    @Override
    public List<ProjectVersion> allVersions(String projectId, ContentKind kind, Optional<Loader> loader,
            String minecraft) {
        var files = files("/mods/" + encode(projectId) + "/files?pageSize=" + FILES);
        var versions = new LinkedHashMap<String, ProjectVersion>();
        files.stream().map(CurseForgeClient::version).forEach(version -> versions.put(version.id(), version));
        if (files.size() == FILE_PAGES * FILES) {
            versions(projectId, kind, loader, minecraft).forEach(version -> versions.put(version.id(), version));
        }
        return List.copyOf(versions.values());
    }

    private List<RawFile> files(String path) {
        var files = new ArrayList<RawFile>();
        for (var index = 0; index < FILE_PAGES * FILES; index += FILES) {
            List<RawFile> page = get(index == 0 ? path : path + "&index=" + index,
                    new TypeToken<Envelope<List<RawFile>>>() {});
            files.addAll(page);
            if (page.size() < FILES) {
                break;
            }
        }
        return files;
    }

    @Override
    public ProjectVersion version(String projectId, String versionId) {
        return version(this.<RawFile>get("/mods/" + encode(projectId) + "/files/" + encode(versionId),
                new TypeToken<Envelope<RawFile>>() {}));
    }

    @Override
    public List<ProjectVersion> versionsById(List<String> versionIds) {
        return this.<List<RawFile>, Long>batched("/files", "fileIds", numbers(versionIds),
                new TypeToken<Envelope<List<RawFile>>>() {}).stream()
                .flatMap(List::stream)
                .map(CurseForgeClient::version)
                .toList();
    }

    @Override
    public String changelog(String projectId, String versionId) {
        return get("/mods/" + encode(projectId) + "/files/" + encode(versionId) + "/changelog",
                new TypeToken<Envelope<String>>() {});
    }

    @Override
    public Map<Path, ProjectVersion> recognise(List<Path> files) {
        Map<Path, Long> prints;
        try {
            prints = sums.fingerprints(files);
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        }
        sums.save();
        var known = this.<Matches, Long>batched("/fingerprints", "fingerprints",
                        prints.values().stream().distinct().toList(), new TypeToken<Envelope<Matches>>() {}).stream()
                .flatMap(matches -> list(matches.exactMatches()).stream())
                .map(Match::file)
                .collect(Collectors.toMap(RawFile::fileFingerprint, CurseForgeClient::version, (first, second) -> first));
        var versions = new LinkedHashMap<Path, ProjectVersion>();
        prints.forEach((file, print) -> {
            var version = known.get(print);
            if (version != null) {
                versions.put(file, version);
            }
        });
        return versions;
    }

    @Override
    public Map<Path, ProjectVersion> newer(List<Installed> installed, ContentKind kind, Optional<Loader> loader,
            String minecraft) {
        var ours = installed.stream()
                .filter(item -> !item.directory() && item.record()
                        .filter(record -> record.source() == ModRecord.Source.CURSEFORGE).isPresent())
                .toList();
        var loaders = ModrinthClient.loaderIds(kind, loader);
        var candidates = new LinkedHashMap<>(candidates(
                ours.stream().map(item -> item.record().orElseThrow().projectId()).toList(), kind, loaders, minecraft));
        var wanted = ours.stream()
                .flatMap(item -> Stream.concat(Stream.of(item.record().orElseThrow().versionId()),
                        candidates.getOrDefault(item.record().orElseThrow().projectId(), List.of()).stream()))
                .distinct()
                .toList();
        var files = new LinkedHashMap<String, ProjectVersion>();
        versionsById(wanted).forEach(version -> files.putIfAbsent(version.id(), version));
        // Files made for another loader are asked about again, within it.
        var others = new LinkedHashMap<List<String>, List<String>>();
        ours.forEach(item -> {
            var current = files.get(item.record().orElseThrow().versionId());
            if (current != null) {
                var own = ModrinthClient.within(kind, current, loaders);
                if (!own.equals(loaders)) {
                    others.computeIfAbsent(own, key -> new ArrayList<>()).add(current.projectId());
                }
            }
        });
        others.forEach((own, ids) -> {
            var found = candidates(ids, kind, own, minecraft);
            candidates.putAll(found);
            versionsById(found.values().stream().flatMap(List::stream).distinct()
                    .filter(id -> !files.containsKey(id)).toList())
                    .forEach(version -> files.putIfAbsent(version.id(), version));
        });
        var newer = new LinkedHashMap<Path, ProjectVersion>();
        for (var item : ours) {
            var record = item.record().orElseThrow();
            var current = files.get(record.versionId());
            if (current == null) {
                continue;
            }
            // Whoever runs a stable file is only offered stable ones.
            candidates.getOrDefault(record.projectId(), List.of()).stream()
                    .map(files::get)
                    .filter(Objects::nonNull)
                    .filter(version -> !current.type().equals("release") || version.type().equals("release"))
                    .max(Comparator.comparing(ProjectVersion::publishedAt))
                    .filter(best -> best.newerThan(current))
                    .ifPresent(best -> newer.put(item.file(), best));
        }
        return newer;
    }

    // The list of files is long, so the index that comes with each mod picks the ones worth asking about.
    private Map<String, List<String>> candidates(List<String> projectIds, ContentKind kind, List<String> ids,
            String minecraft) {
        var loaders = ids.stream().map(CurseForgeClient::loaderNumber).toList();
        return mods(projectIds).stream()
                .collect(Collectors.toMap(mod -> Long.toString(mod.id()), mod -> list(mod.latestFilesIndexes()).stream()
                        .filter(index -> minecraft.equals(index.gameVersion()) && (kind != ContentKind.MOD
                                || index.modLoader() != null && loaders.contains(index.modLoader())))
                        .map(index -> Long.toString(index.fileId()))
                        .distinct()
                        .toList(), (first, second) -> first));
    }

    @Override
    public Map<String, ProjectVersion> latestCompatible(List<String> projectIds, ContentKind kind,
            Optional<Loader> loader, String minecraft) {
        var candidates = candidates(projectIds, kind, ModrinthClient.loaderIds(kind, loader), minecraft);
        var files = versionsById(candidates.values().stream().flatMap(List::stream).distinct().toList()).stream()
                .collect(Collectors.toMap(ProjectVersion::id, Function.identity(), (first, second) -> first));
        var latest = new LinkedHashMap<String, ProjectVersion>();
        candidates.forEach((project, ids) -> ids.stream()
                .map(files::get)
                .filter(Objects::nonNull)
                .max(Comparator.comparing(ProjectVersion::publishedAt))
                .ifPresent(best -> latest.put(project, best)));
        return latest;
    }

    private List<Project> found(String path) {
        List<Mod> mods = get(path, new TypeToken<Envelope<List<Mod>>>() {});
        return mods.stream().map(mod -> project(mod, "")).toList();
    }

    private List<Mod> mods(List<String> ids) {
        return this.<List<Mod>, Long>batched("/mods", "modIds", numbers(ids), new TypeToken<Envelope<List<Mod>>>() {})
                .stream()
                .flatMap(List::stream)
                .toList();
    }

    private static List<Long> numbers(List<String> ids) {
        try {
            return ids.stream().distinct().map(Long::valueOf).toList();
        } catch (NumberFormatException e) {
            throw new ModrinthException("server_error", e);
        }
    }

    private <T, V> List<T> batched(String path, String field, List<V> values, TypeToken<Envelope<T>> type) {
        var answers = new ArrayList<T>();
        for (var start = 0; start < values.size(); start += BATCH) {
            var body = GSON.toJson(Map.of(field, values.subList(start, Math.min(values.size(), start + BATCH))));
            answers.add(send(path, request(path)
                    .header("Content-Type", "application/json")
                    .POST(BodyPublishers.ofString(body)), type.getType()));
        }
        return answers;
    }

    private <T> T get(String path, TypeToken<Envelope<T>> type) {
        return send(path, request(path), type.getType());
    }

    private HttpRequest.Builder request(String path) {
        var session = token.get();
        if (session == null) {
            throw new ModrinthException("unauthorized");
        }
        var base = server.get().toString().replaceAll("/+$", "");
        if (!offered(base)) {
            throw new ModrinthException("curseforge_off");
        }
        asked.add(clock.get());
        return web.request(URI.create(base + "/api/curseforge" + path))
                .header("Authorization", "Bearer " + session);
    }

    // A server without a key says so; one that cannot be asked is tried anyway.
    private boolean offered(String base) {
        var known = offered.get(base);
        if (known != null) {
            return known;
        }
        try {
            Info info = web.json(web.request(URI.create(base + "/api/info")).build(), Info.class);
            var answer = !Boolean.FALSE.equals(info.curseforge());
            offered.put(base, answer);
            return answer;
        } catch (ModrinthException e) {
            return true;
        }
    }

    private <T> T send(String path, HttpRequest.Builder request, Type type) {
        Envelope<T> answer = web.json(request.build(), type, status -> refused(path, status));
        return required(answer.data());
    }

    // A search always exists, so a server that does not know it has no CurseForge to offer.
    private static ModrinthException refused(String path, int status) {
        if (status == 401) {
            return new ModrinthException("unauthorized");
        }
        // Only the server's own sign-in check answers this; a refusal from CurseForge arrives as 503.
        if (status == 403) {
            return new ModrinthException("mfa_required");
        }
        if (status == 502 || status == 503 || status == 404 && path.startsWith(SEARCH)) {
            return new ModrinthException("curseforge_unavailable");
        }
        return Web.refused(status);
    }

    private static Project project(Mod mod, String body) {
        var links = new LinkedHashMap<String, String>();
        if (mod.links() != null) {
            link(links, "website", mod.links().websiteUrl());
            link(links, "source", mod.links().sourceUrl());
            link(links, "issues", mod.links().issuesUrl());
            link(links, "wiki", mod.links().wikiUrl());
        }
        return new Project(ModRecord.Source.CURSEFORGE, Long.toString(mod.id()), required(mod.slug()),
                required(mod.name()),
                list(mod.authors()).stream().map(Author::name).filter(Objects::nonNull).findFirst().orElse(""),
                text(mod.summary()), text(body), mod.logo() == null ? "" : text(mod.logo().thumbnailUrl()),
                (long) mod.downloadCount(), 0, "",
                library(mod, names(mod)) ? names(mod) : Categories.notLibraries(names(mod)),
                list(mod.screenshots()).stream().map(Picture::url).filter(Objects::nonNull).toList(), links,
                text(mod.dateModified()), "", text(mod.dateCreated()), kindOf(mod.classId()));
    }

    private static List<String> names(Mod mod) {
        return list(mod.categories()).stream().map(Named::name).filter(Objects::nonNull).toList();
    }

    // Only the main category counts, and the only one is the main one.
    private static boolean library(Mod mod, List<String> categories) {
        return (mod.primaryCategoryId() == LIBRARIES || categories.size() == 1)
                && Categories.library(categories, mod.name(), mod.slug(), mod.summary());
    }

    private static void link(Map<String, String> links, String name, String url) {
        if (url != null && !url.isBlank()) {
            links.put(name, url);
        }
    }

    private static ProjectVersion version(RawFile file) {
        var tags = list(file.gameVersions());
        var loaders = tags.stream()
                .map(tag -> tag.toLowerCase(Locale.ROOT))
                .filter(tag -> Stream.of(Loader.values()).anyMatch(loader -> loader.id().equals(tag)))
                .toList();
        var minecraft = tags.stream().filter(tag -> !tag.isEmpty() && Character.isDigit(tag.charAt(0))).toList();
        var dependencies = list(file.dependencies()).stream()
                .flatMap(relation -> Stream.ofNullable(relation(relation.relationType()))
                        .map(type -> new ProjectVersion.Dependency(Long.toString(relation.modId()), null, type)))
                .toList();
        var hashes = list(file.hashes()).stream().collect(Collectors.toMap(Hash::algo, hash -> text(hash.value()),
                (first, second) -> first));
        var md5 = !hashes.containsKey(1) && hashes.containsKey(2);
        return new ProjectVersion(ModRecord.Source.CURSEFORGE, Long.toString(file.id()), Long.toString(file.modId()),
                text(file.displayName()), text(file.displayName()), switch (file.releaseType()) {
                    case 2 -> "beta";
                    case 3 -> "alpha";
                    default -> "release";
                }, required(file.fileDate()), "", loaders, minecraft, dependencies,
                new FileRef(escaped(text(file.downloadUrl())), required(file.fileName()), md5 ? "md5" : "sha1",
                        hashes.getOrDefault(md5 ? 2 : 1, ""), file.fileLength()));
    }

    private static String relation(int type) {
        return switch (type) {
            case 1 -> "embedded";
            case 2 -> "optional";
            case 3 -> "required";
            case 5 -> "incompatible";
            default -> null;
        };
    }

    // File names reach the address unescaped: spaces, brackets and accents must be encoded.
    private static String escaped(String url) {
        var safe = new StringBuilder();
        var bytes = url.getBytes(StandardCharsets.UTF_8);
        for (var i = 0; i < bytes.length; i++) {
            var value = bytes[i];
            var symbol = (char) (value & 0xff);
            // The site sends some signs already encoded; a lone percent is part of the name.
            var encoded = symbol == '%' && i + 2 < bytes.length && Character.digit(bytes[i + 1], 16) >= 0
                    && Character.digit(bytes[i + 2], 16) >= 0;
            if (encoded || symbol < 128
                    && (Character.isLetterOrDigit(symbol) || "-._~:/!$&'()*+,;=@".indexOf(symbol) >= 0)) {
                safe.append(symbol);
            } else {
                safe.append('%').append(String.format(Locale.ROOT, "%02X", value & 0xff));
            }
        }
        return safe.toString();
    }

    private static ContentKind kindOf(int classId) {
        return Stream.of(ContentKind.values()).filter(kind -> classId(kind) == classId).findFirst().orElse(null);
    }

    private static int classId(ContentKind kind) {
        return switch (kind) {
            case MOD -> 6;
            case RESOURCE_PACK -> 12;
            case SHADER -> 6552;
        };
    }

    private static String loaderName(String id) {
        return switch (id) {
            case "neoforge" -> "NeoForge";
            default -> id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1);
        };
    }

    private static int loaderNumber(String id) {
        return switch (id) {
            case "forge" -> 1;
            case "fabric" -> 4;
            case "quilt" -> 5;
            case "neoforge" -> 6;
            default -> 0;
        };
    }

    private static <T> T required(T value) {
        if (value == null) {
            throw new ModrinthException("server_error");
        }
        return value;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static <T> List<T> list(List<T> value) {
        return value == null ? List.of() : value;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
