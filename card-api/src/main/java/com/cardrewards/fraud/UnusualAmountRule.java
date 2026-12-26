package com.cardrewards.fraud;

import com.cardrewards.transaction.CardTransaction;
import com.cardrewards.transaction.CardTransactionRepository;
import com.cardrewards.transaction.DeclineReason;
import com.cardrewards.transaction.TransactionStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Compares the amount with the card's own spending pattern.
 * <ul>
 *   <li>New card (fewer than {@code minHistory} approved purchases): decline above a fixed ceiling.</li>
 *   <li>Established card: decline when the amount is above {@code spikeFloor} AND more than
 *       {@code spikeMultiplier} times the average of its last 20 approved purchases.</li>
 * </ul>
 * The floor stops small purchases being flagged on cards that usually spend very little.
 */
@Component
@Order(2)
public class UnusualAmountRule implements FraudRule {

    private final CardTransactionRepository transactions;
    private final FraudProperties.Amount config;

    public UnusualAmountRule(CardTransactionRepository transactions, FraudProperties properties) {
        this.transactions = transactions;
        this.config = properties.amount();
    }

    @Override
    public Optional<DeclineReason> evaluate(Attempt attempt) {
        List<CardTransaction> recent =
                transactions.findTop20ByCardIdAndStatusOrderByCreatedAtDesc(attempt.cardId(), TransactionStatus.APPROVED);
        BigDecimal amount = attempt.amount();

        boolean unusual;
        if (recent.size() < config.minHistory()) {
            unusual = amount.compareTo(config.newCardCeiling()) > 0;
        } else {
            BigDecimal average = recent.stream()
                    .map(CardTransaction::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(recent.size()), 2, RoundingMode.HALF_UP);
            BigDecimal spikeThreshold = average.multiply(config.spikeMultiplier());
            unusual = amount.compareTo(config.spikeFloor()) > 0 && amount.compareTo(spikeThreshold) > 0;
        }
        return unusual ? Optional.of(DeclineReason.UNUSUAL_AMOUNT) : Optional.empty();
    }
}
