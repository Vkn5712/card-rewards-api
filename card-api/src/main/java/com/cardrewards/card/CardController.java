package com.cardrewards.card;

import com.cardrewards.card.CardDtos.CardResponse;
import com.cardrewards.card.CardDtos.CreateCardRequest;
import com.cardrewards.card.CardDtos.UpdateStatusRequest;
import com.cardrewards.common.BusinessRuleException;
import com.cardrewards.common.PageResponse;
import com.cardrewards.security.CardAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cards")
@Tag(name = "Cards")
public class CardController {

    private final CardService cardService;
    private final CardAccess access;

    public CardController(CardService cardService, CardAccess access) {
        this.cardService = cardService;
        this.access = access;
    }

    @PostMapping
    @Operation(summary = "Issue a card", description = "Card operations staff only. Validates the card number with the Luhn check and stores only its last 4 digits.")
    public ResponseEntity<CardResponse> create(@Valid @RequestBody CreateCardRequest request) {
        Card card = cardService.create(request);
        return ResponseEntity.created(URI.create("/api/cards/" + card.getId())).body(CardResponse.from(card));
    }

    @GetMapping
    @Operation(summary = "List cards, newest first", description = "Cardholders get their own cards; card operations staff get all of them.")
    public PageResponse<CardResponse> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return cardService.list(access.isCardOps() ? null : access.userId(), page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a card with its available credit and points balance")
    public CardResponse get(@PathVariable Long id) {
        access.requireView(id);
        return CardResponse.from(cardService.get(id));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Block or unblock a card", description = """
            A blocked card has every authorization declined. Cardholders can block their own card at any time; \
            only card operations staff can unblock one, because whoever stole the card may also have the password.""")
    public CardResponse changeStatus(@PathVariable Long id, @Valid @RequestBody UpdateStatusRequest request) {
        access.requireView(id);
        if (request.status() == CardStatus.ACTIVE && !access.isCardOps()) {
            throw new BusinessRuleException("UNBLOCK_NOT_ALLOWED",
                    "Only card operations can unblock a card. Please call customer care.", HttpStatus.FORBIDDEN);
        }
        return CardResponse.from(cardService.changeStatus(id, request.status()));
    }
}
