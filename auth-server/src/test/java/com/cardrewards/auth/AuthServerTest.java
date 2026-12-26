package com.cardrewards.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

@SpringBootTest(properties = "auth.access-token-ttl=5m")
@AutoConfigureMockMvc
class AuthServerTest {

    private static final String PORTAL_CALLBACK = "http://localhost:8081/login/oauth2/code/cards";
    private static final String VERIFIER = "a-code-verifier-that-is-at-least-43-characters-long";

    @Autowired
    private MockMvc mvc;

    @Test
    void theGatewayGetsATokenThatActsForItselfAndNobodyElse() throws Exception {
        String body = clientCredentials("gateway-secret", "payments:authorize").andExpect(status().isOk())
                .andExpect(jsonPath("$.refresh_token").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        JWTClaimsSet token = verified(JsonPath.read(body, "$.access_token"));
        assertThat(token.getSubject()).isEqualTo("payment-gateway").isEqualTo(token.getStringClaim("client_id"));
        assertThat(token.getAudience()).containsExactly("card-api");
        assertThat(token.getIssuer()).isEqualTo("http://localhost:9000");
        assertThat(token.getStringListClaim("scope")).containsExactly("payments:authorize");
        assertThat(token.getClaim("roles")).isNull();
        assertThat(Duration.between(token.getIssueTime().toInstant(), token.getExpirationTime().toInstant()))
                .isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void theGatewayCannotGetAScopeItWasNotGivenOrUseAWrongSecret() throws Exception {
        clientCredentials("gateway-secret", "cards:read").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_scope"));
        clientCredentials("wrong", "payments:authorize").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_client"));
    }

    @Test
    void loggingInThroughThePortalGivesAccessRefreshAndIdTokens() throws Exception {
        String body = exchange(codeFor(login("priya", "password")), VERIFIER).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        JWTClaimsSet access = verified(JsonPath.read(body, "$.access_token"));
        assertThat(access.getSubject()).isEqualTo("priya");
        assertThat(access.getAudience()).containsExactly("card-api");
        assertThat(access.getStringListClaim("roles")).containsExactly("CARD_OPS");

        // The ID token is for the portal, so the card API must be able to tell it apart by its audience.
        JWTClaimsSet id = verified(JsonPath.read(body, "$.id_token"));
        assertThat(id.getAudience()).containsExactly("portal");
        assertThat(id.getStringClaim("name")).isEqualTo("Priya Nair");

        mvc.perform(post("/oauth2/token").with(httpBasic("portal", "portal-secret"))
                        .param("grant_type", "refresh_token").param("refresh_token", JsonPath.read(body, "$.refresh_token").toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.access_token").exists());
    }

    /** A refresh replaces the ID token, so the portal has to log out with the latest one. */
    @Test
    void loggingOutNeedsTheLatestIdTokenAndOtherwiseAsksForConfirmation() throws Exception {
        MockHttpSession session = login("asha", "password");
        String first = exchange(codeFor(session), VERIFIER).andReturn().getResponse().getContentAsString();
        String second = mvc.perform(post("/oauth2/token").with(httpBasic("portal", "portal-secret"))
                        .param("grant_type", "refresh_token").param("refresh_token", JsonPath.read(first, "$.refresh_token").toString()))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(logout(first).session(session)).andExpect(redirectedUrl("/logout"));
        assertThat(session.isInvalid()).isFalse();
        mvc.perform(logout(second).session(session)).andExpect(redirectedUrl("http://localhost:8081/"));
        assertThat(session.isInvalid()).isTrue();
    }

    private static MockHttpServletRequestBuilder logout(String tokens) {
        return get("/connect/logout").queryParam("id_token_hint", JsonPath.read(tokens, "$.id_token").toString())
                .queryParam("post_logout_redirect_uri", "http://localhost:8081/");
    }

    @Test
    void aStolenCodeIsUselessWithoutTheVerifierAndWorksOnlyOnce() throws Exception {
        MockHttpSession session = login("asha", "password");
        exchange(codeFor(session), "some-other-verifier-that-is-also-43-characters-long").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));

        String code = codeFor(session);
        exchange(code, VERIFIER).andExpect(status().isOk());
        exchange(code, VERIFIER).andExpect(status().isBadRequest());
    }

    @Test
    void aRequestWithoutPkceIsTurnedAway() throws Exception {
        mvc.perform(authorizeRequest(PORTAL_CALLBACK, false).session(login("asha", "password")))
                .andExpect(header().string("Location", allOf(
                        startsWith(PORTAL_CALLBACK + "?error=invalid_request"), containsString("code_challenge"))));
    }

    @Test
    void aCodeIsNeverSentToAnUnknownAddress() throws Exception {
        mvc.perform(authorizeRequest("http://evil.test/callback", true).session(login("asha", "password")))
                .andExpect(status().isBadRequest()); // an error page here, not a redirect there
    }

    @Test
    void peopleWhoAreNotLoggedInAreSentToTheLoginPage() throws Exception {
        mvc.perform(authorizeRequest(PORTAL_CALLBACK, true)).andExpect(redirectedUrl("/login"));
        mvc.perform(post("/login").with(csrf()).param("username", "asha").param("password", "guess"))
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void aConfiguredSigningKeyIsReadFromPem() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(pair.getPrivate().getEncoded()) + "\n-----END PRIVATE KEY-----\n";

        assertThat(SigningKey.fromPem(pem).toRSAPublicKey()).isEqualTo(pair.getPublic());
    }

    private ResultActions clientCredentials(String secret, String scope) throws Exception {
        return mvc.perform(post("/oauth2/token").with(httpBasic("payment-gateway", secret))
                .param("grant_type", "client_credentials").param("scope", scope));
    }

    private MockHttpSession login(String user, String password) throws Exception {
        return (MockHttpSession) mvc.perform(post("/login").with(csrf()).param("username", user).param("password", password))
                .andExpect(redirectedUrl("http://localhost:8081")).andReturn().getRequest().getSession();
    }

    private String codeFor(MockHttpSession session) throws Exception {
        String callback = mvc.perform(authorizeRequest(PORTAL_CALLBACK, true).session(session))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        assertThat(callback).startsWith(PORTAL_CALLBACK).contains("state=xyz");
        return UriComponentsBuilder.fromUriString(callback).build().getQueryParams().getFirst("code");
    }

    private static MockHttpServletRequestBuilder authorizeRequest(String redirectUri, boolean pkce) throws Exception {
        MockHttpServletRequestBuilder request = get("/oauth2/authorize").accept(MediaType.TEXT_HTML)
                .queryParam("response_type", "code").queryParam("client_id", "portal")
                .queryParam("redirect_uri", redirectUri).queryParam("state", "xyz")
                .queryParam("scope", "openid profile cards:read");
        if (pkce) {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII));
            request.queryParam("code_challenge_method", "S256")
                    .queryParam("code_challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(hash));
        }
        return request;
    }

    private ResultActions exchange(String code, String verifier) throws Exception {
        return mvc.perform(post("/oauth2/token").with(httpBasic("portal", "portal-secret"))
                .param("grant_type", "authorization_code").param("code", code)
                .param("redirect_uri", PORTAL_CALLBACK).param("code_verifier", verifier));
    }

    /** Checks the signature against the key published at /oauth2/jwks, as the card API does. */
    private JWTClaimsSet verified(String token) throws Exception {
        String keys = mvc.perform(get("/oauth2/jwks")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(keys).doesNotContain("\"d\""); // the private exponent
        SignedJWT jwt = SignedJWT.parse(token);
        assertThat(jwt.verify(new RSASSAVerifier(
                JWKSet.parse(keys).getKeyByKeyId(jwt.getHeader().getKeyID()).toRSAKey()))).isTrue();
        return jwt.getJWTClaimsSet();
    }
}
