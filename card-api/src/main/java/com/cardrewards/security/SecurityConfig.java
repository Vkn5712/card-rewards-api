package com.cardrewards.security;

import static org.springframework.security.authorization.AuthorityAuthorizationManager.hasAuthority;
import static org.springframework.security.authorization.AuthorizationManagers.allOf;
import static org.springframework.security.authorization.AuthorizationManagers.anyOf;

import com.cardrewards.ratelimit.RateLimitFilter;
import jakarta.servlet.DispatcherType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * An OAuth2 resource server. Two separate things are checked on each request:
 * <ul>
 *   <li><b>scope</b>: what the <em>application</em> holding the token was allowed to do</li>
 *   <li><b>role</b>: what the <em>person</em> using that application is allowed to do</li>
 * </ul>
 * The portal asks for {@code cards:manage} for everybody who logs in, so the scope alone must not be enough
 * to issue a card. Which card is then checked by {@link CardAccess}.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    static final String CARD_OPS = "ROLE_CARD_OPS";
    private static final String CARDS_READ = "SCOPE_cards:read";
    private static final String CARDS_MANAGE = "SCOPE_cards:manage";
    private static final String REWARDS_REDEEM = "SCOPE_rewards:redeem";
    private static final String PAYMENTS_AUTHORIZE = "SCOPE_payments:authorize";
    private static final String PAYMENTS_REVERSE = "SCOPE_payments:reverse";

    @Bean
    SecurityFilterChain api(HttpSecurity http, ProblemResponses problems, RateLimitFilter rateLimit) throws Exception {
        return http
                // CSRF works by abusing cookies the browser attaches by itself. This API only accepts a bearer token.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                        .permitAll()
                        // Purchases come from the payment gateway. No person, staff included, can create one.
                        .requestMatchers(HttpMethod.POST, "/api/cards/*/transactions").hasAuthority(PAYMENTS_AUTHORIZE)
                        .requestMatchers(HttpMethod.POST, "/api/transactions/*/reversal").access(anyOf(
                                hasAuthority(PAYMENTS_REVERSE), allOf(hasAuthority(CARDS_MANAGE), hasAuthority(CARD_OPS))))
                        .requestMatchers(HttpMethod.POST, "/api/cards")
                        .access(allOf(hasAuthority(CARDS_MANAGE), hasAuthority(CARD_OPS)))
                        .requestMatchers(HttpMethod.PATCH, "/api/cards/*/status").hasAuthority(CARDS_MANAGE)
                        .requestMatchers(HttpMethod.POST, "/api/cards/*/rewards/redemptions").hasAuthority(REWARDS_REDEEM)
                        .requestMatchers(HttpMethod.GET, "/api/**").hasAuthority(CARDS_READ)
                        // A new endpoint is closed until someone adds a rule for it.
                        .anyRequest().denyAll())
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(problems)
                        .accessDeniedHandler(problems))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                // After authentication, so a limit belongs to a known caller and not to a shared IP address.
                .addFilterAfter(rateLimit, BearerTokenAuthenticationFilter.class)
                .build();
    }

    /** Spring Boot would also register the filter outside the security chain, where the caller is not known yet. */
    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitOnlyInsideSecurityChain(RateLimitFilter filter) {
        FilterRegistrationBean<RateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    private static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter(); // "scope" -> SCOPE_...
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
            authorities.addAll(roles(jwt));
            return authorities;
        });
        return converter;
    }

    private static List<SimpleGrantedAuthority> roles(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        return roles == null ? List.of() : roles.stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
    }
}
