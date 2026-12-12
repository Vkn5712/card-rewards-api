package com.cardrewards.card;

import com.cardrewards.card.CardDtos.CardResponse;
import com.cardrewards.card.CardDtos.CreateCardRequest;
import com.cardrewards.card.CardDtos.UpdateStatusRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cards")
@Tag(name = "Cards")
public class CardController {

    private final CardService cardService;

    public CardController(CardService cardService) {
        this.cardService = cardService;
    }

    @PostMapping
    @Operation(summary = "Issue a card", description = "Validates the card number with the Luhn check and stores only its last 4 digits.")
    public ResponseEntity<CardResponse> create(@Valid @RequestBody CreateCardRequest request) {
        Card card = cardService.create(request);
        return ResponseEntity.created(URI.create("/api/cards/" + card.getId())).body(CardResponse.from(card));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a card with its available credit and points balance")
    public CardResponse get(@PathVariable Long id) {
        return CardResponse.from(cardService.get(id));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Block or unblock a card", description = "A blocked card has every authorization declined.")
    public CardResponse changeStatus(@PathVariable Long id, @Valid @RequestBody UpdateStatusRequest request) {
        return CardResponse.from(cardService.changeStatus(id, request.status()));
    }
}
