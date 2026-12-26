package com.cardrewards.spending;

import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "spending")
public record SpendingProperties(Duration cacheTtl, ZoneId zone) {
}
