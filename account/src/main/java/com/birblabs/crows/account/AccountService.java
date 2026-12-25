package com.birblabs.crows.account;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BiFunction;
import java.util.function.Supplier;

public final class AccountService {
    private final AccountStore store;
    private final BiFunction<URI, Supplier<String>, ApiClient> clients;

    public AccountService(AccountStore store, BiFunction<URI, Supplier<String>, ApiClient> clients) {
        this.store = store;
        this.clients = clients;
    }

    public URI server() {
        return store.server();
    }

    public ApiClient api() {
        return clients.apply(store.server(), () -> store.load().map(AccountStore.Stored::token).orElse(null));
    }

    public synchronized Session restore() {
        return store.load()
                .<Session>map(stored -> new Session.SignedIn(stored.account(), false))
                .orElseGet(() -> store.guest() ? new Session.Guest() : new Session.SignedOut(Session.Reason.NONE));
    }

    public synchronized Session refresh() {
        var stored = store.load();
        if (stored.isEmpty()) {
            return restore();
        }
        try {
            var account = api().me();
            store.save(new AccountStore.Stored(stored.get().token(), account));
            return new Session.SignedIn(account, false);
        } catch (ApiException e) {
            if (e.status() == 401 && e.code().equals("unauthorized")) {
                store.clear();
                return new Session.SignedOut(Session.Reason.EXPIRED);
            }
        } catch (OfflineException e) {
            // Keeps working with what was saved.
        }
        return new Session.SignedIn(stored.get().account(), true);
    }

    public synchronized Session signIn(String code, String verifier) {
        var client = clients.apply(store.server(), () -> null);
        if (newer(client)) {
            throw new ApiException(200, "update_required");
        }
        var login = client.exchange(code, verifier, device());
        store.save(new AccountStore.Stored(login.token(), login.account()));
        store.setGuest(false);
        return new Session.SignedIn(login.account(), false);
    }

    public synchronized Session signOut() {
        if (store.load().isPresent()) {
            try {
                api().logout();
            } catch (ApiException | OfflineException e) {
                // The local session ends either way.
            }
        }
        store.clear();
        store.setGuest(false);
        return new Session.SignedOut(Session.Reason.NONE);
    }

    public synchronized Session expire() {
        store.clear();
        return new Session.SignedOut(Session.Reason.EXPIRED);
    }

    public synchronized Session continueAsGuest() {
        store.setGuest(true);
        return new Session.Guest();
    }

    public synchronized Session changeServer(String text) {
        var server = ServerAddress.parse(text);
        if (server.equals(store.server())) {
            return restore();
        }
        if (clients.apply(server, () -> null).info().api() > ApiClient.API) {
            throw new ApiException(200, "update_required");
        }
        var session = signOut();
        store.setServer(server);
        return session;
    }

    public boolean outdated() {
        return newer(clients.apply(store.server(), () -> null));
    }

    private static boolean newer(ApiClient client) {
        try {
            return client.info().api() > ApiClient.API;
        } catch (ApiException | OfflineException e) {
            return false;
        }
    }

    private static String device() {
        var name = System.getenv().getOrDefault("COMPUTERNAME", "");
        if (name.isBlank()) {
            try {
                name = Files.readString(Path.of("/etc/hostname")).strip();
            } catch (IOException e) {
                name = "";
            }
        }
        return name.isBlank() ? System.getProperty("os.name") : name;
    }
}
