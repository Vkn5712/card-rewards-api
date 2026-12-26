package com.cardrewards.card;

public enum CardStatus {
    ACTIVE,
    /** Lost, stolen or frozen by the cardholder. Every authorization is declined. */
    BLOCKED
}
