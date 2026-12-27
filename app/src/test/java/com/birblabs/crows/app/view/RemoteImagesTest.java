package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.birblabs.crows.account.FakeServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RemoteImagesTest {
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAFAAH/iZk9HQAAAABJRU5ErkJggg==");

    private final FakeServer server = new FakeServer();
    private final LinkedBlockingQueue<Runnable> ui = new LinkedBlockingQueue<>();
    private int arrived;
    private long now;
    private final RemoteImages images = new RemoteImages(ui::add, () -> arrived++, 2, () -> now);

    private void answer() throws InterruptedException {
        ui.poll(5, TimeUnit.SECONDS).run();
        for (var task = ui.poll(); task != null; task = ui.poll()) {
            task.run();
        }
    }

    private RemoteImages kept(Path folder) {
        return new RemoteImages(ui::add, () -> arrived++, 2, () -> now, folder, uri -> uri.getPath().startsWith("/a"));
    }

    @Test
    void severalPicturesAreAnnouncedOnce() throws InterruptedException {
        server.reply("/a.png", 200, "image/png", PNG);
        server.reply("/b.png", 200, "image/png", PNG);
        images.get(server.uri() + "/a.png");
        images.get(server.uri() + "/b.png");
        while (ui.size() < 2) {
            Thread.sleep(10);
        }

        answer();

        assertEquals(1, arrived);
    }

    @Test
    void aPictureThatMayBeKeptIsNotFetchedAgain(@TempDir Path folder) throws InterruptedException {
        server.reply("/a.png", 200, "image/png", PNG);
        server.reply("/b.png", 200, "image/png", PNG);
        var first = kept(folder);
        first.get(server.uri() + "/a.png");
        answer();
        first.get(server.uri() + "/b.png");
        answer();

        var again = kept(folder);
        again.get(server.uri() + "/a.png");
        answer();
        again.get(server.uri() + "/b.png");
        answer();

        assertEquals(1, (int) again.get(server.uri() + "/a.png").getWidth());
        assertEquals(List.of("/a.png", "/b.png", "/b.png"),
                server.requests.stream().map(FakeServer.Request::path).toList());
    }

    // Gallery pictures are large and seen once; keeping them would fill the disk.
    @Test
    void aLargePictureIsNotKeptOnDisk(@TempDir Path folder) throws InterruptedException {
        server.reply("/a.png", 200, "image/png", Arrays.copyOf(PNG, 600_000));
        var first = kept(folder);
        first.get(server.uri() + "/a.png");
        answer();
        assertNotNull(first.get(server.uri() + "/a.png"));

        kept(folder).get(server.uri() + "/a.png");
        answer();

        assertEquals(2, server.requests.size());
    }

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void fetchesOnceAndSaysWhenItArrived() throws InterruptedException {
        server.reply("/a.png", 200, "image/png", PNG);
        var url = server.uri() + "/a.png";

        assertNull(images.get(url));
        assertNull(images.get(url));
        answer();

        assertEquals(1, (int) images.get(url).getWidth());
        assertEquals(1, arrived);
        assertEquals(1, server.requests.size());
    }

    @Test
    void triesAFailedPictureAgainAfterAWhile() throws InterruptedException {
        server.reply("/a.png", 500, "text/plain", PNG);
        var url = server.uri() + "/a.png";
        images.get(url);
        answer();

        images.get(url);
        assertEquals(1, server.requests.size());

        server.reply("/a.png", 200, "image/png", PNG);
        now += 61_000;
        images.get(url);
        answer();

        assertEquals(1, (int) images.get(url).getWidth());
    }

    @Test
    void keepsOnlySoManyPictures() throws InterruptedException {
        for (var name : new String[] {"/a.png", "/b.png", "/c.png"}) {
            server.reply(name, 200, "image/png", PNG);
            images.get(server.uri() + name);
            answer();
        }

        assertNotNull(images.get(server.uri() + "/c.png"));
        assertNull(images.get(server.uri() + "/a.png"));
    }

    @Test
    void shrinksPicturesLargerThanTheScreenShowsThem() throws Exception {
        var wide = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2000, 1000, BufferedImage.TYPE_INT_RGB), "png", wide);
        server.reply("/wide.png", 200, "image/png", wide.toByteArray());
        images.get(server.uri() + "/wide.png");
        answer();

        var image = images.get(server.uri() + "/wide.png");

        assertEquals(640, (int) image.getWidth());
        assertEquals(320, (int) image.getHeight());
    }

    @Test
    void asksOnlyHttpsOrThisMachine() {
        assertNull(images.get("http://example.com/a.png"));
        assertNull(images.get("file:///etc/passwd"));
        assertNull(images.get("not a url"));
        assertNull(images.get(""));
        assertEquals(0, ui.size());
    }
}
