package com.birblabs.crows.account;

import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class LoopbackLogin implements AutoCloseable {
    private final CompletableFuture<String> code = new CompletableFuture<>();
    private final String verifier = random(32);
    private final String state = random(16);
    private final Messages messages;
    private final HttpServer listener;
    private final URI url;

    private LoopbackLogin(URI server, String lang) {
        messages = Messages.load(Language.fromTag(lang).orElse(Language.EN_US));
        try {
            listener = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        listener.createContext("/callback", this::answer);
        listener.start();
        url = server.resolve("/authorize?challenge=" + challenge() + "&state=" + state
                + "&port=" + listener.getAddress().getPort() + "&lang=" + URLEncoder.encode(lang, StandardCharsets.UTF_8));
        code.orTimeout(5, TimeUnit.MINUTES).whenCompleteAsync((result, error) -> listener.stop(1));
    }

    public static LoopbackLogin start(URI server, String lang) {
        return new LoopbackLogin(server, lang);
    }

    public URI url() {
        return url;
    }

    public String verifier() {
        return verifier;
    }

    public CompletableFuture<String> code() {
        return code;
    }

    @Override
    public void close() {
        code.cancel(false);
        listener.stop(0);
    }

    private void answer(HttpExchange exchange) throws IOException {
        var parameters = parse(exchange.getRequestURI().getRawQuery());
        var received = parameters.getOrDefault("code", "");
        var accepted = state.equals(parameters.get("state")) && !received.isEmpty();
        var page = accepted
                ? "<!DOCTYPE html><meta charset=\"utf-8\"><title>Crow's Modpack Manager</title>"
                        + "<body style=\"font:16px system-ui;text-align:center;padding:40px\">" + messages.get("login.done")
                : "";
        var bytes = page.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
        exchange.sendResponseHeaders(accepted ? 200 : 400, bytes.length == 0 ? -1 : bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
        if (accepted) {
            code.complete(received);
        }
    }

    private static Map<String, String> parse(String query) {
        var parameters = new HashMap<String, String>();
        for (var pair : query == null ? new String[0] : query.split("&")) {
            var parts = pair.split("=", 2);
            if (parts.length == 2) {
                parameters.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
            }
        }
        return parameters;
    }

    private String challenge() {
        try {
            return encode(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String random(int length) {
        var bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return encode(bytes);
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
