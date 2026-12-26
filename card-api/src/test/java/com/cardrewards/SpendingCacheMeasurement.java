package com.cardrewards;

import com.cardrewards.spending.SpendingCalculator;
import com.cardrewards.transaction.CardTransactionRepository;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Is the Redis cache worth having? Compares adding a month up in the database with reading the answer from
 * Redis, for cards of different sizes. Not a test, so it only runs when named:
 * {@code ./mvnw -pl card-api test -Dtest=SpendingCacheMeasurement}
 */
class SpendingCacheMeasurement extends ApiTestSupport {

    private static final YearMonth MONTH = YearMonth.of(2026, 11);
    private static final Instant FROM = Instant.parse("2026-10-31T18:30:00Z");
    private static final Instant TO = Instant.parse("2026-11-30T18:30:00Z");
    private static final int READS = 500;
    private static final String[] CATEGORIES = {"TRAVEL", "DINING", "GROCERY", "FUEL", "SHOPPING", "OTHER"};

    @Autowired
    private CardTransactionRepository transactions;
    @Autowired
    private SpendingCalculator calculator;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void compare() throws Exception {
        int[] sizes = {100, 2_000, 20_000};
        long[] cards = new long[sizes.length];
        for (int i = 0; i < sizes.length; i++) {
            cards[i] = issueCard("50000.00");
            seed(cards[i], sizes[i]);
        }
        StringBuilder report = new StringBuilder("\nCACHE purchases in month | database p50 / p95 ms | Redis p50 / p95 ms\n");
        for (int round = 0; round < 2; round++) { // the first round only warms up the JVM and the databases
            for (int i = 0; i < sizes.length; i++) {
                long card = cards[i];
                calculator.summarize(card, 0, MONTH);
                String database = time(() -> transactions.sumApprovedByCategory(card, FROM, TO));
                String redis = time(() -> calculator.summarize(card, 0, MONTH));
                if (round == 1) {
                    report.append("CACHE %,6d | %s | %s%n".formatted(sizes[i], database, redis));
                }
            }
        }
        System.out.println(report);
    }

    private static String time(Runnable read) {
        double[] millis = new double[READS];
        for (int i = 0; i < READS; i++) {
            long start = System.nanoTime();
            read.run();
            millis[i] = (System.nanoTime() - start) / 1e6;
        }
        Arrays.sort(millis);
        return "%.2f / %.2f".formatted(millis[READS / 2], millis[READS * 95 / 100]);
    }

    private void seed(long card, int count) {
        long step = (TO.toEpochMilli() - FROM.toEpochMilli()) / count;
        List<Object[]> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            rows.add(new Object[]{card, new BigDecimal(10 + i % 990), "Store " + i % 50, CATEGORIES[i % CATEGORIES.length],
                    Timestamp.from(FROM.plusMillis(i * step))});
        }
        jdbc.batchUpdate("""
                INSERT INTO card_transactions (card_id, amount, merchant_name, merchant_category, status, points_earned, created_at)
                VALUES (?, ?, ?, ?, 'APPROVED', 0, ?)""", rows);
    }
}
