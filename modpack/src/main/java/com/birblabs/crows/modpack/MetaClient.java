package com.birblabs.crows.modpack;

import java.net.URI;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** The version lists Prism itself installs from. */
public final class MetaClient {
    public static final URI DEFAULT = URI.create("https://meta.prismlauncher.org/v1");

    private record Require(String uid, String equals) {}

    private record Entry(String version, String type, boolean recommended, String releaseTime,
            List<Require> requires) {}

    private record Index(List<Entry> versions) {}

    private record Component(List<Integer> compatibleJavaMajors) {}

    public record LoaderVersion(String version, boolean recommended) {}

    private final Web web;
    private final String base;

    public MetaClient(URI base, String userAgent) {
        this.web = new Web(userAgent);
        this.base = base.toString().replaceAll("/+$", "");
    }

    public List<String> minecraft() {
        return index("net.minecraft").stream()
                .filter(entry -> "release".equals(entry.type()))
                .sorted(Comparator.comparing(MetaClient::released).reversed())
                .map(Entry::version)
                .toList();
    }

    public List<LoaderVersion> versions(Loader loader, String minecraft) {
        // Forge and NeoForge are built for one game version; the others serve them all.
        var bound = loader == Loader.FORGE || loader == Loader.NEOFORGE;
        return index(loader.uid()).stream()
                .filter(entry -> !bound || entry.requires() != null && entry.requires().stream()
                        .anyMatch(require -> "net.minecraft".equals(require.uid())
                                && minecraft.equals(require.equals())))
                .sorted(Comparator.comparing(Entry::recommended)
                        .thenComparing(MetaClient::released)
                        .reversed())
                .map(entry -> new LoaderVersion(entry.version(), entry.recommended()))
                .toList();
    }

    public List<Integer> javaMajors(String minecraft) {
        Component component =
                web.json(web.request(URI.create(base + "/net.minecraft/" + minecraft + ".json")).build(),
                        Component.class);
        return component.compatibleJavaMajors() == null ? List.of()
                : component.compatibleJavaMajors().stream().filter(Objects::nonNull).toList();
    }

    private List<Entry> index(String uid) {
        Index index = web.json(web.request(URI.create(base + "/" + uid + "/index.json")).build(), Index.class);
        if (index.versions() == null) {
            throw new ModrinthException("server_error");
        }
        return index.versions().stream().filter(entry -> entry != null && entry.version() != null).toList();
    }

    private static OffsetDateTime released(Entry entry) {
        try {
            return entry.releaseTime() == null ? OffsetDateTime.MIN : OffsetDateTime.parse(entry.releaseTime());
        } catch (DateTimeParseException e) {
            return OffsetDateTime.MIN;
        }
    }
}
