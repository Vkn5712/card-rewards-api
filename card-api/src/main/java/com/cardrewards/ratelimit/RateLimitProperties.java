package com.cardrewards.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bucket sizes, bound from the {@code rate-limit.*} section of application.yml. */
@ConfigurationProperties(prefix = "rate-limit")
public record RateLimitProperties(Bucket user, Bucket client) {

    /** {@code capacity} requests at once, then {@code refillPerSecond} sustained. */
    public record Bucket(int capacity, double refillPerSecond) {
    }
}
