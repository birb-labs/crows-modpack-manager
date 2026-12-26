package com.birblabs.crows.account;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

public final class ApiClient {
    public static final int API = 1;

    public record Login(String token, Account account) {}

    public record TotpSetup(String secret, String uri) {}

    public record Link(String link, String kind) {}

    private record Codes(List<String> recoveryCodes) {}

    private static final Gson GSON = new Gson();

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final URI server;
    private final Supplier<String> token;
    private final Duration deadline;

    public ApiClient(URI server, Supplier<String> token) {
        this(server, token, Duration.ofSeconds(20));
    }

    ApiClient(URI server, Supplier<String> token, Duration deadline) {
        this.server = server;
        this.token = token;
        this.deadline = deadline;
    }

    public URI server() {
        return server;
    }

    public ServerInfo info() {
        ServerInfo info = get("/api/info", ServerInfo.class);
        if (info.name() == null || info.api() < 1) {
            throw new ApiException(200, "server_error");
        }
        return info;
    }

    public Login exchange(String code, String verifier, String device) {
        return post("/api/token", body("code", code, "verifier", verifier, "device", device), Login.class);
    }

    public Account me() {
        return get("/api/me", Account.class);
    }

    public void logout() {
        send("POST", "/api/logout", null);
    }

    public void updateProfile(Map<String, String> fields, Map<ProfileField, Visibility> visibility) {
        var changes = new LinkedHashMap<String, Object>(fields);
        if (!visibility.isEmpty()) {
            var levels = new LinkedHashMap<String, Visibility>();
            visibility.forEach((field, level) -> levels.put(field.key(), level));
            changes.put("visibility", levels);
        }
        send("PATCH", "/api/me/profile", changes);
    }

    public void putAvatar(byte[] png) {
        send("PUT", "/api/me/avatar", BodyPublishers.ofByteArray(png), "image/png");
    }

    public void deleteAvatar() {
        send("DELETE", "/api/me/avatar", null);
    }

    public void changeUsername(String key, String username) {
        send("POST", "/api/me/username", body("key", key, "username", username));
    }

    public void changeEmail(String key, String email) {
        send("POST", "/api/me/email", body("key", key, "email", email));
    }

    public void changePassword(String key, String newKey, String newSalt) {
        send("POST", "/api/me/password", body("key", key, "newKey", newKey, "newSalt", newSalt));
    }

    public void deleteAccount(String key) {
        send("POST", "/api/me/delete", body("key", key));
    }

    public List<SessionInfo> sessions() {
        return get("/api/me/sessions", new TypeToken<List<SessionInfo>>() {}.getType());
    }

    public void endSession(String id) {
        send("DELETE", "/api/me/sessions/" + encode(id), null);
    }

    public TotpSetup totpSetup(String key) {
        return post("/api/me/totp/setup", body("key", key), TotpSetup.class);
    }

    public List<String> totpEnable(String code) {
        return this.<Codes>post("/api/me/totp/enable", body("code", code), Codes.class).recoveryCodes();
    }

    public void totpDisable(String key) {
        send("POST", "/api/me/totp/disable", body("key", key));
    }

    public List<String> newRecoveryCodes(String key) {
        return this.<Codes>post("/api/me/recovery", body("key", key), Codes.class).recoveryCodes();
    }

    public URI passkeyLink(String key) {
        JsonObject answer = post("/api/me/passkeys/link", body("key", key), JsonObject.class);
        try {
            var link = URI.create(answer.get("url").getAsString());
            var origin = URI.create(link.getScheme() + "://" + link.getRawAuthority());
            if (ServerAddress.parse(origin.toString()).getHost().equalsIgnoreCase(server.getHost())) {
                return link;
            }
        } catch (RuntimeException e) {
            throw new ApiException(200, "server_error");
        }
        throw new ApiException(200, "server_error");
    }

    public void deletePasskey(String id, String key) {
        send("POST", "/api/me/passkeys/" + encode(id) + "/delete", body("key", key));
    }

    public List<Person> search(String query) {
        return get("/api/users/search?q=" + encode(query), new TypeToken<List<Person>>() {}.getType());
    }

    public PersonProfile person(String id) {
        return get("/api/users/" + encode(id), PersonProfile.class);
    }

    public Optional<byte[]> avatar(String id) {
        try {
            return Optional.of(send("GET", "/api/users/" + encode(id) + "/avatar", null));
        } catch (ApiException e) {
            if (e.status() == 404) {
                return Optional.empty();
            }
            throw e;
        }
    }

    public Friends friends() {
        return get("/api/friends", Friends.class);
    }

    public void addFriend(String id) {
        send("POST", "/api/friends/" + encode(id), null);
    }

    public void removeFriend(String id) {
        send("DELETE", "/api/friends/" + encode(id), null);
    }

    public AdminUsers adminUsers() {
        return get("/api/admin/users", AdminUsers.class);
    }

    public String createUser(String username, String email, Role role) {
        return this.<Link>post("/api/admin/users", body("username", username, "email", email, "role", role.key()), Link.class).link();
    }

    public void updateUser(String id, Role role, Boolean disabled) {
        var changes = new LinkedHashMap<String, Object>();
        if (role != null) {
            changes.put("role", role);
        }
        if (disabled != null) {
            changes.put("disabled", disabled);
        }
        send("PATCH", "/api/admin/users/" + encode(id), changes);
    }

    public void deleteUser(String id) {
        send("DELETE", "/api/admin/users/" + encode(id), null);
    }

    public Link userLink(String id) {
        return post("/api/admin/users/" + encode(id) + "/link", null, Link.class);
    }

    public void resetMfa(String id) {
        send("POST", "/api/admin/users/" + encode(id) + "/reset-mfa", null);
    }

    public void setRegistration(boolean open) {
        send("PUT", "/api/admin/settings", Map.of("registrationOpen", open));
    }

    public void setRequireMfa(boolean required) {
        send("PUT", "/api/admin/settings", Map.of("requireMfa", required));
    }

    private <T> T get(String path, Type type) {
        return read(send("GET", path, null), type);
    }

    private <T> T post(String path, Object body, Type type) {
        return read(send("POST", path, body), type);
    }

    private static <T> T read(byte[] answer, Type type) {
        try {
            T value = GSON.fromJson(new String(answer, StandardCharsets.UTF_8), type);
            if (value != null) {
                return value;
            }
        } catch (JsonParseException e) {
            throw new ApiException(200, "server_error");
        }
        throw new ApiException(200, "server_error");
    }

    private byte[] send(String method, String path, Object body) {
        var publisher = body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(GSON.toJson(body));
        return send(method, path, publisher, "application/json");
    }

    private byte[] send(String method, String path, BodyPublisher body, String contentType) {
        var request = HttpRequest.newBuilder(server.resolve(path))
                .header("Content-Type", contentType)
                .method(method, body);
        var session = token.get();
        if (session != null) {
            request.header("Authorization", "Bearer " + session);
        }
        var response = exchange(request.build());
        if (response.statusCode() / 100 != 2) {
            throw new ApiException(response.statusCode(), errorCode(response.body()));
        }
        return response.body();
    }

    // HttpRequest.timeout stops counting once the headers arrive, so the whole exchange gets its own limit
    private HttpResponse<byte[]> exchange(HttpRequest request) {
        var sent = http.sendAsync(request, BodyHandlers.ofByteArray());
        try {
            return sent.get(deadline.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException e) {
            sent.cancel(true);
            throw new OfflineException(e);
        } catch (InterruptedException e) {
            sent.cancel(true);
            Thread.currentThread().interrupt();
            throw new OfflineException(e);
        }
    }

    private static String errorCode(byte[] answer) {
        try {
            var object = GSON.fromJson(new String(answer, StandardCharsets.UTF_8), JsonObject.class);
            return object.get("error").getAsString();
        } catch (RuntimeException e) {
            return "server_error";
        }
    }

    private static Map<String, String> body(String... pairs) {
        var body = new LinkedHashMap<String, String>();
        for (var i = 0; i < pairs.length; i += 2) {
            body.put(pairs[i], pairs[i + 1]);
        }
        return body;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
