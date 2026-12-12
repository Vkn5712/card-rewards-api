package com.cardrewards.transaction;

import com.cardrewards.card.Card;
import com.cardrewards.card.CardRepository;
import com.cardrewards.common.BusinessRuleException;
import com.cardrewards.common.NotFoundException;
import com.cardrewards.rewards.RewardService;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionService {

    private final CardRepository cards;
    private final CardTransactionRepository transactions;
    private final RewardService rewardService;
    private final Clock clock;

    public TransactionService(CardRepository cards, CardTransactionRepository transactions,
                              RewardService rewardService, Clock clock) {
        this.cards = cards;
        this.transactions = transactions;
        this.rewardService = rewardService;
        this.clock = clock;
    }

    /** A card's transactions, newest first, optionally filtered by status and a time range [from, to). */
    @Transactional(readOnly = true)
    public Page<CardTransaction> history(Long cardId, TransactionStatus status, Instant from, Instant to,
                                         int page, int size) {
        if (!cards.existsById(cardId)) {
            throw NotFoundException.card(cardId);
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw new BusinessRuleException("INVALID_RANGE", "'from' must be before 'to'", HttpStatus.BAD_REQUEST);
        }
        Specification<CardTransaction> filter = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("cardId"), cardId));
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        Sort newestFirst = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        return transactions.findAll(filter, PageRequest.of(page, size, newestFirst));
    }

    @Transactional(readOnly = true)
    public CardTransaction get(Long id) {
        return transactions.findById(id).orElseThrow(() -> NotFoundException.transaction(id));
    }

    /** Refund/void an approved purchase: restore the credit and take back the points it earned. */
    @Transactional
    public CardTransaction reverse(Long id) {
        CardTransaction txn = transactions.findByIdForUpdate(id).orElseThrow(() -> NotFoundException.transaction(id));
        if (txn.getStatus() != TransactionStatus.APPROVED) {
            throw new BusinessRuleException("NOT_REVERSIBLE",
                    "Only approved transactions can be reversed; this one is " + txn.getStatus(), HttpStatus.CONFLICT);
        }
        Card card = cards.findByIdForUpdate(txn.getCardId())
                .orElseThrow(() -> NotFoundException.card(txn.getCardId()));

        card.credit(txn.getAmount());
        rewardService.clawBack(card, txn);
        txn.markReversed(Instant.now(clock));
        return txn;
    }
}
