package com.cardrewards.auth;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "auth")
public record AuthProperties(String issuer, String signingKey, Duration accessTokenTtl, String portalUrl, String portalSecret,
                             String gatewaySecret, List<DemoUser> users) {

    /** {@code password} is a BCrypt hash. */
    public record DemoUser(String id, String name, String password, String role) {
    }
}
