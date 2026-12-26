package com.cardrewards.portal;

import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * People log in at auth-server and come back with a one-time code, which this server swaps for tokens. The
 * tokens stay in the session on the server. The browser only ever holds a session cookie that scripts cannot
 * read, so a script injected into a page has no token to steal.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    static final String CLIENT = "cards";

    @Bean
    SecurityFilterChain pages(HttpSecurity http, ClientRegistrationRepository clients) throws Exception {
        // Also ends the session at auth-server. Otherwise the next "log in" would let anyone straight back in.
        OidcClientInitiatedLogoutSuccessHandler logout = new OidcClientInitiatedLogoutSuccessHandler(clients);
        logout.setPostLogoutRedirectUri("{baseUrl}/");
        return http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health/**", "/webjars/**", "/portal.css", "/portal.js").permitAll()
                        .anyRequest().authenticated())
                .oauth2Login(login -> login.defaultSuccessUrl("/"))
                .logout(out -> out.logoutSuccessHandler(logout))
                // A background call cannot follow a redirect to a login page; portal.js reloads the page on 401.
                .exceptionHandling(errors -> errors.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        PathPatternRequestMatcher.withDefaults().matcher("/ajax/**")))
                // Only this site's own files may run or load, so injected inline script does nothing.
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                        "default-src 'self'; frame-ancestors 'none'; base-uri 'none'; object-src 'none'")))
                .build();
    }

    /** Written out rather than discovered, because inside Docker the browser and this server use different addresses. */
    @Bean
    ClientRegistrationRepository clients(PortalProperties properties) {
        return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId(CLIENT)
                .clientId("portal")
                .clientSecret(properties.clientSecret())
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .scope("openid", "profile", "cards:read", "cards:manage", "rewards:redeem")
                .issuerUri(properties.authUrl())
                .authorizationUri(properties.authUrl() + "/oauth2/authorize")
                .tokenUri(properties.authInternalUrl() + "/oauth2/token")
                .jwkSetUri(properties.authInternalUrl() + "/oauth2/jwks")
                .userNameAttributeName("sub")
                .providerConfigurationMetadata(Map.of("end_session_endpoint", properties.authUrl() + "/connect/logout"))
                .build());
    }

    /** Tokens go in the session, and so into Redis. The default keeps them in this instance's memory. */
    @Bean
    OAuth2AuthorizedClientRepository tokens() {
        return new HttpSessionOAuth2AuthorizedClientRepository();
    }

    /**
     * Renews the access token when it is about to expire. auth-server sends a new ID token along and forgets the
     * old one, and logging out needs the current one. Publishing the event is what makes Spring Security replace
     * it in the session. Without it, nobody could log out once their first access token had expired.
     */
    @Bean
    OAuth2AuthorizedClientManager tokenManager(ClientRegistrationRepository clients, OAuth2AuthorizedClientRepository tokens,
                                               ApplicationEventPublisher events) {
        DefaultOAuth2AuthorizedClientManager manager = new DefaultOAuth2AuthorizedClientManager(clients, tokens);
        manager.setAuthorizedClientProvider(
                OAuth2AuthorizedClientProviderBuilder.builder().authorizationCode()
                        .refreshToken(refresh -> refresh.eventPublisher(events)).build());
        return manager;
    }
}
