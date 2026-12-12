package com.cardrewards.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cardrewards.transaction.CardTransaction;
import com.cardrewards.transaction.CardTransactionRepository;
import com.cardrewards.transaction.DeclineReason;
import com.cardrewards.transaction.MerchantCategory;
import com.cardrewards.transaction.TransactionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class UnusualAmountRuleTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private final CardTransactionRepository transactions = mock(CardTransactionRepository.class);
    private final FraudProperties properties = new FraudProperties(null, new FraudProperties.Amount(
            5, new BigDecimal("5"), new BigDecimal("10000.00"), new BigDecimal("200000.00")));
    private final UnusualAmountRule rule = new UnusualAmountRule(transactions, properties);

    @Test
    void newCardIsOnlyCheckedAgainstTheHardCeiling() {
        givenApprovedHistory(2, "100.00");

        assertThat(rule.evaluate(attempt("150000.00"))).isEmpty();
        assertThat(rule.evaluate(attempt("200000.01"))).contains(DeclineReason.UNUSUAL_AMOUNT);
    }

    @Test
    void establishedCardIsFlaggedForASpikeAboveItsOwnAverage() {
        givenApprovedHistory(10, "3000.00"); // average 3000 -> spike threshold 15000

        assertThat(rule.evaluate(attempt("14000.00"))).isEmpty();
        assertThat(rule.evaluate(attempt("15000.01"))).contains(DeclineReason.UNUSUAL_AMOUNT);
    }

    @Test
    void smallPurchasesAreNeverFlaggedEvenOnLowSpendingCards() {
        givenApprovedHistory(10, "50.00"); // threshold 250, but the 10000 floor applies

        assertThat(rule.evaluate(attempt("9000.00"))).isEmpty();
        assertThat(rule.evaluate(attempt("10000.01"))).contains(DeclineReason.UNUSUAL_AMOUNT);
    }

    private void givenApprovedHistory(int count, String amount) {
        CardTransaction txn = CardTransaction.approved(
                1L, new BigDecimal(amount), "Store", MerchantCategory.SHOPPING, 0, null, NOW);
        List<CardTransaction> history = Collections.nCopies(count, txn);
        when(transactions.findTop20ByCardIdAndStatusOrderByCreatedAtDesc(1L, TransactionStatus.APPROVED))
                .thenReturn(history);
    }

    private static FraudRule.Attempt attempt(String amount) {
        return new FraudRule.Attempt(1L, new BigDecimal(amount), NOW);
    }
}
