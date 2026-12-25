package com.birblabs.crows.account;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

public final class ServerAddress {
    public static final URI DEFAULT = URI.create("https://crows.birblabs.com");

    private static final Set<String> LOOPBACK = Set.of("localhost", "127.0.0.1");

    private ServerAddress() {}

    public static URI parse(String text) {
        var trimmed = text.strip();
        URI uri;
        try {
            uri = URI.create(trimmed.contains("://") ? trimmed : "https://" + trimmed);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid_server", e);
        }
        var host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        var scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        var secure = scheme.equals("https") || (scheme.equals("http") && LOOPBACK.contains(host));
        var extra = uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !(uri.getRawPath().isEmpty() || uri.getRawPath().equals("/"));
        if (!secure || host.isEmpty() || extra) {
            throw new IllegalArgumentException("invalid_server");
        }
        return URI.create(scheme + "://" + host + (uri.getPort() == -1 ? "" : ":" + uri.getPort()));
    }
}
