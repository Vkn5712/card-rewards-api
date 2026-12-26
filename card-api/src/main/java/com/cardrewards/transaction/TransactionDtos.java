package com.cardrewards.transaction;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public final class TransactionDtos {

    private TransactionDtos() {
    }

    public record AuthorizeRequest(
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2)
            @Schema(example = "2450.00")
            BigDecimal amount,

            @NotBlank @Size(max = 100)
            @Schema(example = "IndiGo Airlines")
            String merchantName,

            @NotNull
            @Schema(example = "TRAVEL")
            MerchantCategory merchantCategory) {
    }

    public record TransactionResponse(
            Long id,
            Long cardId,
            BigDecimal amount,
            String merchantName,
            MerchantCategory merchantCategory,
            TransactionStatus status,
            DeclineReason declineReason,
            @Schema(description = "Plain-language explanation when declined")
            String declineMessage,
            long pointsEarned,
            Instant createdAt,
            Instant reversedAt) {

        public static TransactionResponse from(CardTransaction txn) {
            DeclineReason reason = txn.getDeclineReason();
            return new TransactionResponse(
                    txn.getId(),
                    txn.getCardId(),
                    txn.getAmount(),
                    txn.getMerchantName(),
                    txn.getMerchantCategory(),
                    txn.getStatus(),
                    reason,
                    reason == null ? null : reason.message(),
                    txn.getPointsEarned(),
                    txn.getCreatedAt(),
                    txn.getReversedAt());
        }
    }
}
