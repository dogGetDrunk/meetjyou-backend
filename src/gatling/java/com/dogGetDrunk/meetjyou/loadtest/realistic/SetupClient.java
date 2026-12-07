package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.model.Account;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

/**
 * Plain HTTP calls made outside the measured load: issuing local dev accounts, refreshing their
 * tokens and building the fixture. Kept out of Gatling so preparation never shows up in stage stats.
 */
final class SetupClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final int SUCCESS_MIN = 200;
    private static final int SUCCESS_MAX = 299;

    // HTTP/1.1 on purpose: nginx ends an HTTP/2 connection with GOAWAY after its per-connection
    // request limit, and this client fails the in-flight request instead of resending it. Over
    // HTTP/1.1 the close is announced in a response and the next call opens a new connection.
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(TIMEOUT)
            .build();
    private final String baseUrl;

    SetupClient(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    HttpClient.Version httpVersion() {
        return client.version();
    }

    /** Local dev profile only: creates a user and returns its token. */
    Account register(String email, String nickname) {
        JsonNode body = send("POST", "/api/v1/dev/auth/register", null, Json.write(Map.of("email", email, "nickname", nickname)));
        return account(body);
    }

    /** Local dev profile only: a fresh token for an existing user. */
    Account devToken(String userUuid) {
        return account(send("POST", "/api/v1/dev/auth/token?uuid=" + userUuid, null, null));
    }

    JsonNode post(String path, String token, String json) {
        return send("POST", path, token, json);
    }

    JsonNode put(String path, String token, String json) {
        return send("PUT", path, token, json);
    }

    JsonNode get(String path, String token) {
        return send("GET", path, token, null);
    }

    private static Account account(JsonNode body) {
        String token = Json.text(body, "accessToken");
        return new Account(Json.text(body, "uuid"), token, expiry(token));
    }

    /** The token's own {@code exp} claim, so the expiry guard checks what the server will enforce. */
    static Instant expiry(String jwt) {
        String[] parts = jwt.split("\\.");
        byte[] payload = Base64.getUrlDecoder().decode(parts[1]);
        long exp = Json.parse(new String(payload, StandardCharsets.UTF_8)).path("exp").asLong();
        return Instant.ofEpochSecond(exp);
    }

    private JsonNode send(String method, String path, String token, String json) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try {
            HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < SUCCESS_MIN || response.statusCode() > SUCCESS_MAX) {
                throw new IllegalStateException("%s %s -> %d %s".formatted(method, path, response.statusCode(), response.body()));
            }
            return Json.parse(response.body());
        } catch (IOException e) {
            throw new IllegalStateException(method + " " + path + " failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(method + " " + path + " interrupted", e);
        }
    }
}
