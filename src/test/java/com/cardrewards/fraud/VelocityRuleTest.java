package com.cardrewards.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cardrewards.transaction.CardTransactionRepository;
import com.cardrewards.transaction.DeclineReason;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class VelocityRuleTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private final CardTransactionRepository transactions = mock(CardTransactionRepository.class);
    private final FraudProperties properties = new FraudProperties(
            new FraudProperties.Velocity(5, Duration.ofMinutes(10)), null);
    private final VelocityRule rule = new VelocityRule(transactions, properties);

    private final FraudRule.Attempt attempt = new FraudRule.Attempt(1L, new BigDecimal("500.00"), NOW);

    @Test
    void allowsWhenBelowTheLimit() {
        when(transactions.countByCardIdAndCreatedAtAfter(1L, NOW.minus(Duration.ofMinutes(10)))).thenReturn(4L);

        assertThat(rule.evaluate(attempt)).isEmpty();
    }

    @Test
    void declinesOnceTheLimitIsReached() {
        when(transactions.countByCardIdAndCreatedAtAfter(1L, NOW.minus(Duration.ofMinutes(10)))).thenReturn(5L);

        assertThat(rule.evaluate(attempt)).contains(DeclineReason.VELOCITY_LIMIT);
    }

    @Test
    void onlyLooksBackAcrossTheConfiguredWindow() {
        rule.evaluate(attempt);

        verify(transactions).countByCardIdAndCreatedAtAfter(1L, Instant.parse("2026-12-12T09:50:00Z"));
    }
}
