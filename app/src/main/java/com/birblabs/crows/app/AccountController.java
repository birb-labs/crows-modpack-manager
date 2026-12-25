package com.birblabs.crows.app;

import com.birblabs.crows.account.AccountService;
import com.birblabs.crows.account.AdminUsers;
import com.birblabs.crows.account.ApiClient;
import com.birblabs.crows.account.ApiException;
import com.birblabs.crows.account.Friends;
import com.birblabs.crows.account.LoopbackLogin;
import com.birblabs.crows.account.OfflineException;
import com.birblabs.crows.account.Person;
import com.birblabs.crows.account.PersonProfile;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.account.SessionInfo;
import com.birblabs.crows.app.view.AccountActions;
import com.birblabs.crows.app.view.AccountState;
import java.net.URI;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class AccountController implements AccountActions {
    private static final Pattern CODE = Pattern.compile("[a-z_]+");

    private final AccountService service;
    private final Executor background;
    private final Consumer<Runnable> ui;
    private final Consumer<URI> openBrowser;
    private final Runnable onChange;

    private Session session = new Session.SignedOut(Session.Reason.NONE);
    private URI server;
    private LoopbackLogin login;
    private int pending;
    private String messageKey;
    private Friends friends;
    private List<Person> results = List.of();
    private PersonProfile viewing;
    private AdminUsers users;
    private String createdLink;
    private ApiClient.TotpSetup totp;
    private List<String> recoveryCodes = List.of();
    private List<SessionInfo> sessions = List.of();
    private String openPanel;

    public AccountController(AccountService service, Executor background, Consumer<Runnable> ui, Consumer<URI> openBrowser,
            Runnable onChange) {
        this.service = service;
        this.background = background;
        this.ui = ui;
        this.openBrowser = openBrowser;
        this.onChange = onChange;
        this.server = service.server();
    }

    public AccountState state() {
        return new AccountState(session, server, login != null, login == null ? null : login.url(), pending > 0, messageKey,
                friends, results, viewing, users, createdLink, totp, recoveryCodes, sessions, openPanel);
    }

    public void start() {
        session = service.restore();
        onChange.run();
        if (session instanceof Session.SignedIn) {
            background.execute(() -> {
                try {
                    var fresh = service.refresh();
                    ui.accept(() -> {
                        show(fresh);
                        onChange.run();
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
        openPanel = panel.equals(openPanel) ? null : panel;
        messageKey = null;
        onChange.run();
    }

    public void dismiss() {
        openPanel = null;
        messageKey = null;
        onChange.run();
    }

    <T> void run(Supplier<T> task, Consumer<T> done) {
        pending++;
        messageKey = null;
        onChange.run();
        background.execute(() -> {
            try {
                var value = task.get();
                finish(() -> done.accept(value));
            } catch (RuntimeException e) {
                finish(() -> fail(e));
            }
        });
    }

    private void finish(Runnable result) {
        ui.accept(() -> {
            pending--;
            result.run();
            onChange.run();
        });
    }

    private void fail(RuntimeException error) {
        switch (error) {
            case ApiException e when e.status() == 401 && e.code().equals("unauthorized") -> show(service.expire());
            case ApiException e -> messageKey = "error." + e.code();
            case OfflineException e -> messageKey = "error.offline";
            case IllegalArgumentException e when e.getMessage() != null && CODE.matcher(e.getMessage()).matches() ->
                    messageKey = "error." + e.getMessage();
            default -> {
                error.printStackTrace();
                messageKey = "error.server_error";
            }
        }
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
        session = changed;
        if (!(changed instanceof Session.SignedIn)) {
            friends = null;
            results = List.of();
            viewing = null;
            users = null;
            createdLink = null;
            totp = null;
            recoveryCodes = List.of();
            sessions = List.of();
            openPanel = null;
        }
    }
}
