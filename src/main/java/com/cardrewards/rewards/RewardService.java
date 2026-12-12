package com.cardrewards.rewards;

import com.cardrewards.card.Card;
import com.cardrewards.card.CardRepository;
import com.cardrewards.common.BusinessRuleException;
import com.cardrewards.common.NotFoundException;
import com.cardrewards.common.PageResponse;
import com.cardrewards.rewards.RewardDtos.LedgerEntryResponse;
import com.cardrewards.rewards.RewardDtos.RewardSummary;
import com.cardrewards.transaction.CardTransaction;
import java.time.Clock;
import java.time.Instant;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Keeps a card's points balance and its ledger in step: every balance change writes exactly one ledger entry. */
@Service
public class RewardService {

    public static final long MIN_REDEMPTION = 100;

    private final CardRepository cards;
    private final RewardLedgerRepository ledger;
    private final Clock clock;

    public RewardService(CardRepository cards, RewardLedgerRepository ledger, Clock clock) {
        this.cards = cards;
        this.ledger = ledger;
        this.clock = clock;
    }

    /** Called inside an authorization, with the card row already locked. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void earn(Card card, CardTransaction txn) {
        if (txn.getPointsEarned() == 0) {
            return;
        }
        card.addPoints(txn.getPointsEarned());
        ledger.save(new RewardLedgerEntry(card.getId(), txn.getId(), LedgerEntryType.EARN, txn.getPointsEarned(),
                "Earned on " + txn.getMerchantName() + " (" + txn.getMerchantCategory() + ")", Instant.now(clock)));
    }

    /**
     * Called inside a reversal, with the card row already locked. Takes back the points the purchase earned;
     * if some were already redeemed, takes back what is left rather than letting the balance go negative.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void clawBack(Card card, CardTransaction txn) {
        long points = Math.min(txn.getPointsEarned(), card.getRewardPoints());
        if (points == 0) {
            return;
        }
        card.deductPoints(points);
        ledger.save(new RewardLedgerEntry(card.getId(), txn.getId(), LedgerEntryType.REVERSAL, -points,
                "Reversed purchase at " + txn.getMerchantName(), Instant.now(clock)));
    }

    @Transactional
    public RewardSummary redeem(Long cardId, long points) {
        Card card = cards.findByIdForUpdate(cardId).orElseThrow(() -> NotFoundException.card(cardId));
        if (!card.isActive()) {
            throw new BusinessRuleException("CARD_BLOCKED", "Points cannot be redeemed on a blocked card");
        }
        if (card.getRewardPoints() < points) {
            throw new BusinessRuleException("INSUFFICIENT_POINTS",
                    "Cannot redeem " + points + " points; the balance is " + card.getRewardPoints());
        }
        card.deductPoints(points);
        ledger.save(new RewardLedgerEntry(cardId, null, LedgerEntryType.REDEEM, -points,
                "Redeemed " + points + " points", Instant.now(clock)));
        return summary(card, 0, 20);
    }

    @Transactional(readOnly = true)
    public RewardSummary summary(Long cardId, int page, int size) {
        Card card = cards.findById(cardId).orElseThrow(() -> NotFoundException.card(cardId));
        return summary(card, page, size);
    }

    private RewardSummary summary(Card card, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        PageResponse<LedgerEntryResponse> history =
                PageResponse.of(ledger.findByCardId(card.getId(), pageRequest), LedgerEntryResponse::from);
        return new RewardSummary(card.getId(), card.getRewardPoints(), history);
    }
}
