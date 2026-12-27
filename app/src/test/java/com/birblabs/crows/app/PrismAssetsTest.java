package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PrismAssetsTest {
    static final String SVG = """
            <svg xmlns="http://www.w3.org/2000/svg" width="24" height="24">
              <rect width="24" height="24" fill="#00ff00"/>
            </svg>""";

    @TempDir
    Path dir;

    private final Map<String, byte[]> files = new HashMap<>();
    private final List<String> requests = new ArrayList<>();
    private HttpServer server;

    @BeforeEach
    void serve() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            var path = exchange.getRequestURI().getPath();
            requests.add(path);
            var body = files.get(path);
            exchange.sendResponseHeaders(body == null ? 404 : 200, body == null ? -1 : body.length);
            if (body != null) {
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private PrismAssets assets() {
        return new PrismAssets(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"),
                dir.resolve("cache"));
    }

    private static byte[] png() throws IOException {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), "png", output);
        return output.toByteArray();
    }

    @Test
    void a_drawing_is_fetched_once_and_kept_as_a_picture() throws IOException {
        files.put("/scalable/instances/flame.svg", SVG.getBytes(StandardCharsets.UTF_8));

        var first = assets().png("flame").orElseThrow();
        var second = assets().png("flame").orElseThrow();

        assertEquals(first, second);
        assertEquals(128, ImageIO.read(first.toFile()).getWidth());
        assertEquals(List.of("/scalable/instances/flame.svg"), requests);
    }

    @Test
    void the_default_icon_is_the_grass_block_and_some_come_as_pictures() throws IOException {
        files.put("/scalable/instances/grass.svg", SVG.getBytes(StandardCharsets.UTF_8));
        files.put("/128x128/instances/forge.png", png());

        assertTrue(assets().png("default").isPresent());
        assertTrue(assets().png("forge").isPresent());
    }

    @Test
    void what_cannot_be_had_is_left_out() throws IOException {
        files.put("/scalable/instances/bee.svg", new byte[1024 * 1024 + 1]);
        var assets = assets();

        assertEquals(Optional.empty(), assets.png("chicken"));
        assertEquals(Optional.empty(), assets.png("chicken"));
        assertEquals(Optional.empty(), assets.png("bee"));
        assertEquals(Optional.empty(), assets.png("../secret"));
        assertEquals(List.of("/scalable/instances/chicken.svg", "/scalable/instances/bee.svg"), requests);
        try (var kept = Files.exists(dir.resolve("cache")) ? Files.list(dir.resolve("cache")) : null) {
            assertTrue(kept == null || kept.findAny().isEmpty());
        }
    }

    @Test
    void a_local_drawing_can_be_shown() throws IOException {
        var file = Files.writeString(dir.resolve("mine.svg"), SVG);

        var bytes = PrismAssets.drawable(file);

        assertEquals("PNG", new String(bytes, 1, 3, StandardCharsets.US_ASCII));
    }
}
