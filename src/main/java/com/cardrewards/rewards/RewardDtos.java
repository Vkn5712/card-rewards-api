package com.cardrewards.rewards;

import com.cardrewards.common.PageResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;

public final class RewardDtos {

    private RewardDtos() {
    }

    public record RedeemRequest(
            @Min(RewardService.MIN_REDEMPTION) @Max(1_000_000)
            @Schema(example = "500")
            long points) {
    }

    public record LedgerEntryResponse(
            Long id,
            LedgerEntryType type,
            long points,
            Long transactionId,
            String description,
            Instant createdAt) {

        public static LedgerEntryResponse from(RewardLedgerEntry entry) {
            return new LedgerEntryResponse(entry.getId(), entry.getType(), entry.getPoints(),
                    entry.getTransactionId(), entry.getDescription(), entry.getCreatedAt());
        }
    }

    public record RewardSummary(Long cardId, long balance, PageResponse<LedgerEntryResponse> history) {
    }
}
