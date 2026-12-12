package com.cardrewards.fraud;

import com.cardrewards.transaction.DeclineReason;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Runs every {@link FraudRule} in {@code @Order} and returns the first decline reason, if any. */
@Component
public class FraudEngine {

    private final List<FraudRule> rules;

    public FraudEngine(List<FraudRule> rules) {
        this.rules = List.copyOf(rules);
    }

    public Optional<DeclineReason> check(FraudRule.Attempt attempt) {
        for (FraudRule rule : rules) {
            Optional<DeclineReason> reason = rule.evaluate(attempt);
            if (reason.isPresent()) {
                return reason;
            }
        }
        return Optional.empty();
    }
}
