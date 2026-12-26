package com.cardrewards.rewards;

import com.cardrewards.rewards.RewardDtos.RedeemRequest;
import com.cardrewards.rewards.RewardDtos.RewardSummary;
import com.cardrewards.security.CardAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cards/{cardId}/rewards")
@Tag(name = "Rewards")
public class RewardController {

    private final RewardService rewardService;
    private final CardAccess access;

    public RewardController(RewardService rewardService, CardAccess access) {
        this.rewardService = rewardService;
        this.access = access;
    }

    @GetMapping
    @Operation(summary = "Points balance and ledger history, newest first")
    public RewardSummary summary(@PathVariable Long cardId,
                                 @RequestParam(defaultValue = "0") @Min(0) int page,
                                 @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        access.requireView(cardId);
        return rewardService.summary(cardId, page, size);
    }

    @PostMapping("/redemptions")
    @Operation(summary = "Redeem points", description = "Only the cardholder can redeem. Minimum 100 points. Returns 422 if the balance is too low.")
    public RewardSummary redeem(@PathVariable Long cardId, @Valid @RequestBody RedeemRequest request) {
        access.requireOwner(cardId);
        return rewardService.redeem(cardId, request.points());
    }
}
