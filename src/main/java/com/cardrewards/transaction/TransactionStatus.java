package com.cardrewards.transaction;

public enum TransactionStatus {
    APPROVED,
    DECLINED,
    /** Was approved, then refunded/voided: credit restored and points clawed back. */
    REVERSED
}
