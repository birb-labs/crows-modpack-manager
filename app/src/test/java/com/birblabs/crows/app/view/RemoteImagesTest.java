package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.birblabs.crows.account.FakeServer;
import java.util.Base64;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RemoteImagesTest {
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAFAAH/iZk9HQAAAABJRU5ErkJggg==");

    private final FakeServer server = new FakeServer();
    private final LinkedBlockingQueue<Runnable> ui = new LinkedBlockingQueue<>();
    private int arrived;
    private final RemoteImages images = new RemoteImages(ui::add, () -> arrived++);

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
        ui.poll(5, TimeUnit.SECONDS).run();

        assertEquals(1, (int) images.get(url).getWidth());
        assertEquals(1, arrived);
        assertEquals(1, server.requests.size());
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
