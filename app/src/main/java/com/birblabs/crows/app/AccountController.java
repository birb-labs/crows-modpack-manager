package com.birblabs.crows.app;

import com.birblabs.crows.account.Account;
import com.birblabs.crows.account.AccountService;
import com.birblabs.crows.account.AdminUsers;
import com.birblabs.crows.account.ApiClient;
import com.birblabs.crows.account.ApiException;
import com.birblabs.crows.account.Avatars;
import com.birblabs.crows.account.Friends;
import com.birblabs.crows.account.Kdf;
import com.birblabs.crows.account.LoopbackLogin;
import com.birblabs.crows.account.OfflineException;
import com.birblabs.crows.account.Person;
import com.birblabs.crows.account.PersonProfile;
import com.birblabs.crows.account.ProfileField;
import com.birblabs.crows.account.Role;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.account.SessionInfo;
import com.birblabs.crows.account.Visibility;
import com.birblabs.crows.app.view.AccountActions;
import com.birblabs.crows.app.view.AccountState;
import com.birblabs.crows.app.view.Tab;
import java.net.URI;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class AccountController implements AccountActions {
    private static final Pattern CODE = Pattern.compile("[a-z_]+");

    private final AccountService service;
    private final Executor background;
    private final Consumer<Runnable> ui;
    private final Consumer<URI> openBrowser;
    private final Drafts drafts;
    private final Runnable onChange;
    private final Map<String, byte[]> photos = new HashMap<>();

    private Session session = new Session.SignedOut(Session.Reason.NONE);
    private URI server;
    private LoopbackLogin login;
    private int pending;
    private String messageKey;
    private Friends friends;
    private List<Person> results;
    private PersonProfile viewing;
    private AdminUsers users;
    private String createdLink;
    private ApiClient.TotpSetup totp;
    private List<String> recoveryCodes = List.of();
    private List<SessionInfo> sessions = List.of();
    private String openPanel;
    private Tab tab = Tab.HOME;
    private boolean wasHeld;
    private boolean enrolled;

    public AccountController(AccountService service, Executor background, Consumer<Runnable> ui, Consumer<URI> openBrowser,
            Drafts drafts, Runnable onChange) {
        this.service = service;
        this.background = background;
        this.ui = ui;
        this.openBrowser = openBrowser;
        this.drafts = drafts;
        this.onChange = onChange;
        this.server = service.server();
    }

    public AccountState state() {
        return new AccountState(session, server, login != null, login == null ? null : login.url(), pending > 0, messageKey,
                friends, results, viewing, users, createdLink, totp, recoveryCodes, sessions, openPanel,
                Map.copyOf(photos), held());
    }

    public void start() {
        session = service.restore();
        onChange.run();
        if (session instanceof Session.SignedIn) {
            background.execute(() -> {
                try {
                    var fresh = current();
                    var outdated = service.outdated();
                    ui.accept(() -> {
                        reloaded(fresh);
                        if (outdated) {
                            messageKey = "error.update_required";
                        }
                        changed();
                    });
                } catch (RuntimeException e) {
                    e.printStackTrace();
                }
            });
        }
    }

    @Override
    public void signIn(String lang) {
        closeLogin();
        messageKey = null;
        try {
            login = LoopbackLogin.start(server, lang);
        } catch (RuntimeException e) {
            fail(e);
            onChange.run();
            return;
        }
        var current = login;
        current.code().whenComplete((code, error) -> ui.accept(() -> answered(current, code, error)));
        openBrowser.accept(current.url());
        onChange.run();
    }

    @Override
    public void cancelSignIn() {
        closeLogin();
        onChange.run();
    }

    @Override
    public void continueAsGuest() {
        closeLogin();
        run(service::continueAsGuest, this::show);
    }

    @Override
    public void signOut() {
        closeLogin();
        run(service::signOut, this::show);
    }

    @Override
    public void changeServer(String text) {
        closeLogin();
        run(() -> service.changeServer(text), changed -> {
            server = service.server();
            openPanel = null;
            show(changed);
        });
    }

    @Override
    public void openPanel(String panel) {
        var next = panel.equals(openPanel) ? null : panel;
        forgetPanel();
        openPanel = next;
        messageKey = null;
        changed();
        if ("sessions".equals(next)) {
            loadSessions();
        } else if ("passkeys".equals(next)) {
            reload();
        }
    }

    public void opened(Tab tab) {
        forgetPanel();
        drafts.clear("profile.editing");
        messageKey = null;
        results = null;
        viewing = null;
        createdLink = null;
        this.tab = tab;
        wasHeld = held();
        onChange.run();
        if (session instanceof Session.SignedIn(var account, var offline) && account.mustEnroll()) {
            // Only the account itself may be asked about, and it may have been set up elsewhere meanwhile.
            if (tab != Tab.HOME && tab != Tab.SETTINGS) {
                reload();
            }
            return;
        }
        load(tab);
    }

    private void load(Tab tab) {
        switch (tab) {
            case PROFILE -> reload();
            case FRIENDS -> loadFriends();
            case USERS -> loadUsers();
            case MODPACKS -> recheck();
            case HOME, SETTINGS -> {}
        }
    }

    // The server may have started to require two-step verification since the account was last read.
    private void recheck() {
        if (!(session instanceof Session.SignedIn(var account, var offline)) || offline) {
            return;
        }
        background.execute(() -> {
            try {
                var fresh = service.refresh();
                ui.accept(() -> {
                    show(fresh);
                    changed();
                });
            } catch (RuntimeException e) {
                // The tab works with what is already known.
            }
        });
    }

    // Held on the setup screen: nothing set up yet, or the codes that setting up just showed not yet dismissed.
    private boolean held() {
        return session instanceof Session.SignedIn(var account, var offline) && account.mfaRequired()
                && (account.mustEnroll() || enrolled && !recoveryCodes.isEmpty());
    }

    private void changed() {
        var held = held();
        var released = wasHeld && !held;
        wasHeld = held;
        onChange.run();
        if (released) {
            load(tab);
        }
    }

    @Override
    public void reload() {
        run(this::current, this::reloaded);
    }

    @Override
    public void saveProfile() {
        var account = account();
        var profile = account.profile();
        var current = Map.of(
                ProfileField.BIO, profile.bio(), ProfileField.GENDER, profile.gender(),
                ProfileField.PRONOUNS, profile.pronouns(), ProfileField.PHONE, profile.phone(),
                ProfileField.FIRST_NAME, profile.firstName(), ProfileField.MIDDLE_NAME, profile.middleName(),
                ProfileField.LAST_NAME, profile.lastName(), ProfileField.COUNTRY, profile.country(),
                ProfileField.STATE, profile.state());
        var changes = new LinkedHashMap<String, String>();
        for (var field : ProfileField.values()) {
            var saved = current.get(field);
            if (saved == null) {
                continue;
            }
            var typed = drafts.get("profile." + field.key(), saved).strip();
            if (!typed.equals(saved)) {
                changes.put(field.key(), typed);
            }
        }
        if (!changes.isEmpty()) {
            change(() -> service.api().updateProfile(changes, Map.of()), () -> {
                for (var field : ProfileField.values()) {
                    drafts.clear("profile." + field.key());
                }
                drafts.clear("profile.xenogender");
            });
        }
    }

    @Override
    public void openLink(String url) {
        try {
            var uri = URI.create(url);
            if (List.of("https", "http", "mailto").contains(String.valueOf(uri.getScheme()))) {
                openBrowser.accept(uri);
            }
        } catch (IllegalArgumentException e) {
            // Not an address a browser could take.
        }
    }

    @Override
    public void setVisibility(ProfileField field, Visibility level) {
        change(() -> service.api().updateProfile(Map.of(), Map.of(field, level)), () -> {});
    }

    @Override
    public void chooseAvatar(Path image) {
        change(() -> service.api().putAvatar(Avatars.prepare(image)), this::reload);
    }

    @Override
    public void removeAvatar() {
        var id = account().id();
        change(() -> service.api().deleteAvatar(), () -> photos.remove(id));
    }

    @Override
    public void changeUsername() {
        var username = drafts.get("username.new").strip();
        sensitive("username.password", key -> service.api().changeUsername(key, username), "username.new");
    }

    @Override
    public void changeEmail() {
        var email = drafts.get("email.new").strip();
        sensitive("email.password", key -> service.api().changeEmail(key, email), "email.new");
    }

    @Override
    public void changePassword() {
        var password = drafts.get("password.new");
        if (password.length() < 8 || password.length() > 128) {
            refuse("error.invalid_password");
        } else if (!password.equals(drafts.get("password.confirm"))) {
            refuse("error.password_mismatch");
        } else {
            sensitive("password.current", key -> {
                var salt = Kdf.newSalt();
                service.api().changePassword(key, Kdf.derive(password, salt, Kdf.ITERATIONS), salt);
            }, "password.new", "password.confirm");
        }
    }

    @Override
    public void deleteAccount() {
        var password = drafts.get("delete.password");
        var kdf = account().kdf();
        if (password.isEmpty()) {
            refuse("error.wrong_password");
            return;
        }
        run(() -> {
            service.api().deleteAccount(Kdf.derive(password, kdf.salt(), kdf.iterations()));
            return service.signOut();
        }, changed -> {
            drafts.clear("delete.password");
            show(changed);
        });
    }

    @Override
    public void startTotp() {
        withKey("mfa.password", key -> service.api().totpSetup(key), setup -> {
            drafts.clear("mfa.password");
            totp = setup;
        });
    }

    @Override
    public void confirmTotp() {
        var code = drafts.get("totp.code").replaceAll("\\s", "");
        run(() -> {
            var codes = service.api().totpEnable(code);
            return new Enabled(codes, service.refresh());
        }, enabled -> {
            drafts.clear("totp.code");
            totp = null;
            enrolled = account().mustEnroll();
            show(enabled.session());
            recoveryCodes = enabled.codes();
        });
    }

    @Override
    public void disableTotp() {
        sensitive("mfa.password", key -> removeMethod(() -> service.api().totpDisable(key)));
    }

    @Override
    public void newRecoveryCodes() {
        withKey("mfa.password", key -> new Enabled(service.api().newRecoveryCodes(key), service.refresh()), enabled -> {
            drafts.clear("mfa.password");
            enrolled = false;
            show(enabled.session());
            recoveryCodes = enabled.codes();
        });
    }

    @Override
    public void addPasskey() {
        withKey("passkeys.password", key -> service.api().passkeyLink(key), url -> {
            drafts.clear("passkeys.password");
            openBrowser.accept(url);
        });
    }

    @Override
    public void removePasskey(String id) {
        withKey("passkeys.password", key -> {
            removeMethod(() -> service.api().deletePasskey(id, key));
            return service.refresh();
        }, changed -> {
            drafts.clear("passkeys.password");
            show(changed);
        });
    }

    @Override
    public void loadSessions() {
        run(() -> service.api().sessions(), loaded -> sessions = loaded);
    }

    @Override
    public void endSession(String id) {
        run(() -> {
            service.api().endSession(id);
            return service.api().sessions();
        }, loaded -> sessions = loaded);
    }

    @Override
    public void loadFriends() {
        run(() -> new Social(service.refresh(), service.api().friends(), null), this::show);
    }

    @Override
    public void search() {
        var query = drafts.get("friends.search").strip();
        if (query.length() < 3) {
            refuse("error.invalid_query");
        } else {
            run(() -> service.api().search(query), found -> results = found);
        }
    }

    @Override
    public void addFriend(String id) {
        friendship(id, () -> service.api().addFriend(id));
    }

    @Override
    public void removeFriend(String id) {
        friendship(id, () -> service.api().removeFriend(id));
    }

    @Override
    public void viewPerson(String id) {
        if (viewing != null && viewing.person().id().equals(id)) {
            viewing = null;
            messageKey = null;
            onChange.run();
        } else {
            run(() -> visit(id), this::show);
        }
    }

    @Override
    public void loadUsers() {
        run(() -> new Listed(service.refresh(), service.api().adminUsers()), listed -> {
            show(listed.session());
            users = listed.users();
        });
    }

    @Override
    public void createUser() {
        var username = drafts.get("users.username").strip();
        var email = drafts.get("users.email").strip();
        var chosen = drafts.get("users.role", Role.MEMBER.key());
        var role = Role.valueOf(chosen.toUpperCase(Locale.ROOT));
        createdLink = null;
        run(() -> {
            var link = service.api().createUser(username, email, role);
            return new Created(link, service.api().adminUsers());
        }, created -> {
            drafts.clear("users.username", "users.email", "users.role");
            createdLink = created.link();
            users = created.users();
        });
    }

    @Override
    public void setRole(String id, Role role) {
        administer(() -> service.api().updateUser(id, role, null));
    }

    @Override
    public void setDisabled(String id, boolean disabled) {
        administer(() -> service.api().updateUser(id, null, disabled));
    }

    @Override
    public void deleteUser(String id) {
        administer(() -> service.api().deleteUser(id));
    }

    @Override
    public void resetMfa(String id) {
        administer(() -> service.api().resetMfa(id));
    }

    @Override
    public void userLink(String id) {
        createdLink = null;
        run(() -> service.api().userLink(id).link(), link -> createdLink = link);
    }

    @Override
    public void setRegistration(boolean open) {
        administer(() -> service.api().setRegistration(open));
    }

    @Override
    public void setRequireMfa(boolean required) {
        administer(() -> service.api().setRequireMfa(required));
    }

    private record Reloaded(Session session, byte[] photo) {}

    private record Visit(PersonProfile profile, byte[] photo) {}

    private record Social(Session session, Friends friends, Visit visit) {}

    private record Created(String link, AdminUsers users) {}

    private record Listed(Session session, AdminUsers users) {}

    private Reloaded current() {
        var fresh = service.refresh();
        byte[] photo = null;
        if (fresh instanceof Session.SignedIn(var account, var offline) && !offline && !account.mustEnroll()
                && account.avatarVersion() != null) {
            photo = service.api().avatar(account.id()).orElse(null);
        }
        return new Reloaded(fresh, photo);
    }

    private Visit visit(String id) {
        var profile = service.api().person(id);
        var photo = profile.person().avatarVersion() == null ? null : service.api().avatar(id).orElse(null);
        return new Visit(profile, photo);
    }

    private void show(Visit visit) {
        viewing = visit.profile();
        var id = viewing.person().id();
        if (visit.photo() == null) {
            photos.remove(id);
        } else {
            photos.put(id, visit.photo());
        }
    }

    private void show(Social social) {
        show(social.session());
        friends = social.friends();
        if (social.visit() != null) {
            show(social.visit());
        }
    }

    private void friendship(String id, Runnable request) {
        var open = viewing != null && viewing.person().id().equals(id);
        run(() -> {
            request.run();
            return new Social(service.refresh(), service.api().friends(), open ? visit(id) : null);
        }, this::show);
    }

    private void administer(Runnable request) {
        run(() -> {
            request.run();
            return service.api().adminUsers();
        }, loaded -> {
            users = loaded;
            openPanel = null;
        });
    }

    private record Enabled(List<String> codes, Session session) {}

    private void reloaded(Reloaded reloaded) {
        show(reloaded.session());
        if (reloaded.session() instanceof Session.SignedIn(var account, var offline) && !offline) {
            if (reloaded.photo() == null) {
                photos.remove(account.id());
            } else {
                photos.put(account.id(), reloaded.photo());
            }
        }
    }

    private Account account() {
        return ((Session.SignedIn) session).account();
    }

    private void refuse(String key) {
        messageKey = key;
        onChange.run();
    }

    private void change(Runnable request, Runnable done) {
        run(() -> {
            request.run();
            return service.refresh();
        }, changed -> {
            show(changed);
            done.run();
        });
    }

    // Here the refusal means this is the account's last method, which the general text would not say.
    private static void removeMethod(Runnable removal) {
        try {
            removal.run();
        } catch (ApiException e) {
            if (e.code().equals("mfa_required")) {
                throw new IllegalArgumentException("mfa_last_method", e);
            }
            throw e;
        }
    }

    private <T> void withKey(String passwordDraft, Function<String, T> request, Consumer<T> done) {
        var password = drafts.get(passwordDraft);
        var kdf = account().kdf();
        if (password.isEmpty()) {
            refuse("error.wrong_password");
            return;
        }
        run(() -> request.apply(Kdf.derive(password, kdf.salt(), kdf.iterations())), done);
    }

    private void sensitive(String passwordDraft, Consumer<String> request, String... otherDrafts) {
        withKey(passwordDraft, key -> {
            request.accept(key);
            return service.refresh();
        }, changed -> {
            drafts.clear(passwordDraft);
            drafts.clear(otherDrafts);
            openPanel = null;
            show(changed);
        });
    }

    private void forgetPanel() {
        drafts.clear("username.password", "email.password", "password.current", "password.new", "password.confirm",
                "delete.password", "mfa.password", "totp.code", "passkeys.password");
        openPanel = null;
        totp = null;
        recoveryCodes = List.of();
    }

    <T> void run(Supplier<T> task, Consumer<T> done) {
        pending++;
        messageKey = null;
        onChange.run();
        background.execute(() -> {
            try {
                var value = task.get();
                finish(() -> done.accept(value));
            } catch (RuntimeException | Error e) {
                finish(() -> fail(e));
            }
        });
    }

    private void finish(Runnable result) {
        ui.accept(() -> {
            pending--;
            result.run();
            changed();
        });
    }

    private void fail(Throwable error) {
        switch (error) {
            case ApiException e when e.status() == 401 && e.code().equals("unauthorized") -> adopt(service::expire);
            case ApiException e -> {
                messageKey = "error." + e.code();
                if (e.code().equals("forbidden") || e.code().equals("mfa_required")) {
                    // unlike reload(), keeps the message that explains why the page changed
                    adopt(service::refresh);
                }
            }
            case OfflineException e -> messageKey = "error.offline";
            case IllegalArgumentException e when e.getMessage() != null && CODE.matcher(e.getMessage()).matches() ->
                    messageKey = "error." + e.getMessage();
            default -> {
                error.printStackTrace();
                messageKey = "error.server_error";
            }
        }
    }

    // AccountService may be waiting on the network for another call, so never enter it on the interface thread
    private void adopt(Supplier<Session> change) {
        background.execute(() -> {
            var changed = change.get();
            ui.accept(() -> {
                show(changed);
                changed();
            });
        });
    }

    private void answered(LoopbackLogin from, String code, Throwable error) {
        if (login != from) {
            return;
        }
        login = null;
        if (error == null) {
            run(() -> service.signIn(code, from.verifier()), this::show);
        } else {
            messageKey = "error.login_expired";
            onChange.run();
        }
    }

    private void closeLogin() {
        var current = login;
        login = null;
        if (current != null) {
            current.close();
        }
    }

    private void show(Session changed) {
        if (session instanceof Session.SignedIn previous && !(changed instanceof Session.SignedIn next
                && next.account().id().equals(previous.account().id()))) {
            drafts.clearAll();
        }
        session = changed;
        if (!(changed instanceof Session.SignedIn)) {
            friends = null;
            results = null;
            viewing = null;
            users = null;
            createdLink = null;
            totp = null;
            recoveryCodes = List.of();
            sessions = List.of();
            openPanel = null;
            photos.clear();
        } else if (!((Session.SignedIn) changed).account().role().managesUsers()) {
            users = null;
            createdLink = null;
        }
    }
}
