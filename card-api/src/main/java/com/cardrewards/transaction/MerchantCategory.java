package com.cardrewards.transaction;

/** Merchant category, which decides the rewards multiplier. */
public enum MerchantCategory {
    TRAVEL(3),
    DINING(2),
    GROCERY(2),
    FUEL(1),
    SHOPPING(1),
    OTHER(1);

    private final int pointsMultiplier;

    MerchantCategory(int pointsMultiplier) {
        this.pointsMultiplier = pointsMultiplier;
    }

    public int pointsMultiplier() {
        return pointsMultiplier;
    }
}
