package com.cardrewards.spending;

import com.cardrewards.card.CardService;
import com.cardrewards.security.CardAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Clock;
import java.time.YearMonth;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Spending")
public class SpendingController {

    private final SpendingCalculator calculator;
    private final CardService cardService;
    private final CardAccess access;
    private final SpendingProperties properties;
    private final Clock clock;

    public SpendingController(SpendingCalculator calculator, CardService cardService, CardAccess access,
                              SpendingProperties properties, Clock clock) {
        this.calculator = calculator;
        this.cardService = cardService;
        this.access = access;
        this.properties = properties;
        this.clock = clock;
    }

    @GetMapping("/api/cards/{cardId}/spending")
    @Operation(summary = "One month's approved spending by category", description = "Month as yyyy-MM; this month when left out.")
    public SpendingSummary summary(@PathVariable Long cardId, @RequestParam(required = false) YearMonth month) {
        access.requireView(cardId);
        // The version is read before the purchases are added up, never after. See SpendingCalculator.
        long version = cardService.get(cardId).getVersion();
        return calculator.summarize(cardId, version,
                month != null ? month : YearMonth.now(clock.withZone(properties.zone())));
    }
}
