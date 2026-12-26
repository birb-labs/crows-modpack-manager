package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
import com.birblabs.crows.account.Role;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.app.view.Tab;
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
    void onlyWebAndMailLinksOfAProfileAreOpened() {
        for (var url : List.of("https://example.com/a", "mailto:a@example.com", "file:///etc/passwd",
                "javascript:alert(1)", "not a url", "relative")) {
            controller.openLink(url);
        }

        assertEquals(List.of(URI.create("https://example.com/a"), URI.create("mailto:a@example.com")), opened);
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
        drafts.set("profile.xenogender", "Astralgender");
        controller.saveProfile();
        drain();

        assertEquals("{\"bio\":\"new bio\"}", sent("/api/me/profile"));
        assertEquals("gone", drafts.get("profile.bio", "gone"));
        assertEquals("gone", drafts.get("profile.xenogender", "gone"));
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
    void newRecoveryCodesDoNotSendASetUpAccountBackToTheSetupScreen() {
        store.save(new AccountStore.Stored("token", ACCOUNT));
        var secured = FakeServer.ACCOUNT.replace("\"totp\":true", "\"totp\":true,\"mfaRequired\":true");
        server.json("/api/me", 200, secured);
        controller.start();
        drain();
        server.json("/api/me/recovery", 200, "{\"recoveryCodes\":[\"a\"]}");
        controller.opened(Tab.PROFILE);
        controller.openPanel("mfa");
        drafts.set("mfa.password", "open sesame");

        controller.newRecoveryCodes();
        drain();

        assertEquals(List.of("a"), controller.state().recoveryCodes());
        assertFalse(controller.state().held());
    }

    @Test
    void asksForThePasswordBeforeAnySensitiveChange() {
        signedIn();
        controller.disableTotp();
        drain();

        assertEquals("error.wrong_password", controller.state().messageKey());
        assertNull(sent("/api/me/totp/disable"));
    }

    private static final String BRUNO = "{\"id\":\"u2\",\"username\":\"bruno\",\"role\":\"editor\",\"avatarVersion\":null}";

    private static String friends(String friends, String incoming) {
        return "{\"friends\":[" + friends + "],\"incoming\":[" + incoming + "],\"outgoing\":[]}";
    }

    private static String users(boolean open) {
        return "{\"users\":[{\"id\":\"u2\",\"username\":\"bruno\",\"email\":\"b@example.com\",\"role\":\"editor\","
                + "\"disabled\":false,\"pending\":false,\"lastLoginAt\":null}],\"registrationOpen\":" + open + "}";
    }

    private boolean requested(String method, String path) {
        return server.requests.stream().anyMatch(request -> request.method().equals(method) && request.path().equals(path));
    }

    private static final String UNSECURED = FakeServer.ACCOUNT
            .replace("\"totp\":true", "\"totp\":false,\"mfaRequired\":true")
            .replace("{\"id\":\"p1\",\"name\":\"Laptop\",\"createdAt\":1,\"lastUsedAt\":null}", "");

    private void signedInWithoutTwoSteps() {
        store.save(new AccountStore.Stored("token", ACCOUNT));
        server.json("/api/me", 200, UNSECURED);
        controller.start();
        drain();
    }

    @Test
    void anAccountThatStillHasToEnrolLoadsOnlyItself() {
        signedInWithoutTwoSteps();
        server.requests.clear();

        controller.opened(Tab.FRIENDS);
        drain();
        controller.opened(Tab.USERS);
        drain();
        controller.opened(Tab.MODPACKS);
        drain();

        assertTrue(requested("GET", "/api/me"));
        assertTrue(server.requests.stream().allMatch(request -> request.path().equals("/api/me")),
                server.requests.toString());
    }

    @Test
    void whatWasHeldBackLoadsOnceTheRecoveryCodesAreRead() {
        signedInWithoutTwoSteps();
        controller.opened(Tab.FRIENDS);
        drain();
        server.json("/api/me/totp/setup", 200, "{\"secret\":\"ABC\",\"uri\":\"otpauth://x\"}");
        server.json("/api/me/totp/enable", 200, "{\"recoveryCodes\":[\"a-b\"]}");
        server.json("/api/friends", 200, friends(BRUNO, ""));

        controller.openPanel("mfa");
        drafts.set("totp.code", "123456");
        server.json("/api/me", 200, FakeServer.ACCOUNT.replace("\"totp\":true", "\"totp\":true,\"mfaRequired\":true"));
        controller.confirmTotp();
        drain();
        assertFalse(requested("GET", "/api/friends"));
        assertTrue(controller.state().held());

        controller.openPanel("mfa");
        drain();

        assertEquals("bruno", controller.state().friends().friends().getFirst().username());
    }

    @Test
    void beingToldToEnrolReadsTheAccountAgain() {
        signedIn();
        server.json("/api/friends", 403, "{\"error\":\"mfa_required\"}");
        server.json("/api/me", 200, UNSECURED);
        controller.loadFriends();
        drain();

        assertEquals("error.mfa_required", controller.state().messageKey());
        assertTrue(((Session.SignedIn) controller.state().session()).account().mustEnroll());
    }

    @Test
    void managersCanRequireTwoSteps() {
        signedIn();
        server.json("/api/admin/users", 200, users(true));

        controller.setRequireMfa(true);
        drain();

        assertEquals("{\"requireMfa\":true}", sent("/api/admin/settings"));
    }

    @Test
    void selectingFriendsOrUsersLoadsIt() {
        signedIn();
        server.json("/api/friends", 200, friends(BRUNO, ""));
        server.json("/api/admin/users", 200, users(true));

        controller.opened(Tab.FRIENDS);
        drain();
        controller.opened(Tab.USERS);
        drain();

        assertEquals("bruno", controller.state().friends().friends().getFirst().username());
        assertEquals("bruno", controller.state().users().users().getFirst().username());
        assertTrue(controller.state().users().registrationOpen());
    }

    @Test
    void searchesOnlyWithThreeLettersOrMore() {
        signedIn();
        server.json("/api/users/search?q=bru", 200, "[" + BRUNO + "]");
        drafts.set("friends.search", " br ");
        controller.search();
        drain();

        assertEquals("error.invalid_query", controller.state().messageKey());
        assertNull(controller.state().results());
        assertFalse(server.requests.stream().anyMatch(request -> request.path().startsWith("/api/users/search")));

        drafts.set("friends.search", "bru");
        controller.search();
        drain();

        assertEquals("bruno", controller.state().results().getFirst().username());
    }

    @Test
    void friendActionsReloadTheListsAndTheBadge() {
        signedIn();
        server.json("/api/me", 200, FakeServer.ACCOUNT.replace("\"pendingRequests\":2", "\"pendingRequests\":0"));
        server.json("/api/friends", 200, friends(BRUNO, ""));

        controller.addFriend("u2");
        drain();

        assertTrue(requested("POST", "/api/friends/u2"));
        assertEquals("bruno", controller.state().friends().friends().getFirst().username());
        assertEquals(0, ((Session.SignedIn) controller.state().session()).account().pendingRequests());

        server.json("/api/friends", 200, friends("", ""));
        controller.removeFriend("u2");
        drain();

        assertTrue(requested("DELETE", "/api/friends/u2"));
        assertEquals(List.of(), controller.state().friends().friends());
    }

    @Test
    void opensAndClosesAPersonsProfile() {
        signedIn();
        server.json("/api/users/u2", 200, "{\"person\":" + BRUNO.replace("null", "\"v1\"")
                + ",\"profile\":{\"bio\":\"hi\",\"gender\":\"\",\"pronouns\":\"\",\"phone\":\"\",\"firstName\":\"\","
                + "\"middleName\":\"\",\"lastName\":\"\",\"country\":\"\",\"state\":\"\"}}");
        server.reply("/api/users/u2/avatar", 200, "image/png", new byte[] {1, 2, 3});

        controller.viewPerson("u2");
        drain();

        assertEquals("hi", controller.state().viewing().profile().bio());
        assertEquals(3, controller.state().photos().get("u2").length);

        controller.viewPerson("u2");
        drain();

        assertNull(controller.state().viewing());
    }

    @Test
    void showsTheLinkOfANewOrRecoveredUser() {
        signedIn();
        server.json("GET", "/api/admin/users", 200, users(false));
        server.json("POST", "/api/admin/users", 201, "{\"id\":\"u3\",\"link\":\"https://x/invite#a\"}");
        server.json("/api/admin/users/u2/link", 200, "{\"link\":\"https://x/reset#b\",\"kind\":\"reset\"}");
        drafts.set("users.username", " carla ");
        drafts.set("users.email", "carla@example.com");

        controller.createUser();
        drain();

        assertEquals("https://x/invite#a", controller.state().createdLink());
        assertEquals("", drafts.get("users.username"));
        var body = server.requests.stream().filter(request -> request.method().equals("POST")).reduce((a, b) -> b)
                .orElseThrow().text();
        assertEquals("{\"username\":\"carla\",\"email\":\"carla@example.com\",\"role\":\"member\"}", body);

        controller.userLink("u2");
        drain();
        assertEquals("https://x/reset#b", controller.state().createdLink());

        controller.opened(Tab.HOME);
        assertNull(controller.state().createdLink());
    }

    @Test
    void changesUsersAndReloadsTheList() {
        signedIn();
        server.json("/api/admin/users", 200, users(false));
        server.json("PATCH", "/api/admin/users/u2", 204, "");
        controller.openPanel("role-u2");

        controller.setRole("u2", Role.ADMIN);
        drain();

        assertEquals("{\"role\":\"admin\"}", sent("/api/admin/users/u2"));
        assertNull(controller.state().openPanel());

        controller.setDisabled("u2", true);
        controller.resetMfa("u2");
        controller.deleteUser("u2");
        controller.setRegistration(true);
        drain();

        assertTrue(requested("POST", "/api/admin/users/u2/reset-mfa"));
        assertTrue(requested("DELETE", "/api/admin/users/u2"));
        assertTrue(requested("PUT", "/api/admin/settings"));
        assertNull(controller.state().messageKey());
    }

    @Test
    void leavesTheUsersTabWhenTheRoleWasLost() {
        signedIn();
        server.json("/api/admin/users", 403, "{\"error\":\"forbidden\"}");
        server.json("/api/me", 200, FakeServer.ACCOUNT.replace("\"role\":\"admin\"", "\"role\":\"member\""));

        controller.opened(Tab.USERS);
        drain();

        assertFalse(Tab.visible(controller.state().session()).contains(Tab.USERS));
        assertEquals("error.forbidden", controller.state().messageKey());
        assertFalse(controller.state().busy());
    }

    @Test
    void endsAnExpiredSessionAwayFromTheInterfaceThread() {
        var waiting = new ArrayList<Runnable>();
        controller = new AccountController(new AccountService(store, ApiClient::new), waiting::add, ui::add, opened::add, drafts,
                () -> {});
        store.save(new AccountStore.Stored("token", ACCOUNT));
        controller.start();
        waiting.clear();
        server.json("/api/friends", 401, "{\"error\":\"unauthorized\"}");

        controller.run(() -> new ApiClient(server.uri(), () -> "token").friends(), friends -> {});
        waiting.removeFirst().run();
        drain();

        assertTrue(store.load().isPresent());
        waiting.removeFirst().run();
        drain();
        assertEquals(new Session.SignedOut(Session.Reason.EXPIRED), controller.state().session());
        assertTrue(store.load().isEmpty());
    }

    @Test
    void friendsAndUsersComeBackToLifeWhenTheNetworkReturns() {
        for (var tab : List.of(Tab.FRIENDS, Tab.USERS)) {
            store.save(new AccountStore.Stored("token", ACCOUNT));
            server.json("/api/me", 500, "{\"error\":\"server_error\"}");
            controller.start();
            drain();
            assertTrue(((Session.SignedIn) controller.state().session()).offline());
            server.json("/api/me", 200, FakeServer.ACCOUNT);
            server.json("/api/friends", 200, friends(BRUNO, ""));
            server.json("/api/admin/users", 200, users(true));

            controller.opened(tab);
            drain();

            assertFalse(((Session.SignedIn) controller.state().session()).offline(), tab.name());
        }
    }

    @Test
    void forgetsWhatWasTypedBeforeAnotherAccountCanSignIn() {
        signedIn();
        drafts.set("profile.bio", "mine");
        drafts.set("users.email", "someone@example.com");

        controller.signOut();
        drain();

        assertEquals("", drafts.get("profile.bio"));
        assertEquals("", drafts.get("users.email"));
    }

    @Test
    void keepsWhatIsBeingTypedWhileSignedOut() {
        controller.start();
        drafts.set("server.address", "https://home.example.com");

        controller.continueAsGuest();
        drain();

        assertEquals("https://home.example.com", drafts.get("server.address"));
    }

    @Test
    void warnsAtStartThatTheServerNeedsANewerProgram() {
        server.json("/api/info", 200, "{\"name\":\"Home\",\"api\":2,\"registrationOpen\":false}");

        signedIn();

        assertEquals("error.update_required", controller.state().messageKey());
        assertTrue(controller.state().session() instanceof Session.SignedIn);
    }

    @Test
    void doesNotStayBusyWhenAnActionBreaks() {
        controller.run(() -> {
            throw new StackOverflowError();
        }, value -> {});
        drain();

        assertFalse(controller.state().busy());
        assertEquals("error.server_error", controller.state().messageKey());
    }

    @Test
    void the_own_photo_is_there_from_the_start() {
        store.save(new AccountStore.Stored("token", ACCOUNT));
        server.json("/api/me", 200, FakeServer.ACCOUNT.replace("\"avatarVersion\":null", "\"avatarVersion\":3"));
        server.reply("/api/users/u1/avatar", 200, "image/png", new byte[] {1, 2, 3});

        controller.start();
        drain();

        assertArrayEquals(new byte[] {1, 2, 3}, controller.state().photos().get("u1"));
    }

    @Test
    void the_profile_opens_without_the_editor() {
        signedIn();
        drafts.set("profile.editing", "true");

        controller.opened(Tab.PROFILE);
        drain();

        assertEquals("", drafts.get("profile.editing"));
    }

    @Test
    void openingModpacksNoticesThatTwoStepsBecameRequired() {
        signedIn();
        server.json("/api/me", 200, UNSECURED);

        controller.opened(Tab.MODPACKS);
        assertFalse(controller.state().busy());
        drain();

        assertTrue(controller.state().held());
    }

    @Test
    void refusingToRemoveTheLastMethodSaysHowToReplaceIt() {
        signedIn();
        server.json("/api/me/totp/disable", 403, "{\"error\":\"mfa_required\"}");
        server.json("/api/me/passkeys/p1/delete", 403, "{\"error\":\"mfa_required\"}");

        drafts.set("mfa.password", "open sesame");
        controller.disableTotp();
        drain();
        assertEquals("error.mfa_last_method", controller.state().messageKey());

        drafts.set("passkeys.password", "open sesame");
        controller.removePasskey("p1");
        drain();
        assertEquals("error.mfa_last_method", controller.state().messageKey());
    }
}
