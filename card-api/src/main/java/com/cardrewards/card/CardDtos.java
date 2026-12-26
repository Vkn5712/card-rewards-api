package com.cardrewards.card;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public final class CardDtos {

    private CardDtos() {
    }

    public record CreateCardRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9._-]{1,100}", message = "must be a user id")
            @Schema(description = "User id of the cardholder, who can then see this card", example = "asha")
            String ownerId,

            @NotBlank @Size(max = 100)
            @Schema(example = "Asha Verma")
            String holderName,

            @NotBlank @ValidCardNumber
            @Schema(description = "Only the last 4 digits are stored", example = "378282246310005")
            String cardNumber,

            @NotNull @DecimalMin("1000.00") @DecimalMax("10000000.00") @Digits(integer = 10, fraction = 2)
            @Schema(example = "50000.00")
            BigDecimal creditLimit) {
    }

    public record UpdateStatusRequest(@NotNull CardStatus status) {
    }

    public record CardResponse(
            Long id,
            String ownerId,
            String holderName,
            @Schema(example = "XXXX-XXXX-XXXX-0005") String maskedNumber,
            BigDecimal creditLimit,
            BigDecimal availableCredit,
            CardStatus status,
            long rewardPoints,
            Instant createdAt) {

        public static CardResponse from(Card card) {
            return new CardResponse(
                    card.getId(),
                    card.getOwnerId(),
                    card.getHolderName(),
                    "XXXX-XXXX-XXXX-" + card.getLast4(),
                    card.getCreditLimit(),
                    card.getAvailableCredit(),
                    card.getStatus(),
                    card.getRewardPoints(),
                    card.getCreatedAt());
        }
    }
}
