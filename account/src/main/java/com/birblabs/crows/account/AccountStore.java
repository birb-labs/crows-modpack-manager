package com.birblabs.crows.account;

import com.birblabs.crows.core.AtomicFiles;
import com.birblabs.crows.core.PropertiesFile;
import com.google.gson.Gson;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

public final class AccountStore {
    public record Stored(String token, Account account) {}

    private record Saved(URI server, String token, Account account) {}

    private static final Gson GSON = new Gson();

    private final Path session;
    private final Path preferences;

    public AccountStore(Path root) {
        session = root.resolve("account.json");
        preferences = root.resolve("account.properties");
    }

    public URI server() {
        var stored = PropertiesFile.read(preferences).getProperty("server", "");
        try {
            return stored.isBlank() ? ServerAddress.DEFAULT : ServerAddress.parse(stored);
        } catch (IllegalArgumentException e) {
            return ServerAddress.DEFAULT;
        }
    }

    public boolean guest() {
        return Boolean.parseBoolean(PropertiesFile.read(preferences).getProperty("guest"));
    }

    public Optional<Stored> load() {
        try {
            var saved = GSON.fromJson(Files.readString(session), Saved.class);
            var usable = saved != null && saved.token() != null && server().equals(saved.server())
                    && complete(saved.account());
            return usable ? Optional.of(new Stored(saved.token(), saved.account())) : Optional.empty();
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static boolean complete(Account account) {
        return account != null && Stream.of(account.id(), account.username(), account.email(), account.role(),
                account.passkeys(), account.profile(), account.visibility(), account.kdf()).allMatch(Objects::nonNull);
    }

    public void save(Stored stored) {
        try {
            var folder = session.toAbsolutePath().getParent();
            Files.createDirectories(folder);
            // Temporary files are created readable by their owner only.
            var temporary = Files.createTempFile(folder, "account", ".tmp");
            Files.writeString(temporary, GSON.toJson(new Saved(server(), stored.token(), stored.account())));
            AtomicFiles.move(temporary, session, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void clear() {
        try {
            Files.deleteIfExists(session);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void setGuest(boolean guest) {
        set("guest", Boolean.toString(guest));
    }

    public void setServer(URI server) {
        set("server", server.toString());
    }

    private void set(String key, String value) {
        Properties properties = PropertiesFile.read(preferences);
        properties.setProperty(key, value);
        PropertiesFile.write(preferences, properties);
    }
}
