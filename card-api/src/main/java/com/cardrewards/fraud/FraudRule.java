package com.cardrewards.fraud;

import com.cardrewards.transaction.DeclineReason;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/**
 * One fraud check. Adding a rule means adding one {@code @Component} that implements this interface;
 * {@link FraudEngine} picks it up without any other change.
 */
public interface FraudRule {

    Optional<DeclineReason> evaluate(Attempt attempt);

    /** The authorization being checked. */
    record Attempt(Long cardId, BigDecimal amount, Instant at) {
    }
}
