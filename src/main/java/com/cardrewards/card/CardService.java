package com.cardrewards.card;

import com.cardrewards.card.CardDtos.CreateCardRequest;
import com.cardrewards.common.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CardService {

    private final CardRepository cards;
    private final Clock clock;

    public CardService(CardRepository cards, Clock clock) {
        this.cards = cards;
        this.clock = clock;
    }

    @Transactional
    public Card create(CreateCardRequest request) {
        String digits = Luhn.normalize(request.cardNumber());
        String last4 = digits.substring(digits.length() - 4);
        return cards.save(new Card(request.holderName().trim(), last4, request.creditLimit(), Instant.now(clock)));
    }

    @Transactional(readOnly = true)
    public Card get(Long id) {
        return cards.findById(id).orElseThrow(() -> NotFoundException.card(id));
    }

    @Transactional
    public Card changeStatus(Long id, CardStatus status) {
        Card card = cards.findByIdForUpdate(id).orElseThrow(() -> NotFoundException.card(id));
        card.changeStatus(status);
        return card;
    }
}
