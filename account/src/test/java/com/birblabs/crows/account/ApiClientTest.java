package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ApiClientTest {
    static final String ACCOUNT = FakeServer.ACCOUNT;


    private final FakeServer server = new FakeServer();
    private String token = "t";
    private final ApiClient client = new ApiClient(server.uri(), () -> token);

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void sendsTheTokenAndReadsTheAccount() {
        server.json("/api/me", 200, ACCOUNT);

        var account = client.me();

        assertEquals("Bearer t", server.last().authorization());
        assertEquals(Role.ADMIN, account.role());
        assertTrue(account.role().managesUsers());
        assertEquals("Ana", account.profile().firstName());
        assertEquals(Visibility.FRIENDS, account.visibilityOf(ProfileField.FIRST_NAME));
        assertEquals(Visibility.ME, account.visibilityOf(ProfileField.PHONE));
        assertEquals("Laptop", account.passkeys().getFirst().name());
        assertEquals(600_000, account.kdf().iterations());
        assertNull(account.avatarVersion());
    }

    @Test
    void sendsNoTokenWhenSignedOut() {
        token = null;
        server.json("/api/info", 200, "{\"name\":\"Birb Labs\",\"api\":1,\"registrationOpen\":true}");

        assertEquals(new ServerInfo("Birb Labs", 1, true), client.info());
        assertNull(server.last().authorization());
    }

    @Test
    void reportsTheServerErrorCode() {
        server.json("/api/me", 401, "{\"error\":\"unauthorized\"}");

        var error = assertThrows(ApiException.class, client::me);

        assertEquals(401, error.status());
        assertEquals("unauthorized", error.code());
    }

    @Test
    void refusesAnswersThatAreNotFromACrowsServer() {
        server.reply("/api/me", 502, "text/html", "<html>bad gateway</html>".getBytes());
        assertEquals("server_error", assertThrows(ApiException.class, client::me).code());

        for (var body : new String[] {"<html>welcome</html>", "{\"hello\":\"world\"}", "[]", ""}) {
            server.reply("/api/info", 200, "text/html", body.getBytes());
            assertEquals("server_error", assertThrows(ApiException.class, client::info).code(), body);
        }
    }

    @Test
    void reportsAnUnreachableServerAsOffline() {
        server.close();

        assertThrows(OfflineException.class, client::me);
    }

    @Test
    void sendsOnlyWhatChanges() {
        client.updateProfile(Map.of("bio", "hello"), Map.of(ProfileField.FIRST_NAME, Visibility.FRIENDS));
        assertEquals("PATCH", server.last().method());
        assertEquals("{\"bio\":\"hello\",\"visibility\":{\"firstName\":\"friends\"}}", server.last().text());

        client.updateUser("u2", null, true);
        assertEquals("/api/admin/users/u2", server.last().path());
        assertEquals("{\"disabled\":true}", server.last().text());

        client.updateUser("u2", Role.EDITOR, null);
        assertEquals("{\"role\":\"editor\"}", server.last().text());
    }

    @Test
    void encodesWhatGoesIntoTheAddress() {
        server.json("/api/users/search?q=a%20b%26c", 200, "[{\"id\":\"u2\",\"username\":\"bo\",\"role\":\"member\"}]");

        assertEquals(List.of(new Person("u2", "bo", Role.MEMBER, null)), client.search("a b&c"));
    }

    @Test
    void readsAnAvatarOrNothing() {
        server.reply("/api/users/u2/avatar", 200, "image/png", new byte[] {1, 2, 3});
        server.json("/api/users/u3/avatar", 404, "{\"error\":\"not_found\"}");

        assertArrayEquals(new byte[] {1, 2, 3}, client.avatar("u2").orElseThrow());
        assertEquals(Optional.empty(), client.avatar("u3"));
    }

    @Test
    void opensOnlyPasskeyLinksOfTheSameServer() {
        server.json("/api/me/passkeys/link", 200, "{\"url\":\"" + server.uri() + "/passkey#abc\"}");
        assertEquals(server.uri() + "/passkey#abc", client.passkeyLink("key").toString());

        for (var url : new String[] {"file:///etc/passwd", "https://evil.example/passkey#abc", "javascript:alert(1)"}) {
            server.json("/api/me/passkeys/link", 200, "{\"url\":\"" + url + "\"}");
            assertThrows(ApiException.class, () -> client.passkeyLink("key"), url);
        }
    }

    @Test
    void givesUpOnAnAnswerThatStopsHalfway() throws IOException {
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            var stalled = new Thread(() -> {
                try {
                    var peer = socket.accept();
                    peer.getInputStream().read(new byte[8192]);
                    peer.getOutputStream()
                            .write("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n{".getBytes(StandardCharsets.US_ASCII));
                    peer.getOutputStream().flush();
                } catch (IOException e) {
                    // The test ends by closing the socket.
                }
            });
            stalled.setDaemon(true);
            stalled.start();
            var uri = URI.create("http://127.0.0.1:" + socket.getLocalPort());
            var impatient = new ApiClient(uri, () -> null, Duration.ofMillis(300));

            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertThrows(OfflineException.class, impatient::me));
        }
    }
}
