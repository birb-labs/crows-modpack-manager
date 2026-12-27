package com.birblabs.crows.app.view;

import com.birblabs.crows.core.AtomicFiles;
import com.birblabs.crows.core.DataDirs;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import javafx.scene.image.Image;

/**
 * Icons and gallery pictures, fetched in the background and kept while the program is open. Those of
 * Modrinth are also kept on disk; CurseForge's terms do not allow that for its own.
 */
final class RemoteImages {
    private static final int LIMIT = 8 << 20;
    // Icons fit; gallery pictures are larger and seen once, so they would only fill the disk.
    private static final int KEPT_ON_DISK = 512 << 10;
    // Twice the width the gallery shows, so memory stays small and screens with scaling stay sharp.
    private static final int SIDE = 640;
    // More than any one page shows, or pictures would push each other out and be asked for forever.
    private static final int KEPT = 600;
    private static final long RETRY_MILLIS = 60_000;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final ExecutorService workers = Executors.newFixedThreadPool(4, task -> {
        var thread = new Thread(task, "images");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, Image> cache;
    private final Set<String> asked = new HashSet<>();
    private final Map<String, Long> failed = new HashMap<>();
    private final Consumer<Runnable> ui;
    private final Runnable arrived;
    private final LongSupplier clock;
    private final Path folder;
    private final Predicate<URI> keepable;
    private boolean announcing;

    RemoteImages(Consumer<Runnable> ui, Runnable arrived) {
        this(ui, arrived, KEPT, () -> System.nanoTime() / 1_000_000, DataDirs.current().root().resolve("images"),
                uri -> "cdn.modrinth.com".equals(uri.getHost()));
    }

    RemoteImages(Consumer<Runnable> ui, Runnable arrived, int kept, LongSupplier clock) {
        this(ui, arrived, kept, clock, null, uri -> false);
    }

    RemoteImages(Consumer<Runnable> ui, Runnable arrived, int kept, LongSupplier clock, Path folder,
            Predicate<URI> keepable) {
        this.ui = ui;
        this.arrived = arrived;
        this.clock = clock;
        this.folder = folder;
        this.keepable = keepable;
        this.cache = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Image> eldest) {
                return size() > kept;
            }
        };
    }

    /** The picture if it is already here; otherwise null, and {@code arrived} runs once it is. */
    Image get(String url) {
        var image = cache.get(url);
        var failure = failed.get(url);
        if (image != null || failure != null && clock.getAsLong() - failure < RETRY_MILLIS || !asked.add(url)) {
            return image;
        }
        failed.remove(url);
        var uri = trusted(url);
        if (uri != null) {
            workers.execute(() -> {
                var found = fetch(uri);
                ui.accept(() -> {
                    asked.remove(url);
                    if (found == null) {
                        failed.put(url, clock.getAsLong());
                    } else {
                        cache.put(url, found);
                        announce();
                    }
                });
            });
        }
        return null;
    }

    // Pictures that arrive together redraw the lists once.
    private void announce() {
        if (announcing) {
            return;
        }
        announcing = true;
        ui.accept(() -> {
            announcing = false;
            arrived.run();
        });
    }

    private static URI trusted(String url) {
        try {
            var uri = URI.create(url);
            var local = "http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost());
            return local || "https".equals(uri.getScheme()) && uri.getHost() != null ? uri : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private Image fetch(URI uri) {
        var file = folder != null && keepable.test(uri) ? folder.resolve(name(uri)) : null;
        if (file != null && Files.isRegularFile(file)) {
            try {
                var image = Icons.decode(Files.readAllBytes(file), SIDE);
                if (image != null) {
                    return image;
                }
            } catch (IOException e) {
                // Fetched again below.
            }
        }
        var request = HttpRequest.newBuilder(uri).header("User-Agent", "birb-labs/crows-modpack-manager")
                .timeout(Duration.ofSeconds(20)).build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var body = response.body()) {
                var bytes = response.statusCode() == 200 ? body.readNBytes(LIMIT + 1) : new byte[0];
                var image = bytes.length == 0 || bytes.length > LIMIT ? null : Icons.decode(bytes, SIDE);
                if (image != null && file != null && bytes.length <= KEPT_ON_DISK) {
                    keep(file, bytes);
                }
                return image;
            }
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    private static void keep(Path file, byte[] bytes) {
        try {
            Files.createDirectories(file.getParent());
            var temporary = Files.createTempFile(file.getParent(), "image", ".tmp");
            try {
                Files.write(temporary, bytes);
                AtomicFiles.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static String name(URI uri) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(uri.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
