package com.cardrewards.fraud;

import com.cardrewards.transaction.CardTransactionRepository;
import com.cardrewards.transaction.DeclineReason;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Declines when a card already has too many attempts inside a short window.
 * Declined attempts count too: a burst of small declined charges is a classic sign of card testing.
 */
@Component
@Order(1)
public class VelocityRule implements FraudRule {

    private final CardTransactionRepository transactions;
    private final FraudProperties.Velocity config;

    public VelocityRule(CardTransactionRepository transactions, FraudProperties properties) {
        this.transactions = transactions;
        this.config = properties.velocity();
    }

    @Override
    public Optional<DeclineReason> evaluate(Attempt attempt) {
        long recent = transactions.countByCardIdAndCreatedAtAfter(attempt.cardId(), attempt.at().minus(config.window()));
        return recent >= config.maxTransactions() ? Optional.of(DeclineReason.VELOCITY_LIMIT) : Optional.empty();
    }
}
