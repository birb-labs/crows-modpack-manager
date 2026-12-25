package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AccountServiceTest {
    private static final String INFO = "{\"name\":\"Home\",\"api\":1,\"registrationOpen\":false}";

    private final FakeServer server = new FakeServer();
    private AccountStore store;
    private AccountService service;

    @TempDir
    Path dir;

    @BeforeEach
    void start() {
        store = new AccountStore(dir);
        store.setServer(server.uri());
        service = new AccountService(store, ApiClient::new);
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private void signedIn() {
        store.save(new AccountStore.Stored("token", AccountStoreTest.ACCOUNT));
    }

    @Test
    void reopensWithoutTheNetwork() {
        signedIn();

        assertEquals(new Session.SignedIn(AccountStoreTest.ACCOUNT, false), service.restore());
        assertTrue(server.requests.isEmpty());
    }

    @Test
    void startsSignedOutWithoutAStoredAccount() {
        assertEquals(new Session.SignedOut(Session.Reason.NONE), service.restore());
        assertEquals(new Session.SignedOut(Session.Reason.NONE), service.refresh());
    }

    @Test
    void staysSignedInWhileTheServerCannotAnswer() {
        signedIn();
        server.json("/api/me", 500, "{\"error\":\"server_error\"}");
        assertEquals(new Session.SignedIn(AccountStoreTest.ACCOUNT, true), service.refresh());

        server.close();
        assertEquals(new Session.SignedIn(AccountStoreTest.ACCOUNT, true), service.refresh());
        assertTrue(store.load().isPresent());
    }

    @Test
    void signsOutWhenTheServerEndedTheSession() {
        signedIn();
        server.json("/api/me", 401, "{\"error\":\"unauthorized\"}");

        assertEquals(new Session.SignedOut(Session.Reason.EXPIRED), service.refresh());
        assertTrue(store.load().isEmpty());
    }

    @Test
    void picksUpChangesMadeOnTheServer() {
        signedIn();
        server.json("/api/me", 200, ApiClientTest.ACCOUNT.replace("\"role\":\"admin\"", "\"role\":\"editor\""));

        var session = (Session.SignedIn) service.refresh();

        assertEquals(Role.EDITOR, session.account().role());
        assertEquals(Role.EDITOR, store.load().orElseThrow().account().role());
        assertEquals("Bearer token", server.last().authorization());
    }

    @Test
    void storesTheSessionAfterTheBrowserLogin() {
        store.setGuest(true);
        server.json("/api/token", 200, "{\"token\":\"abc\",\"account\":" + ApiClientTest.ACCOUNT + "}");

        var session = service.signIn("code", "verifier");

        assertEquals(new Session.SignedIn(AccountStoreTest.ACCOUNT, false), session);
        assertEquals("abc", store.load().orElseThrow().token());
        assertFalse(store.guest());
        assertNull(server.last().authorization());
        assertTrue(server.last().text().startsWith("{\"code\":\"code\",\"verifier\":\"verifier\",\"device\":\""));
    }

    @Test
    void signsOutEvenOffline() {
        signedIn();
        server.close();

        assertEquals(new Session.SignedOut(Session.Reason.NONE), service.signOut());
        assertTrue(store.load().isEmpty());
    }

    @Test
    void remembersTheGuestChoice() {
        assertEquals(new Session.Guest(), service.continueAsGuest());

        assertEquals(new Session.Guest(), new AccountService(new AccountStore(dir), ApiClient::new).restore());
    }

    @Test
    void movesToAnotherServerAndSignsOutOfTheOldOne() {
        signedIn();
        try (var other = new FakeServer()) {
            other.json("/api/info", 200, INFO);

            assertEquals(new Session.SignedOut(Session.Reason.NONE), service.changeServer(other.uri() + "/"));
            assertEquals(other.uri(), service.server());
            assertNull(other.last().authorization());
        }
        assertEquals("/api/logout", server.last().path());
        assertTrue(store.load().isEmpty());
    }

    @Test
    void keepsTheCurrentServerWhenTheNewOneIsNoGood() {
        signedIn();
        try (var other = new FakeServer()) {
            other.reply("/api/info", 200, "text/html", "<html></html>".getBytes());
            assertThrows(ApiException.class, () -> service.changeServer(other.uri().toString()));

            other.json("/api/info", 200, INFO.replace("\"api\":1", "\"api\":2"));
            var error = assertThrows(ApiException.class, () -> service.changeServer(other.uri().toString()));
            assertEquals("update_required", error.code());
        }
        assertThrows(IllegalArgumentException.class, () -> service.changeServer("http://example.com"));
        assertEquals(server.uri(), service.server());
        assertTrue(store.load().isPresent());
    }

    @Test
    void keepsTheSessionWhenTheServerDoesNotChange() {
        signedIn();

        assertEquals(new Session.SignedIn(AccountStoreTest.ACCOUNT, false), service.changeServer(server.uri().toString()));
        assertTrue(server.requests.isEmpty());
    }

    @Test
    void aLoginPageInTheWayDoesNotSignOut() {
        signedIn();
        server.reply("/api/me", 401, "text/html", "<html>Sign in to the network</html>".getBytes());

        assertEquals(new Session.SignedIn(AccountStoreTest.ACCOUNT, true), service.refresh());
        assertTrue(store.load().isPresent());
    }

    @Test
    void refusesToSignInToANewerServer() {
        server.json("/api/info", 200, INFO.replace("\"api\":1", "\"api\":2"));

        var error = assertThrows(ApiException.class, () -> service.signIn("code", "verifier"));

        assertEquals("update_required", error.code());
        assertEquals("/api/info", server.last().path());
        assertTrue(store.load().isEmpty());
    }

    @Test
    void tellsWhenTheServerIsNewerThanTheProgram() {
        server.json("/api/info", 200, INFO);
        assertFalse(service.outdated());

        server.json("/api/info", 200, INFO.replace("\"api\":1", "\"api\":2"));
        assertTrue(service.outdated());

        server.close();
        assertFalse(service.outdated());
    }
}
