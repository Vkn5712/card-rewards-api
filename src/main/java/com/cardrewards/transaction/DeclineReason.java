package com.cardrewards.transaction;

/** Why an authorization was declined, with a message a cardholder or support agent can read as-is. */
public enum DeclineReason {
    CARD_BLOCKED("This card is blocked. Unblock it or use another card."),
    INSUFFICIENT_CREDIT("The amount is more than the card's available credit."),
    VELOCITY_LIMIT("Too many transactions in a short time. Try again in a few minutes."),
    UNUSUAL_AMOUNT("The amount is unusually high for this card and needs verification.");

    private final String message;

    DeclineReason(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
