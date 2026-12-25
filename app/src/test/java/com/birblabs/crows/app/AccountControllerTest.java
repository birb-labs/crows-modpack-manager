package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.Account;
import com.birblabs.crows.account.AccountService;
import com.birblabs.crows.account.AccountStore;
import com.birblabs.crows.account.ApiClient;
import com.birblabs.crows.account.FakeServer;
import com.birblabs.crows.account.Session;
import com.google.gson.Gson;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AccountControllerTest {
    private static final Account ACCOUNT = new Gson().fromJson(FakeServer.ACCOUNT, Account.class);

    private final FakeServer server = new FakeServer();
    private final LinkedBlockingQueue<Runnable> ui = new LinkedBlockingQueue<>();
    private final List<URI> opened = new ArrayList<>();
    private AccountStore store;
    private AccountController controller;
    private final Drafts drafts = new Drafts();

    @TempDir
    Path dir;

    @BeforeEach
    void start() {
        store = new AccountStore(dir);
        store.setServer(server.uri());
        controller = new AccountController(new AccountService(store, ApiClient::new), Runnable::run, ui::add, opened::add, drafts,
                () -> {});
    }

    @AfterEach
    void stop() {
        controller.cancelSignIn();
        server.close();
    }

    private void drain() {
        for (var task = ui.poll(); task != null; task = ui.poll()) {
            task.run();
        }
    }

    private void await(BooleanSupplier condition) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            var task = ui.poll(50, TimeUnit.MILLISECONDS);
            if (task != null) {
                task.run();
            }
        }
        assertTrue(condition.getAsBoolean());
    }

    private void signedIn() {
        store.save(new AccountStore.Stored("token", ACCOUNT));
        server.json("/api/me", 200, FakeServer.ACCOUNT);
        controller.start();
        drain();
    }

    private static int port(URI url) {
        return Integer.parseInt(url.getQuery().replaceAll(".*&port=(\\d+).*", "$1"));
    }

    private static int visit(URI login, String code) throws IOException, InterruptedException {
        var state = login.getQuery().replaceAll(".*&state=([^&]+).*", "$1");
        var callback = URI.create("http://127.0.0.1:" + port(login) + "/callback?code=" + code + "&state=" + state);
        try (var http = HttpClient.newHttpClient()) {
            return http.send(HttpRequest.newBuilder(callback).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }

    @Test
    void signsInThroughTheBrowser() throws Exception {
        server.json("/api/token", 200, "{\"token\":\"abc\",\"account\":" + FakeServer.ACCOUNT + "}");
        controller.start();

        controller.signIn("pt-BR");

        assertTrue(controller.state().waitingBrowser());
        assertEquals(opened.getFirst(), controller.state().loginUrl());
        assertEquals(200, visit(opened.getFirst(), "xyz"));
        await(() -> controller.state().session() instanceof Session.SignedIn);
        assertFalse(controller.state().waitingBrowser());
        assertNull(controller.state().loginUrl());
        assertEquals("abc", store.load().orElseThrow().token());
    }

    @Test
    void keepsOnlyOneBrowserLoginWaiting() {
        controller.start();
        controller.signIn("en-US");
        controller.signIn("en-US");
        drain();

        assertThrows(IOException.class, () -> visit(opened.getFirst(), "old"));
        assertTrue(controller.state().waitingBrowser());

        controller.cancelSignIn();
        drain();

        assertFalse(controller.state().waitingBrowser());
        assertNull(controller.state().messageKey());
        assertEquals(new Session.SignedOut(Session.Reason.NONE), controller.state().session());
        assertThrows(IOException.class, () -> visit(opened.getLast(), "old"));
    }

    @Test
    void staysSignedInWhenAnActionFindsNoNetwork() {
        signedIn();
        var before = controller.state().session();
        server.close();

        controller.run(() -> new ApiClient(server.uri(), () -> "token").friends(), friends -> {});
        drain();

        assertEquals("error.offline", controller.state().messageKey());
        assertEquals(before, controller.state().session());
        assertFalse(controller.state().busy());
    }

    @Test
    void returnsToTheEntryScreenWhenTheSessionEnded() {
        signedIn();
        server.json("/api/friends", 401, "{\"error\":\"unauthorized\"}");

        controller.run(() -> new ApiClient(server.uri(), () -> "token").friends(), friends -> {});
        drain();

        assertEquals(new Session.SignedOut(Session.Reason.EXPIRED), controller.state().session());
        assertTrue(store.load().isEmpty());
    }

    @Test
    void namesTheProblemTheServerReported() {
        signedIn();
        server.json("/api/friends", 409, "{\"error\":\"username_taken\"}");

        controller.run(() -> new ApiClient(server.uri(), () -> "token").friends(), friends -> {});
        drain();

        assertEquals("error.username_taken", controller.state().messageKey());

        controller.changeServer("http://example.com");
        drain();

        assertEquals("error.invalid_server", controller.state().messageKey());
    }

    @Test
    void opensWithoutTheNetwork() {
        store.save(new AccountStore.Stored("token", ACCOUNT));
        server.close();

        controller.start();
        drain();

        assertEquals(new Session.SignedIn(ACCOUNT, true), controller.state().session());
        assertNull(controller.state().messageKey());
    }

    @Test
    void forgetsTheAccountOnSignOut() {
        signedIn();

        controller.signOut();
        drain();

        assertEquals(new Session.SignedOut(Session.Reason.NONE), controller.state().session());
        assertTrue(store.load().isEmpty());
    }

    private void answersChange(String path) {
        server.json(path, 204, "");
    }

    private String sent(String path) {
        return server.requests.stream().filter(request -> request.path().equals(path)).findFirst().map(FakeServer.Request::text)
                .orElse(null);
    }

    @Test
    void savesOnlyTheChangedProfileFields() {
        signedIn();
        answersChange("/api/me/profile");
        controller.saveProfile();
        drain();
        assertNull(sent("/api/me/profile"));

        drafts.set("profile.bio", "  new bio ");
        drafts.set("profile.firstName", "Ana");
        drafts.set("profile.state", " ");
        controller.saveProfile();
        drain();

        assertEquals("{\"bio\":\"new bio\"}", sent("/api/me/profile"));
        assertEquals("gone", drafts.get("profile.bio", "gone"));
    }

    @Test
    void aDoneChangeForgetsThePasswordAndClosesThePanel() {
        signedIn();
        answersChange("/api/me/username");
        controller.openPanel("username");
        drafts.set("username.new", " ana2 ");
        drafts.set("username.password", "open sesame");

        controller.changeUsername();
        drain();

        var body = sent("/api/me/username");
        assertTrue(body.matches("\\{\"key\":\"[\\w-]{43}\",\"username\":\"ana2\"}"), body);
        assertEquals("", drafts.get("username.password"));
        assertNull(controller.state().openPanel());
        assertNull(controller.state().messageKey());
    }

    @Test
    void aWrongPasswordKeepsThePanelOpen() {
        signedIn();
        server.json("/api/me/email", 403, "{\"error\":\"wrong_password\"}");
        controller.openPanel("email");
        drafts.set("email.new", "new@example.com");
        drafts.set("email.password", "nope nope");

        controller.changeEmail();
        drain();

        assertEquals("error.wrong_password", controller.state().messageKey());
        assertEquals("email", controller.state().openPanel());
    }

    @Test
    void checksTheNewPasswordBeforeSendingAnything() {
        signedIn();
        answersChange("/api/me/password");
        drafts.set("password.current", "old password");
        drafts.set("password.new", "short");
        drafts.set("password.confirm", "short");
        controller.changePassword();
        drain();
        assertEquals("error.invalid_password", controller.state().messageKey());

        drafts.set("password.new", "long enough");
        controller.changePassword();
        drain();
        assertEquals("error.password_mismatch", controller.state().messageKey());
        assertNull(sent("/api/me/password"));

        drafts.set("password.confirm", "long enough");
        controller.changePassword();
        drain();
        var body = sent("/api/me/password");
        assertTrue(body.matches("\\{\"key\":\"[\\w-]{43}\",\"newKey\":\"[\\w-]{43}\",\"newSalt\":\"[\\w-]{22}\"}"), body);
    }

    @Test
    void deletingTheAccountReturnsToTheEntryScreen() {
        signedIn();
        answersChange("/api/me/delete");
        drafts.set("delete.password", "open sesame");

        controller.deleteAccount();
        drain();

        assertEquals(new Session.SignedOut(Session.Reason.NONE), controller.state().session());
        assertTrue(store.load().isEmpty());
    }

    @Test
    void opensTheBrowserToAddAPasskey() {
        signedIn();
        server.json("/api/me/passkeys/link", 200, "{\"url\":\"" + server.uri() + "/passkey#t\"}");
        drafts.set("passkeys.password", "open sesame");

        controller.addPasskey();
        drain();

        assertEquals(List.of(URI.create(server.uri() + "/passkey#t")), opened);
        assertEquals("", drafts.get("passkeys.password"));
    }

    @Test
    void forgetsRecoveryCodesWhenThePanelCloses() {
        signedIn();
        server.json("/api/me/recovery", 200, "{\"recoveryCodes\":[\"a\",\"b\"]}");
        controller.openPanel("mfa");
        drafts.set("mfa.password", "open sesame");
        controller.newRecoveryCodes();
        drain();
        assertEquals(List.of("a", "b"), controller.state().recoveryCodes());

        controller.openPanel("mfa");

        assertEquals(List.of(), controller.state().recoveryCodes());
    }

    @Test
    void asksForThePasswordBeforeAnySensitiveChange() {
        signedIn();
        controller.disableTotp();
        drain();

        assertEquals("error.wrong_password", controller.state().messageKey());
        assertNull(sent("/api/me/totp/disable"));
    }
}
