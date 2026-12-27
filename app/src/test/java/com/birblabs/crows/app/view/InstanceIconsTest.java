package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.app.PrismAssets;
import com.birblabs.crows.modpack.Instance;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstanceIconsTest {
    @TempDir
    Path dir;

    private final List<String> requests = new ArrayList<>();
    private HttpServer server;

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    @BeforeEach
    void serve() throws IOException {
        var svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"8\" height=\"8\"><rect width=\"8\" height=\"8\"/></svg>"
                .getBytes(StandardCharsets.UTF_8);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI().getPath());
            exchange.sendResponseHeaders(200, svg.length);
            exchange.getResponseBody().write(svg);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private InstanceIcons icons() {
        var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        return new InstanceIcons(new PrismAssets(base, dir.resolve("cache")), Runnable::run);
    }

    private static Instance instance(String iconKey) {
        return new Instance(Path.of("a"), "Alpha", iconKey, "1.21.1", Optional.empty(), "");
    }

    private static boolean shows(Node node) {
        return ((StackPane) node).getChildren().getFirst() instanceof ImageView;
    }

    @Test
    void theFileOfTheUserWinsOverTheBuiltInOne() {
        FxToolkit.run(() -> {
            var file = dir.resolve("flame.png");
            try {
                ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB), "png", file.toFile());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }

            var node = icons().node(instance("flame"), Optional.of(file), 40);

            assertTrue(shows(node));
            assertEquals(List.of(), requests);
        });
    }

    @Test
    void aBuiltInIconIsFetched() {
        FxToolkit.run(() -> {
            var node = icons().node(instance("flame"), Optional.empty(), 40);

            assertTrue(shows(node));
            assertEquals(List.of("/scalable/instances/flame.svg"), requests);
        });
    }

    @Test
    void anUnknownKeyShowsTheInitial() {
        FxToolkit.run(() -> {
            var node = icons().node(instance("gone"), Optional.empty(), 40);

            assertTrue(!shows(node));
            assertEquals(List.of(), requests);
        });
    }

    @Test
    void aLoaderShowsItsLogoAndNamesItself() {
        FxToolkit.run(() -> {
            var drawn = (Label) icons().loader("neoforge", 16);
            var unknown = (Label) icons().loader("iris", 16);

            assertEquals("loader-neoforge", drawn.getId());
            assertTrue(drawn.getGraphic() instanceof ImageView);
            assertEquals("NeoForge", drawn.getTooltip().getText());
            assertEquals("NeoForge", drawn.getAccessibleText());
            assertEquals(List.of("/scalable/instances/neoforged.svg"), requests);
            assertEquals("Iris", unknown.getText());
        });
    }
}
