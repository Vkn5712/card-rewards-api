package com.cardrewards;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

/**
 * Stands in for auth-server: signs tokens and publishes the public key at a JWKS address. The API under test
 * runs its real token validation, so these tests cover signature, issuer, audience and expiry too.
 */
public final class TestTokens {

    static final String ISSUER = "http://auth.test";
    static final String USER_SCOPES = "openid cards:read cards:manage rewards:redeem";

    private static final RSAKey KEY = newKey();
    static final String JWKS_URI = publish(KEY);

    private TestTokens() {
    }

    /** A cardholder logged in through the portal. */
    static String cardholder(String userId) {
        return user(userId, "CARDHOLDER", claims -> { });
    }

    /** A member of card operations staff logged in through the portal. */
    static String cardOps() {
        return user("priya", "CARD_OPS", claims -> { });
    }

    /** The payment gateway, calling as itself with the client credentials grant. */
    static String gateway() {
        return sign(KEY, base("payment-gateway").claim("client_id", "payment-gateway")
                .claim("scope", List.of("payments:authorize", "payments:reverse")).build());
    }

    static String user(String userId, String role, Consumer<JWTClaimsSet.Builder> change) {
        JWTClaimsSet.Builder claims = base(userId).claim("client_id", "portal")
                .claim("scope", List.of(USER_SCOPES.split(" "))).claim("roles", List.of(role));
        change.accept(claims);
        return sign(KEY, claims.build());
    }

    static String signedByAStranger(String userId) {
        return sign(newKey(), base(userId).claim("scope", List.of(USER_SCOPES.split(" "))).build());
    }

    static String bearer(String token) {
        return "Bearer " + token;
    }

    private static JWTClaimsSet.Builder base(String subject) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder().issuer(ISSUER).audience("card-api").subject(subject)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plus(Duration.ofHours(8))));
    }

    private static String sign(RSAKey key, JWTClaimsSet claims) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static RSAKey newKey() {
        try {
            return new RSAKeyGenerator(2048).keyID("test-key").generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String publish(RSAKey key) {
        try {
            byte[] body = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/jwks", exchange -> {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.setExecutor(task -> Thread.ofVirtual().start(task));
            server.start();
            return "http://localhost:" + server.getAddress().getPort() + "/jwks";
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
