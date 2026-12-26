package com.birblabs.crows.modpack;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntFunction;

/** Requests with a deadline that turn every failure into a code the screen can explain. */
final class Web {
    static final Duration CALL = Duration.ofSeconds(20);

    private static final Gson GSON = new Gson();

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final String userAgent;

    Web(String userAgent) {
        this.userAgent = userAgent;
    }

    HttpRequest.Builder request(URI uri) {
        return HttpRequest.newBuilder(uri).header("User-Agent", userAgent).timeout(CALL);
    }

    <T> T json(HttpRequest request, Type type) {
        return json(request, type, Web::refused);
    }

    <T> T json(HttpRequest request, Type type, IntFunction<ModrinthException> refusal) {
        var response = patiently(request);
        if (response.statusCode() / 100 != 2) {
            throw refusal.apply(response.statusCode());
        }
        try {
            T value = GSON.fromJson(new String(response.body(), StandardCharsets.UTF_8), type);
            if (value == null) {
                throw new ModrinthException("server_error");
            }
            return value;
        } catch (JsonParseException e) {
            throw new ModrinthException("server_error", e);
        }
    }

    // A big pack asks more often than a site allows in a minute, so a short wait it announces is sat out.
    private HttpResponse<byte[]> patiently(HttpRequest request) {
        var response = await(request, HttpResponse.BodyHandlers.ofByteArray(), CALL);
        for (var attempt = 0; attempt < 3 && response.statusCode() == 429; attempt++) {
            var seconds = response.headers().firstValueAsLong("X-Ratelimit-Reset").orElse(-1);
            if (seconds < 0 || seconds > 60) {
                break;
            }
            try {
                Thread.sleep(Duration.ofSeconds(seconds).plusMillis(500));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ModrinthException("offline", e);
            }
            response = await(request, HttpResponse.BodyHandlers.ofByteArray(), CALL);
        }
        return response;
    }

    static ModrinthException refused(int status) {
        return new ModrinthException(switch (status) {
            case 404 -> "not_found";
            case 429 -> "rate_limited";
            default -> "server_error";
        });
    }

    <T> HttpResponse<T> await(HttpRequest request, HttpResponse.BodyHandler<T> handler, Duration limit) {
        var pending = http.sendAsync(request, handler);
        try {
            return pending.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModrinthException("offline", e);
        } catch (ExecutionException | TimeoutException e) {
            pending.cancel(true);
            throw new ModrinthException("offline", e);
        }
    }
}
