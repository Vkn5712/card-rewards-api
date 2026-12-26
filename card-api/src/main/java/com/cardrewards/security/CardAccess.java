package com.cardrewards.security;

import com.cardrewards.card.CardRepository;
import com.cardrewards.common.NotFoundException;
import com.cardrewards.transaction.CardTransaction;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Which cards the caller may touch. {@link SecurityConfig} decides what kind of request a token is good for;
 * this decides whether it is good for <em>this</em> card.
 *
 * <p>Someone else's card is reported as 404, exactly like a card that does not exist. Answering 403 would
 * tell an attacker counting through ids which cards are real.
 */
@Component
public class CardAccess {

    private final CardRepository cards;

    public CardAccess(CardRepository cards) {
        this.cards = cards;
    }

    public String userId() {
        return caller().getName();
    }

    public boolean isCardOps() {
        return caller().getAuthorities().stream()
                .anyMatch(authority -> SecurityConfig.CARD_OPS.equals(authority.getAuthority()));
    }

    /** The cardholder, or card operations staff. */
    public void requireView(Long cardId) {
        if (!isCardOps()) {
            requireOwner(cardId);
        }
    }

    /** The cardholder only: staff can look at a customer's points but never spend them. */
    public void requireOwner(Long cardId) {
        if (!cards.existsByIdAndOwnerId(cardId, userId())) {
            throw NotFoundException.card(cardId);
        }
    }

    public void requireViewOfTransaction(CardTransaction transaction) {
        if (!isCardOps() && !cards.existsByIdAndOwnerId(transaction.getCardId(), userId())) {
            throw NotFoundException.transaction(transaction.getId());
        }
    }

    private static Authentication caller() {
        return SecurityContextHolder.getContext().getAuthentication();
    }
}
