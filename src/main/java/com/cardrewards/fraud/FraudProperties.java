package com.cardrewards.fraud;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Thresholds for the fraud rules, bound from the {@code fraud.*} section of application.yml. */
@ConfigurationProperties(prefix = "fraud")
public record FraudProperties(Velocity velocity, Amount amount) {

    public record Velocity(int maxTransactions, Duration window) {
    }

    public record Amount(int minHistory, BigDecimal spikeMultiplier, BigDecimal spikeFloor, BigDecimal newCardCeiling) {
    }
}
