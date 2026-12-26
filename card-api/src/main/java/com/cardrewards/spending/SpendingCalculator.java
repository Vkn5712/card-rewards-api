package com.cardrewards.spending;

import com.cardrewards.spending.SpendingSummary.Category;
import com.cardrewards.transaction.CardTransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/**
 * Adds up a month of purchases, and keeps the answer in Redis under a key that contains the card's version.
 *
 * <p>Every approved purchase and reversal raises the version, so the next read looks under a new key and
 * misses. Nothing has to be evicted, which removes the usual race: with "evict after commit", a slow reader
 * can put the old total back just after the eviction, and it stays wrong until it expires. Here the slow
 * reader writes to a key nobody will ask for again.
 */
@Component
public class SpendingCalculator {

    static final String CACHE = "spending";

    private final CardTransactionRepository transactions;
    private final SpendingProperties properties;

    public SpendingCalculator(CardTransactionRepository transactions, SpendingProperties properties) {
        this.transactions = transactions;
        this.properties = properties;
    }

    @Cacheable(cacheNames = CACHE, key = "#cardId + ':v' + #cardVersion + ':' + #month")
    public SpendingSummary summarize(Long cardId, long cardVersion, YearMonth month) {
        Instant from = month.atDay(1).atStartOfDay(properties.zone()).toInstant();
        Instant to = month.plusMonths(1).atDay(1).atStartOfDay(properties.zone()).toInstant();
        List<Category> categories = transactions.sumApprovedByCategory(cardId, from, to).stream()
                .map(row -> new Category(row.getCategory(), row.getTotal(), row.getPurchases()))
                .sorted(Comparator.comparing(Category::total).reversed().thenComparing(Category::category))
                .toList();
        return new SpendingSummary(cardId, month.toString(),
                categories.stream().map(Category::total).reduce(BigDecimal.ZERO, BigDecimal::add),
                categories.stream().mapToLong(Category::purchases).sum(),
                categories);
    }
}
