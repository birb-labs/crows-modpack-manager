package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class LoopbackLoginTest {
    private static Map<String, String> query(URI url) {
        return Arrays.stream(url.getRawQuery().split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(pair -> pair[0], pair -> pair[1]));
    }

    private static HttpResponse<String> callback(String port, String parameters) throws IOException, InterruptedException {
        var uri = URI.create("http://127.0.0.1:" + port + "/callback?" + parameters);
        try (var http = HttpClient.newHttpClient()) {
            return http.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test
    void sendsTheBrowserToTheServerWithAChallenge() throws Exception {
        try (var login = LoopbackLogin.start(ServerAddress.DEFAULT, "pt-BR")) {
            var parameters = query(login.url());
            var hash = MessageDigest.getInstance("SHA-256").digest(login.verifier().getBytes());

            assertTrue(login.url().toString().startsWith("https://crows.birblabs.com/authorize?"));
            assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(hash), parameters.get("challenge"));
            assertEquals(43, login.verifier().length());
            assertTrue(parameters.get("state").matches("[\\w-]{22}"));
            assertTrue(Integer.parseInt(parameters.get("port")) >= 1024);
            assertEquals("pt-BR", parameters.get("lang"));
        }
    }

    @Test
    void acceptsOnlyTheAnswerToItsOwnRequest() throws Exception {
        try (var login = LoopbackLogin.start(ServerAddress.DEFAULT, "es")) {
            var parameters = query(login.url());
            var port = parameters.get("port");

            for (var bad : new String[] {"code=x&state=wrong", "state=" + parameters.get("state"), "", "code=x"}) {
                assertEquals(400, callback(port, bad).statusCode(), bad);
            }
            assertFalse(login.code().isDone());

            var answer = callback(port, "code=abc&state=" + parameters.get("state"));
            assertEquals(200, answer.statusCode());
            assertTrue(answer.body().contains("pesta\u00f1a"), answer.body());
            assertEquals("abc", login.code().get(2, TimeUnit.SECONDS));
        }
    }

    @Test
    void stopsListeningWhenClosed() {
        var login = LoopbackLogin.start(ServerAddress.DEFAULT, "en-US");
        var port = query(login.url()).get("port");

        login.close();

        assertTrue(login.code().isCancelled());
        assertThrows(IOException.class, () -> callback(port, "code=x&state=y"));
    }
}
