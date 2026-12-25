package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AccountStoreTest {
    static final Account ACCOUNT = new Gson().fromJson(ApiClientTest.ACCOUNT, Account.class);

    @TempDir
    Path dir;

    @Test
    void keepsTheSessionBetweenRuns() {
        new AccountStore(dir).save(new AccountStore.Stored("token", ACCOUNT));

        assertEquals(Optional.of(new AccountStore.Stored("token", ACCOUNT)), new AccountStore(dir).load());
        new AccountStore(dir).clear();
        assertEquals(Optional.empty(), new AccountStore(dir).load());
    }

    @Test
    void onlyTheOwnerReadsTheToken() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        var store = new AccountStore(dir);
        store.save(new AccountStore.Stored("first", ACCOUNT));
        store.save(new AccountStore.Stored("second", ACCOUNT));

        var mode = PosixFilePermissions.toString(Files.getPosixFilePermissions(dir.resolve("account.json")));
        assertEquals("rw-------", mode);
    }

    @Test
    void treatsABrokenFileAsSignedOut() throws IOException {
        var store = new AccountStore(dir);
        for (var text : new String[] {"", "{", "[1]", "{}", "{\"token\":\"t\"}", "not json", "null"}) {
            Files.writeString(dir.resolve("account.json"), text);
            assertEquals(Optional.empty(), store.load(), text);
        }
    }

    @Test
    void neverHandsTheTokenToAnotherServer() {
        var store = new AccountStore(dir);
        store.save(new AccountStore.Stored("token", ACCOUNT));

        store.setServer(URI.create("https://other.example"));

        assertEquals(Optional.empty(), store.load());
    }

    @Test
    void remembersTheServerAndTheGuestChoice() throws IOException {
        var store = new AccountStore(dir);
        assertEquals(ServerAddress.DEFAULT, store.server());
        assertFalse(store.guest());

        store.setGuest(true);
        store.setServer(URI.create("https://other.example"));

        assertTrue(new AccountStore(dir).guest());
        assertEquals(URI.create("https://other.example"), new AccountStore(dir).server());
        Files.writeString(dir.resolve("account.properties"), "server=http://evil.example");
        assertEquals(ServerAddress.DEFAULT, new AccountStore(dir).server());
    }

    @Test
    void treatsAnIncompleteAccountAsSignedOut() throws IOException {
        var store = new AccountStore(dir);
        store.save(new AccountStore.Stored("token", ACCOUNT));
        var complete = Files.readString(dir.resolve("account.json"));

        for (var field : new String[] {"id", "username", "email", "role", "passkeys", "profile", "visibility", "kdf"}) {
            var json = JsonParser.parseString(complete).getAsJsonObject();
            json.getAsJsonObject("account").remove(field);
            Files.writeString(dir.resolve("account.json"), json.toString());

            assertEquals(Optional.empty(), store.load(), field);
        }
    }
}
