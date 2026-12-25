package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ApiClientTest {
    static final String ACCOUNT = """
            {"id":"u1","username":"ana","email":"ana@example.com","role":"admin","totp":true,"recoveryCodesLeft":8,
             "passwordChangedAt":1700000000000,"passkeys":[{"id":"p1","name":"Laptop","createdAt":1,"lastUsedAt":null}],
             "profile":{"bio":"hi","gender":"","pronouns":"","phone":"","firstName":"Ana","middleName":"","lastName":"",
                        "country":"BR","state":""},
             "visibility":{"avatar":"all","firstName":"friends","somethingNew":"all"},
             "pendingRequests":2,"avatarVersion":null,"kdf":{"salt":"AAECAwQFBgcICQoLDA0ODw","iterations":600000},
             "addedLater":{"x":1}}""";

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
}
