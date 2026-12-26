package com.cardrewards.auth;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;

/** The applications allowed to ask for tokens, and the most each may be given. */
@Configuration(proxyBeanMethods = false)
class Clients {

    static final String CLI_REDIRECT = "http://127.0.0.1:8765/callback";

    @Bean
    RegisteredClientRepository registeredClients(AuthProperties properties) {
        return new InMemoryRegisteredClientRepository(
                portal(properties), paymentGateway(properties), commandLine(properties));
    }

    /** Acts for a person who logs in. Its server keeps the secret and the tokens; the browser sees neither. */
    private static RegisteredClient portal(AuthProperties properties) {
        return RegisteredClient.withId("portal").clientId("portal")
                .clientSecret(properties.portalSecret())
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .redirectUri(properties.portalUrl() + "/login/oauth2/code/cards")
                .postLogoutRedirectUri(properties.portalUrl() + "/")
                .scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE)
                .scope("cards:read").scope("cards:manage").scope("rewards:redeem")
                // PKCE even though it has a secret: a stolen authorization code is useless without the verifier.
                .clientSettings(ClientSettings.builder().requireProofKey(true).build())
                .tokenSettings(TokenSettings.builder()
                        .accessTokenTimeToLive(properties.accessTokenTtl())
                        .refreshTokenTimeToLive(Duration.ofHours(8))
                        // Single-use refresh tokens would log people out at random: a page makes several calls at
                        // once, and when the access token has just expired they all refresh with the same token.
                        // Rotation protects public clients; this one has to prove its secret on every refresh.
                        .reuseRefreshTokens(true)
                        .build())
                .build();
    }

    /** Acts for itself, with no person involved. It can create purchases and cannot read a cardholder's data. */
    private static RegisteredClient paymentGateway(AuthProperties properties) {
        return RegisteredClient.withId("payment-gateway").clientId("payment-gateway")
                .clientSecret(properties.gatewaySecret())
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .scope("payments:authorize").scope("payments:reverse")
                .tokenSettings(TokenSettings.builder().accessTokenTimeToLive(properties.accessTokenTtl()).build())
                .build();
    }

    /** scripts/token.sh. A script cannot keep a secret, so it is a public client that relies on PKCE alone. */
    private static RegisteredClient commandLine(AuthProperties properties) {
        return RegisteredClient.withId("demo-cli").clientId("demo-cli")
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(CLI_REDIRECT)
                .scope("cards:read").scope("cards:manage").scope("rewards:redeem")
                .clientSettings(ClientSettings.builder().requireProofKey(true).build())
                .tokenSettings(TokenSettings.builder().accessTokenTimeToLive(properties.accessTokenTtl()).build())
                .build();
    }
}
