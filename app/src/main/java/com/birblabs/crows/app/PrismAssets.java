package com.birblabs.crows.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.imageio.ImageIO;

/** The icons built into Prism Launcher. It keeps none as files, so they are fetched from its release and kept. */
public final class PrismAssets {
    public static final URI RELEASE = URI.create(
            "https://raw.githubusercontent.com/PrismLauncher/PrismLauncher/12.0.0/launcher/resources/multimc/");
    public static final List<String> BUILTIN = List.of("modrinth", "chicken", "creeper", "enderpearl", "ftb_logo",
            "flame", "gear", "herobrine", "magitech", "meat", "netherstar", "skeleton", "squarecreeper", "steve",
            "diamond", "dirt", "grass", "brick", "gold", "iron", "planks", "stone", "tnt", "enderman", "fox", "bee",
            "prismlauncher", "quiltmc", "fabricmc", "neoforged", "forge", "liteloader");
    // These have no drawing, only a picture.
    private static final Set<String> RASTER = Set.of("forge", "liteloader");
    private static final int MOST_BYTES = 1024 * 1024;

    private final URI base;
    private final Path cache;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final Set<String> missing = new HashSet<>();

    public PrismAssets(URI base, Path cache) {
        this.base = base;
        this.cache = cache;
    }

    /** Waits for the download, so it is not for the screen's thread. */
    public synchronized Optional<Path> png(String key) {
        var name = key.equals("default") ? "grass" : key;
        if (!BUILTIN.contains(name) || missing.contains(name)) {
            return Optional.empty();
        }
        var file = cache.resolve(name + ".png");
        if (Files.isRegularFile(file)) {
            return Optional.of(file);
        }
        try {
            var bytes = fetch(RASTER.contains(name)
                    ? "128x128/instances/" + name + ".png"
                    : "scalable/instances/" + name + ".svg");
            Files.createDirectories(cache);
            var part = Files.createTempFile(cache, name, ".part");
            try {
                Files.write(part, asPicture(bytes));
                Files.move(part, file, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(part);
            }
            return Optional.of(file);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            missing.add(name);
        }
        return Optional.empty();
    }

    /** The content of a local icon in a form that can be shown: drawings become pictures. */
    public static byte[] drawable(Path file) throws IOException {
        if (Files.size(file) > MOST_BYTES * 4L) {
            throw new IOException("too large");
        }
        return asPicture(Files.readAllBytes(file));
    }

    private static byte[] asPicture(byte[] bytes) throws IOException {
        if (!UserIcons.svg(bytes)) {
            return bytes;
        }
        var output = new ByteArrayOutputStream();
        ImageIO.write(UserIcons.drawn(bytes), "png", output);
        return output.toByteArray();
    }

    private byte[] fetch(String path) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(base.resolve(path))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "birb-labs/crows-modpack-manager")
                .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (var body = response.body()) {
            var bytes = response.statusCode() == 200 ? body.readNBytes(MOST_BYTES + 1) : null;
            if (bytes == null || bytes.length > MOST_BYTES) {
                throw new IOException("unavailable");
            }
            return bytes;
        }
    }
}
