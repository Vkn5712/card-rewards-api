package com.cardrewards.e2e;

import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** The running stack: its addresses, the payment gateway's side of it, and docker compose for breaking things. */
final class Stack {

    static final String PORTAL = "http://localhost:8081";
    static final String AUTH = "http://localhost:9000";
    static final String API = env("API_URL", "http://localhost:8080");

    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5)).build();

    private Stack() {
    }

    static String gatewayToken() {
        String credentials = Base64.getEncoder().encodeToString("payment-gateway:gateway-secret".getBytes(StandardCharsets.UTF_8));
        String body = send(HttpRequest.newBuilder(URI.create(AUTH + "/oauth2/token"))
                .header("Authorization", "Basic " + credentials)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials&scope="
                        + URLEncoder.encode("payments:authorize payments:reverse", StandardCharsets.UTF_8)))).body();
        return JsonPath.read(body, "$.access_token");
    }

    static HttpResponse<String> buy(String token, long card, String amount, String merchant, String category) {
        return send(HttpRequest.newBuilder(URI.create(API + "/api/cards/" + card + "/transactions"))
                .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"amount": %s, "merchantName": "%s", "merchantCategory": "%s"}""".formatted(amount, merchant, category))));
    }

    static HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return HTTP.send(request.timeout(Duration.ofSeconds(15)).build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Runs docker compose in the repository root and fails if it does. COMPOSE_PROJECT_NAME and COMPOSE_FILE apply. */
    static void compose(String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("docker", "compose"));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).directory(new java.io.File("..")).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(2, TimeUnit.MINUTES) || process.exitValue() != 0) {
            throw new IllegalStateException(String.join(" ", command) + " failed:\n" + output);
        }
    }

    static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
