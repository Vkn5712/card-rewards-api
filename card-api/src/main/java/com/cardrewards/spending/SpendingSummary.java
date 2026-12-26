package com.cardrewards.spending;

import com.cardrewards.transaction.MerchantCategory;
import java.math.BigDecimal;
import java.util.List;

/** What a card spent in one calendar month, largest category first. Reversed and declined purchases are left out. */
public record SpendingSummary(Long cardId, String month, BigDecimal total, long purchases, List<Category> categories) {

    public record Category(MerchantCategory category, BigDecimal total, long purchases) {
    }
}
