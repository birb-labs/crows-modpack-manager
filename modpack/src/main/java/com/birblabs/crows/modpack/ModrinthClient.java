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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

public final class ModrinthClient {
    public static final URI DEFAULT = URI.create("https://api.modrinth.com/v2");

    private static final Gson GSON = new Gson();
    private static final Duration CALL = Duration.ofSeconds(20);
    private static final Duration DOWNLOAD = Duration.ofMinutes(10);
    private static final int PAGE = 20;
    private static final int BATCH = 100;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final String base;
    private final String userAgent;

    public ModrinthClient(URI base, String userAgent) {
        this.base = base.toString().replaceAll("/+$", "");
        this.userAgent = userAgent;
    }

    private record Hit(@SerializedName("project_id") String projectId, String slug, String title, String author,
            String description, @SerializedName("icon_url") String iconUrl, long downloads, long follows,
            List<String> categories, @SerializedName("date_modified") String updated,
            @SerializedName("client_side") String client, @SerializedName("server_side") String server) {}

    private record Hits(List<Hit> hits) {}

    private record License(String id) {}

    private record Image(String url, int ordering) {}

    private record Detail(String id, String slug, String title, String description, String body,
            @SerializedName("icon_url") String iconUrl, long downloads, long followers, License license,
            List<String> categories, List<Image> gallery, @SerializedName("source_url") String source,
            @SerializedName("issues_url") String issues, @SerializedName("wiki_url") String wiki,
            @SerializedName("discord_url") String discord, String updated,
            @SerializedName("client_side") String client, @SerializedName("server_side") String server) {}

    private record Member(String role, User user) {}

    private record User(String username) {}

    private record Hashes(String sha512) {}

    private record RawFile(String url, String filename, boolean primary, long size, Hashes hashes) {}

    private record RawDependency(@SerializedName("project_id") String projectId,
            @SerializedName("version_id") String versionId, @SerializedName("dependency_type") String type) {}

    private record RawVersion(String id, @SerializedName("project_id") String projectId, String name,
            @SerializedName("version_number") String number, @SerializedName("version_type") String type,
            @SerializedName("date_published") String published, String changelog, List<String> loaders,
            @SerializedName("game_versions") List<String> gameVersions, List<RawDependency> dependencies,
            List<RawFile> files) {}

    public List<Project> search(SearchQuery query) {
        var facets = new ArrayList<List<String>>();
        facets.add(List.of("project_type:" + query.kind().projectType()));
        facets.add(List.of("versions:" + query.minecraft()));
        if (query.kind() == ContentKind.MOD && query.loader().isPresent()) {
            facets.add(loaderIds(query.kind(), query.loader()).stream().map(id -> "categories:" + id).toList());
        }
        Hits found = get("/search?query=" + encode(query.text()) + "&facets=" + encode(GSON.toJson(facets))
                + "&offset=" + query.offset() + "&limit=" + PAGE, Hits.class);
        return required(found.hits()).stream()
                .map(hit -> new Project(required(hit.projectId()), required(hit.slug()), required(hit.title()),
                        text(hit.author()), text(hit.description()), "", text(hit.iconUrl()), hit.downloads(),
                        hit.follows(), "", list(hit.categories()), List.of(), Map.of(), text(hit.updated()),
                        side(hit.client(), hit.server())))
                .toList();
    }

    public Project project(String id) {
        Detail detail = get("/project/" + encode(id), Detail.class);
        var author = "";
        try {
            List<Member> members = get("/project/" + encode(id) + "/members", new TypeToken<List<Member>>() {}.getType());
            author = members.stream()
                    .sorted(Comparator.comparing((Member member) -> !"Owner".equals(member.role())))
                    .map(member -> member.user() == null ? "" : text(member.user().username()))
                    .findFirst().orElse("");
        } catch (ModrinthException e) {
            // The page is still useful without the author.
        }
        return project(detail, author);
    }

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

    public Map<String, ProjectVersion> byHashes(List<String> sha512) {
        if (sha512.isEmpty()) {
            return Map.of();
        }
        var body = new LinkedHashMap<String, Object>();
        body.put("hashes", sha512);
        body.put("algorithm", "sha512");
        return versionsByHash("/version_files", body);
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
            var request = HttpRequest.newBuilder(source).header("User-Agent", userAgent).timeout(CALL).build();
            var response = await(request, BodyHandlers.ofFile(temporary), DOWNLOAD);
            if (response.statusCode() != 200 || !sha512(temporary).equalsIgnoreCase(file.sha512())) {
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

    public static String sha512(Path file) throws IOException {
        try (var input = Files.newInputStream(file)) {
            var digest = MessageDigest.getInstance("SHA-512");
            var buffer = new byte[1 << 16];
            for (int read; (read = input.read(buffer)) > 0; ) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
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
        var request = request(path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body))).build();
        Map<String, RawVersion> answer = read(request, new TypeToken<Map<String, RawVersion>>() {}.getType());
        var versions = new LinkedHashMap<String, ProjectVersion>();
        answer.forEach((hash, raw) -> versions.put(hash, version(raw)));
        return versions;
    }

    private <T> T get(String path, Type type) {
        return read(request(path).build(), type);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(base + path)).header("User-Agent", userAgent).timeout(CALL);
    }

    private <T> T read(HttpRequest request, Type type) {
        var response = await(request, BodyHandlers.ofByteArray(), CALL);
        if (response.statusCode() / 100 != 2) {
            throw new ModrinthException("server_error");
        }
        try {
            return required(GSON.fromJson(new String(response.body(), StandardCharsets.UTF_8), type));
        } catch (JsonParseException e) {
            throw new ModrinthException("server_error", e);
        }
    }

    private <T> HttpResponse<T> await(HttpRequest request, HttpResponse.BodyHandler<T> handler, Duration limit) {
        var pending = http.sendAsync(request, handler);
        try {
            return pending.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModrinthException("offline", e);
        } catch (ExecutionException | TimeoutException e) {
            pending.cancel(true);
            throw new ModrinthException("offline", e);
        }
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
        return new Project(required(detail.id()), required(detail.slug()), required(detail.title()), author,
                text(detail.description()), text(detail.body()), text(detail.iconUrl()), detail.downloads(),
                detail.followers(), detail.license() == null ? "" : text(detail.license().id()),
                list(detail.categories()), gallery, links, text(detail.updated()),
                side(detail.client(), detail.server()));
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
        return new ProjectVersion(required(raw.id()), required(raw.projectId()), text(raw.name()),
                text(raw.number()), required(raw.type()), required(raw.published()), text(raw.changelog()),
                list(raw.loaders()), list(raw.gameVersions()), dependencies,
                new FileRef(required(file.url()), required(file.filename()),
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
