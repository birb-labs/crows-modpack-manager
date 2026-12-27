package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class ModrinthClient implements Catalog {
    public static final URI DEFAULT = URI.create("https://api.modrinth.com/v2");

    private static final Gson GSON = new Gson();
    private static final Duration DOWNLOAD = Duration.ofMinutes(10);
    private static final int BATCH = 100;

    private final Web web;
    private final String base;
    private final Sums sums;

    public ModrinthClient(URI base, String userAgent) {
        this(base, userAgent, new Sums());
    }

    public ModrinthClient(URI base, String userAgent, Sums sums) {
        this.base = base.toString().replaceAll("/+$", "");
        this.web = new Web(userAgent);
        this.sums = sums;
    }

    private record Hit(@SerializedName("project_id") String projectId, String slug, String title, String author,
            String description, @SerializedName("icon_url") String iconUrl, long downloads, long follows,
            List<String> categories, @SerializedName("date_modified") String updated,
            @SerializedName("project_type") String type,
            @SerializedName("client_side") String client, @SerializedName("server_side") String server,
            @SerializedName("date_created") String created) {}

    private record Category(String name, @SerializedName("project_type") String type) {}

    private record Hits(List<Hit> hits, @SerializedName("total_hits") int total) {}

    private record License(String id) {}

    private record Image(String url, int ordering) {}

    private record Detail(String id, String slug, String title, String description, String body,
            @SerializedName("icon_url") String iconUrl, long downloads, long followers, License license,
            List<String> categories, List<Image> gallery, @SerializedName("source_url") String source,
            @SerializedName("issues_url") String issues, @SerializedName("wiki_url") String wiki,
            @SerializedName("discord_url") String discord, String updated,
            @SerializedName("project_type") String type,
            @SerializedName("client_side") String client, @SerializedName("server_side") String server,
            String published) {}

    private record Summary(String id, String slug, String title, String description,
            @SerializedName("icon_url") String iconUrl, String team, List<String> categories,
            @SerializedName("additional_categories") List<String> more) {}

    private record Member(@SerializedName("team_id") String team, String role, User user) {}

    private record User(String username, @SerializedName("avatar_url") String avatarUrl) {}

    private record Hashes(String sha1, String sha512) {}

    private record RawFile(String url, String filename, boolean primary, long size, Hashes hashes) {}

    private record RawDependency(@SerializedName("project_id") String projectId,
            @SerializedName("version_id") String versionId, @SerializedName("dependency_type") String type) {}

    private record RawVersion(String id, @SerializedName("project_id") String projectId, String name,
            @SerializedName("version_number") String number, @SerializedName("version_type") String type,
            @SerializedName("date_published") String published, String changelog, List<String> loaders,
            @SerializedName("game_versions") List<String> gameVersions, List<RawDependency> dependencies,
            List<RawFile> files) {}

    @Override
    public ModRecord.Source source() {
        return ModRecord.Source.MODRINTH;
    }

    @Override
    public List<Project> bySlug(List<String> slugs, ContentKind kind) {
        return projects(slugs);
    }

    @Override
    public List<ProjectVersion> versions(String projectId, ContentKind kind, Optional<Loader> loader,
            String minecraft) {
        return versions(projectId, loaderIds(kind, loader), Optional.of(minecraft));
    }

    @Override
    public List<ProjectVersion> allVersions(String projectId, ContentKind kind, Optional<Loader> loader,
            String minecraft) {
        return versions(projectId, loaderIds(kind, Optional.empty()), Optional.empty());
    }

    @Override
    public ProjectVersion version(String projectId, String versionId) {
        return version(versionId);
    }

    @Override
    public String changelog(String projectId, String versionId) {
        return version(versionId).changelog();
    }

    @Override
    public Map<Path, ProjectVersion> recognise(List<Path> files) {
        Map<Path, String> hashes;
        try {
            hashes = sums.cached(files, "sha512");
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        }
        sums.save();
        var known = byHashes(hashes.values().stream().distinct().toList());
        var versions = new LinkedHashMap<Path, ProjectVersion>();
        hashes.forEach((file, hash) -> {
            if (known.containsKey(hash)) {
                versions.put(file, known.get(hash));
            }
        });
        return versions;
    }

    @Override
    public Map<Path, ProjectVersion> newer(List<Installed> installed, ContentKind kind, Optional<Loader> loader,
            String minecraft) {
        var candidates = new LinkedHashMap<String, Installed>();
        installed.stream()
                .filter(item -> !item.directory() && item.record()
                        .filter(record -> record.source() == ModRecord.Source.MODRINTH).isPresent())
                .forEach(item -> candidates.put(sum(item.file()), item));
        var current = byHashes(List.copyOf(candidates.keySet()));
        // What Modrinth says about the installed version decides the channel; records often lack it.
        var wanted = loaderIds(kind, loader);
        var groups = current.keySet().stream()
                .filter(candidates::containsKey)
                .collect(Collectors.groupingBy(
                        hash -> new Group(current.get(hash).type().equals("release")
                                ? List.of("release")
                                : List.of("release", "beta", "alpha"),
                                within(kind, current.get(hash), wanted)),
                        LinkedHashMap::new, Collectors.toList()));
        var latest = new LinkedHashMap<String, ProjectVersion>();
        groups.forEach((group, hashes) -> latest.putAll(latest(hashes, group.loaders(), minecraft, group.types())));
        var newer = new LinkedHashMap<Path, ProjectVersion>();
        candidates.forEach((hash, item) -> {
            if (latest.containsKey(hash) && current.containsKey(hash) && latest.get(hash).newerThan(current.get(hash))) {
                newer.put(item.file(), latest.get(hash));
            }
        });
        return newer;
    }

    private record Group(List<String> types, List<String> loaders) {}

    // A mod installed for another loader is updated within that loader.
    static List<String> within(ContentKind kind, ProjectVersion current, List<String> wanted) {
        return kind != ContentKind.MOD || current.loaders().isEmpty()
                || current.loaders().stream().anyMatch(wanted::contains) ? wanted : current.loaders();
    }

    private String sum(Path file) {
        try {
            return sums.cached(file, "sha512");
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        }
    }

    @Override
    public Slice slice(SearchQuery query, int limit) {
        var found = hits(query, facets(query), query.offset(), limit);
        var projects = found(found);
        var total = projects.isEmpty() ? found.total() : Math.max(found.total(), query.offset() + projects.size());
        return new Slice(projects, total);
    }

    @Override
    public List<Project> matching(SearchQuery query, List<Project> others) {
        var slugs = others.stream().map(Project::slug).filter(slug -> !slug.isBlank()).distinct().toList();
        var ids = slugs.isEmpty() ? List.<Project>of() : bySlug(slugs, query.kind());
        if (ids.isEmpty()) {
            return List.of();
        }
        var facets = facets(query);
        facets.add(ids.stream().map(project -> "project_id:" + project.id()).toList());
        return found(hits(query, facets, 0, ids.size()));
    }

    private Hits hits(SearchQuery query, List<List<String>> facets, int offset, int limit) {
        return get("/search?query=" + encode(query.text()) + "&facets=" + encode(GSON.toJson(facets))
                + "&index=" + index(query.filters().sort()) + "&offset=" + offset + "&limit=" + limit, Hits.class);
    }

    private static List<Project> found(Hits found) {
        return required(found.hits()).stream()
                .map(hit -> new Project(ModRecord.Source.MODRINTH, required(hit.projectId()), required(hit.slug()), required(hit.title()),
                        text(hit.author()), text(hit.description()), "", text(hit.iconUrl()), hit.downloads(),
                        hit.follows(), "", list(hit.categories()), List.of(), Map.of(), text(hit.updated()),
                        side(hit.client(), hit.server()), text(hit.created()), ContentKind.ofProjectType(hit.type())))
                .toList();
    }

    private static List<List<String>> facets(SearchQuery query) {
        var filters = query.filters();
        var facets = new ArrayList<List<String>>();
        facets.add(List.of("project_type:" + query.kind().projectType()));
        if (!filters.minecraft().isEmpty()) {
            facets.add(filters.minecraft().stream().map(version -> "versions:" + version).toList());
        }
        if (query.kind() == ContentKind.MOD && !filters.loaders().isEmpty()) {
            facets.add(filters.loaders().stream().map(loader -> "categories:" + loader.id()).toList());
        }
        filters.tags().stream()
                .filter(tag -> tag.modrinth() != null)
                .forEach(tag -> facets.add(List.of("categories:" + tag.modrinth())));
        if (query.kind() == ContentKind.MOD) {
            var client = List.of("client_side:required", "client_side:optional");
            var server = List.of("server_side:required", "server_side:optional");
            switch (filters.environment()) {
                case CLIENT -> facets.addAll(List.of(client, List.of("server_side:unsupported")));
                case SERVER -> facets.addAll(List.of(server, List.of("client_side:unsupported")));
                case BOTH -> facets.addAll(List.of(client, server));
                case ANY -> {
                }
            }
        }
        return facets;
    }

    private static String index(SearchSort sort) {
        return switch (sort) {
            case RELEVANCE -> "relevance";
            case MODRINTH_DOWNLOADS, CURSEFORGE_DOWNLOADS, DOWNLOADS -> "downloads";
            case FOLLOWS -> "follows";
            case UPDATED -> "updated";
            case CREATED -> "newest";
        };
    }

    @Override
    public List<SearchTag> tags(ContentKind kind) {
        List<Category> found = get("/tag/category", new TypeToken<List<Category>>() {}.getType());
        return found.stream()
                .filter(category -> kind.projectType().equals(category.type()))
                .flatMap(category -> Categories.names(List.of(required(category.name()))).stream()
                        .map(name -> new SearchTag(name, category.name(), null)))
                .toList();
    }

    @Override
    public Project project(String id) {
        Detail detail = get("/project/" + encode(id), Detail.class);
        var author = "";
        try {
            List<Member> members = get("/project/" + encode(id) + "/members", new TypeToken<List<Member>>() {}.getType());
            author = names(members).stream().findFirst().orElse("");
        } catch (ModrinthException e) {
            // The page is still useful without the author.
        }
        return project(detail, author);
    }

    @Override
    public List<Project> projects(List<String> ids) {
        var projects = new ArrayList<Project>();
        for (var start = 0; start < ids.size(); start += BATCH) {
            var batch = ids.subList(start, Math.min(ids.size(), start + BATCH));
            List<Detail> details = get("/projects?ids=" + encode(GSON.toJson(batch)),
                    new TypeToken<List<Detail>>() {}.getType());
            details.forEach(detail -> projects.add(project(detail, "")));
        }
        return projects;
    }

    @Override
    public Map<String, About> about(List<String> ids) {
        var found = new ArrayList<Summary>();
        for (var start = 0; start < ids.size(); start += BATCH) {
            var batch = ids.subList(start, Math.min(ids.size(), start + BATCH));
            found.addAll(this.<List<Summary>>get("/projects?ids=" + encode(GSON.toJson(batch)),
                    new TypeToken<List<Summary>>() {}.getType()));
        }
        var creators = creators(found.stream().map(Summary::team).filter(Objects::nonNull).distinct().toList());
        var about = new LinkedHashMap<String, About>();
        found.forEach(project -> {
            var library = Categories.library(list(project.categories()), project.title(), project.slug(),
                    project.description());
            var categories = Stream.concat(list(project.categories()).stream(), list(project.more()).stream())
                    .distinct().toList();
            about.put(required(project.id()), new About(text(project.title()), text(project.iconUrl()),
                    names(creators.getOrDefault(project.team(), List.of())), library,
                    library ? categories : Categories.notLibraries(categories),
                    photos(creators.getOrDefault(project.team(), List.of()))));
        });
        return about;
    }

    // A list without creators is still useful, so a failure here stays quiet.
    private Map<String, List<Member>> creators(List<String> teams) {
        var members = new ArrayList<Member>();
        try {
            for (var start = 0; start < teams.size(); start += BATCH) {
                var batch = teams.subList(start, Math.min(teams.size(), start + BATCH));
                this.<List<List<Member>>>get("/teams?ids=" + encode(GSON.toJson(batch)),
                        new TypeToken<List<List<Member>>>() {}.getType()).forEach(members::addAll);
            }
        } catch (ModrinthException e) {
            return Map.of();
        }
        return members.stream().filter(member -> member.team() != null)
                .collect(Collectors.groupingBy(Member::team));
    }

    private static List<String> names(List<Member> members) {
        return members.stream()
                .sorted(Comparator.comparing((Member member) -> !"Owner".equals(member.role())))
                .map(member -> member.user() == null ? "" : text(member.user().username()))
                .filter(name -> !name.isEmpty())
                .toList();
    }

    private static Map<String, String> photos(List<Member> members) {
        return members.stream()
                .map(Member::user)
                .filter(user -> user != null && !text(user.username()).isEmpty() && !text(user.avatarUrl()).isEmpty())
                .collect(Collectors.toMap(User::username, User::avatarUrl, (first, second) -> first));
    }

    public List<ProjectVersion> versions(String projectId, List<String> loaders, Optional<String> minecraft) {
        var path = new StringBuilder("/project/").append(encode(projectId)).append("/version");
        var separator = '?';
        if (!loaders.isEmpty()) {
            path.append(separator).append("loaders=").append(encode(GSON.toJson(loaders)));
            separator = '&';
        }
        if (minecraft.isPresent()) {
            path.append(separator).append("game_versions=").append(encode(GSON.toJson(List.of(minecraft.get()))));
        }
        List<RawVersion> versions = get(path.toString(), new TypeToken<List<RawVersion>>() {}.getType());
        return versions.stream().map(ModrinthClient::version).toList();
    }

    public ProjectVersion version(String id) {
        return version(this.<RawVersion>get("/version/" + encode(id), RawVersion.class));
    }

    @Override
    public List<ProjectVersion> versionsById(List<String> ids) {
        var versions = new ArrayList<ProjectVersion>();
        for (var start = 0; start < ids.size(); start += BATCH) {
            var batch = ids.subList(start, Math.min(ids.size(), start + BATCH));
            List<RawVersion> found = get("/versions?ids=" + encode(GSON.toJson(batch)),
                    new TypeToken<List<RawVersion>>() {}.getType());
            found.forEach(raw -> versions.add(version(raw)));
        }
        return versions;
    }

    public Map<String, ProjectVersion> byHashes(List<String> sha512) {
        if (sha512.isEmpty()) {
            return Map.of();
        }
        var body = new LinkedHashMap<String, Object>();
        body.put("hashes", sha512);
        body.put("algorithm", "sha512");
        return versionsByHash("/version_files", body);
    }

    /** The address of the file with exactly each sum, for those Modrinth also has. */
    public Map<String, String> urlsBySha1(List<String> sha1) {
        if (sha1.isEmpty()) {
            return Map.of();
        }
        var body = new LinkedHashMap<String, Object>();
        body.put("hashes", sha1);
        body.put("algorithm", "sha1");
        Map<String, RawVersion> answer = byHash("/version_files", body);
        var urls = new LinkedHashMap<String, String>();
        answer.forEach((hash, version) -> list(required(version).files()).stream()
                .filter(file -> file.url() != null && file.hashes() != null
                        && hash.equalsIgnoreCase(file.hashes().sha1()))
                .findFirst()
                .ifPresent(file -> urls.put(hash, file.url())));
        return urls;
    }

    public Map<String, ProjectVersion> latest(List<String> sha512, List<String> loaders, String minecraft,
            List<String> types) {
        if (sha512.isEmpty()) {
            return Map.of();
        }
        var body = new LinkedHashMap<String, Object>();
        body.put("hashes", sha512);
        body.put("algorithm", "sha512");
        body.put("loaders", loaders);
        body.put("game_versions", List.of(minecraft));
        body.put("version_types", types);
        return versionsByHash("/version_files/update", body);
    }

    public void download(FileRef file, Path target) {
        var source = trusted(file.url());
        Path temporary = null;
        try {
            temporary = Files.createTempFile(target.toAbsolutePath().getParent(), "download", ".part");
            var request = web.request(source).build();
            var response = web.await(request, BodyHandlers.ofFile(temporary), DOWNLOAD);
            if (response.statusCode() != 200) {
                throw Web.refused(response.statusCode());
            }
            if (!Sums.of(temporary, file.hashFormat()).equalsIgnoreCase(file.hash())) {
                throw new ModrinthException("bad_download");
            }
            AtomicFiles.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        } finally {
            if (temporary != null) {
                temporary.toFile().delete();
            }
        }
    }

    public static List<String> loaderIds(ContentKind kind, Optional<Loader> loader) {
        return switch (kind) {
            case MOD -> loader.map(chosen -> chosen == Loader.QUILT
                    ? List.of("quilt", "fabric")
                    : List.of(chosen.id())).orElse(List.of());
            case RESOURCE_PACK -> List.of("minecraft");
            case SHADER -> List.of("iris", "optifine", "canvas", "vanilla");
        };
    }

    private static URI trusted(String url) {
        try {
            var source = URI.create(url);
            var local = "127.0.0.1".equals(source.getHost()) || "localhost".equals(source.getHost());
            if ("https".equals(source.getScheme()) && source.getHost() != null
                    || "http".equals(source.getScheme()) && local) {
                return source;
            }
        } catch (IllegalArgumentException e) {
            throw new ModrinthException("bad_download", e);
        }
        throw new ModrinthException("bad_download");
    }

    private Map<String, ProjectVersion> versionsByHash(String path, Object body) {
        Map<String, RawVersion> answer = byHash(path, body);
        var versions = new LinkedHashMap<String, ProjectVersion>();
        answer.forEach((hash, raw) -> versions.put(hash, version(raw)));
        return versions;
    }

    private Map<String, RawVersion> byHash(String path, Object body) {
        var request = request(path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body))).build();
        return web.json(request, new TypeToken<Map<String, RawVersion>>() {}.getType());
    }

    private <T> T get(String path, Type type) {
        return web.json(request(path).build(), type);
    }

    private HttpRequest.Builder request(String path) {
        return web.request(URI.create(base + path));
    }

    private static Project project(Detail detail, String author) {
        var links = new LinkedHashMap<String, String>();
        Stream.of(Map.entry("source", text(detail.source())), Map.entry("issues", text(detail.issues())),
                        Map.entry("wiki", text(detail.wiki())), Map.entry("discord", text(detail.discord())))
                .filter(link -> !link.getValue().isEmpty())
                .forEach(link -> links.put(link.getKey(), link.getValue()));
        var gallery = list(detail.gallery()).stream()
                .sorted(Comparator.comparingInt(Image::ordering))
                .map(Image::url).filter(Objects::nonNull).toList();
        return new Project(ModRecord.Source.MODRINTH, required(detail.id()), required(detail.slug()),
                required(detail.title()), author,
                text(detail.description()), text(detail.body()), text(detail.iconUrl()), detail.downloads(),
                detail.followers(), detail.license() == null ? "" : text(detail.license().id()),
                Categories.library(list(detail.categories()), detail.title(), detail.slug(), detail.description())
                        ? list(detail.categories())
                        : Categories.notLibraries(list(detail.categories())),
                gallery, links, text(detail.updated()),
                side(detail.client(), detail.server()), text(detail.published()),
                ContentKind.ofProjectType(detail.type()));
    }

    private static String side(String client, String server) {
        if ("unsupported".equals(client)) {
            return "server";
        }
        return "unsupported".equals(server) ? "client" : "both";
    }

    private static ProjectVersion version(RawVersion raw) {
        var file = required(raw).files() == null ? null : raw.files().stream()
                .sorted(Comparator.comparing((RawFile candidate) -> !candidate.primary()))
                .findFirst().orElse(null);
        required(file);
        var dependencies = list(raw.dependencies()).stream()
                .map(entry -> new ProjectVersion.Dependency(entry.projectId(), entry.versionId(), text(entry.type())))
                .toList();
        return new ProjectVersion(ModRecord.Source.MODRINTH, required(raw.id()), required(raw.projectId()),
                text(raw.name()),
                text(raw.number()), required(raw.type()), required(raw.published()), text(raw.changelog()),
                list(raw.loaders()), list(raw.gameVersions()), dependencies,
                new FileRef(required(file.url()), required(file.filename()),
                        "sha512",
                        required(required(file.hashes()).sha512()), file.size()));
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
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
