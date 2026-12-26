package com.birblabs.crows.account;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class FakeServer implements AutoCloseable {
    public static final String ACCOUNT = """
            {"id":"u1","username":"ana","email":"ana@example.com","role":"admin","totp":true,"recoveryCodesLeft":8,
             "passwordChangedAt":1700000000000,"passkeys":[{"id":"p1","name":"Laptop","createdAt":1,"lastUsedAt":null}],
             "profile":{"bio":"hi","gender":"","pronouns":"","phone":"","firstName":"Ana","middleName":"","lastName":"",
                        "country":"BR","state":""},
             "visibility":{"avatar":"all","firstName":"friends","somethingNew":"all"},
             "pendingRequests":2,"avatarVersion":null,"kdf":{"salt":"AAECAwQFBgcICQoLDA0ODw","iterations":600000},
             "addedLater":{"x":1}}""";
    public record Request(String method, String path, String authorization, String contentType, byte[] body,
            String userAgent) {
        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    private record Reply(int status, String contentType, byte[] body) {}

    public final List<Request> requests = new CopyOnWriteArrayList<>();
    private final Map<String, Reply> replies = new ConcurrentHashMap<>();
    private final Map<String, Integer> limits = new ConcurrentHashMap<>();
    private final HttpServer server;

    public FakeServer() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", exchange -> {
            var target = exchange.getRequestURI();
            var path = target.getRawPath() + (target.getRawQuery() == null ? "" : "?" + target.getRawQuery());
            requests.add(new Request(
                    exchange.getRequestMethod(),
                    path,
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    exchange.getRequestBody().readAllBytes(),
                    exchange.getRequestHeaders().getFirst("User-Agent")));
            var wait = limits.remove(target.getRawPath());
            if (wait != null) {
                exchange.getResponseHeaders().add("X-Ratelimit-Reset", Integer.toString(wait));
                exchange.sendResponseHeaders(429, -1);
                exchange.close();
                return;
            }
            var reply = replies.getOrDefault(exchange.getRequestMethod() + " " + path,
                    replies.getOrDefault(path,
                            replies.getOrDefault(target.getRawPath(), new Reply(204, "text/plain", new byte[0]))));
            exchange.getResponseHeaders().add("Content-Type", reply.contentType());
            exchange.sendResponseHeaders(reply.status(), reply.body().length == 0 ? -1 : reply.body().length);
            exchange.getResponseBody().write(reply.body());
            exchange.close();
        });
        server.start();
    }

    public URI uri() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    public void json(String path, int status, String body) {
        replies.put(path, new Reply(status, "application/json", body.getBytes(StandardCharsets.UTF_8)));
    }

    public void json(String method, String path, int status, String body) {
        json(method + " " + path, status, body);
    }

    public void reply(String path, int status, String contentType, byte[] body) {
        replies.put(path, new Reply(status, contentType, body));
    }

    /** The next request to the path is refused for asking too often. */
    public void limit(String path, int seconds) {
        limits.put(path, seconds);
    }

    public Request last() {
        return requests.getLast();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
