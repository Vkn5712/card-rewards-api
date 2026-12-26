package com.cardrewards.transaction;

import com.cardrewards.card.Card;
import com.cardrewards.card.CardRepository;
import com.cardrewards.common.BusinessRuleException;
import com.cardrewards.common.NotFoundException;
import com.cardrewards.fraud.FraudEngine;
import com.cardrewards.fraud.FraudRule;
import com.cardrewards.rewards.RewardCalculator;
import com.cardrewards.rewards.RewardService;
import com.cardrewards.transaction.TransactionDtos.AuthorizeRequest;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decides whether a purchase is approved. All steps run in one database transaction:
 * <ol>
 *   <li>Lock the card row, so parallel requests on the same card queue up instead of racing.</li>
 *   <li>If the Idempotency-Key was seen before, return the original result (a retry never charges twice).</li>
 *   <li>Checks, cheapest first: card blocked, not enough credit, then the fraud rules.</li>
 *   <li>Approved: debit available credit and earn points. Declined: record the attempt and the reason.</li>
 * </ol>
 */
@Service
public class AuthorizationService {

    public record Result(CardTransaction transaction, boolean replayed) {
    }

    private final CardRepository cards;
    private final CardTransactionRepository transactions;
    private final FraudEngine fraudEngine;
    private final RewardCalculator rewardCalculator;
    private final RewardService rewardService;
    private final Clock clock;

    public AuthorizationService(CardRepository cards, CardTransactionRepository transactions, FraudEngine fraudEngine,
                                RewardCalculator rewardCalculator, RewardService rewardService, Clock clock) {
        this.cards = cards;
        this.transactions = transactions;
        this.fraudEngine = fraudEngine;
        this.rewardCalculator = rewardCalculator;
        this.rewardService = rewardService;
        this.clock = clock;
    }

    @Transactional
    public Result authorize(Long cardId, AuthorizeRequest request, String idempotencyKey) {
        Card card = cards.findByIdForUpdate(cardId).orElseThrow(() -> NotFoundException.card(cardId));
        BigDecimal amount = request.amount();
        String merchant = request.merchantName().trim();
        MerchantCategory category = request.merchantCategory();

        if (idempotencyKey != null) {
            Optional<CardTransaction> previous = transactions.findByCardIdAndIdempotencyKey(cardId, idempotencyKey);
            if (previous.isPresent()) {
                if (!previous.get().matches(amount, merchant, category)) {
                    throw new BusinessRuleException("IDEMPOTENCY_KEY_REUSED",
                            "This Idempotency-Key was already used for a different purchase", HttpStatus.CONFLICT);
                }
                return new Result(previous.get(), true);
            }
        }

        Instant now = Instant.now(clock);
        Optional<DeclineReason> declineReason = firstDeclineReason(card, amount, now);
        if (declineReason.isPresent()) {
            CardTransaction declined = CardTransaction.declined(
                    cardId, amount, merchant, category, declineReason.get(), idempotencyKey, now);
            return new Result(transactions.save(declined), false);
        }

        card.debit(amount);
        long points = rewardCalculator.pointsFor(amount, category);
        CardTransaction approved = transactions.save(
                CardTransaction.approved(cardId, amount, merchant, category, points, idempotencyKey, now));
        rewardService.earn(card, approved);
        return new Result(approved, false);
    }

    private Optional<DeclineReason> firstDeclineReason(Card card, BigDecimal amount, Instant now) {
        if (!card.isActive()) {
            return Optional.of(DeclineReason.CARD_BLOCKED);
        }
        if (!card.hasAvailableCredit(amount)) {
            return Optional.of(DeclineReason.INSUFFICIENT_CREDIT);
        }
        return fraudEngine.check(new FraudRule.Attempt(card.getId(), amount, now));
    }
}
