package com.cardrewards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cardrewards.card.CardService;
import com.cardrewards.spending.SpendingCalculator;
import com.cardrewards.spending.SpendingSummary;
import com.cardrewards.transaction.CardTransaction;
import com.cardrewards.transaction.CardTransactionRepository;
import com.cardrewards.transaction.MerchantCategory;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class SpendingSummaryTest extends ApiTestSupport {

    private static final YearMonth NOVEMBER = YearMonth.of(2026, 11);

    @Autowired
    private SpendingCalculator calculator;
    @Autowired
    private CardService cards;
    @Autowired
    private CardTransactionRepository transactions;
    @Autowired
    private StringRedisTemplate redis;

    @Test
    void addsUpApprovedPurchasesByCategoryLargestFirst() throws Exception {
        long card = issueCard("5000.00");
        authorize(card, "1200.50", "Swiggy", "DINING");
        authorize(card, "300.25", "Chai Point", "DINING");
        authorize(card, "2000.00", "IndiGo", "TRAVEL");
        authorize(card, "4000.00", "Croma", "SHOPPING"); // declined: not enough credit left

        readAs(ASHA, "/api/cards/{id}/spending", card)
                .andExpect(jsonPath("$.total").value(3500.75))
                .andExpect(jsonPath("$.purchases").value(3))
                .andExpect(jsonPath("$.categories.length()").value(2))
                .andExpect(jsonPath("$.categories[0].category").value("TRAVEL"))
                .andExpect(jsonPath("$.categories[1].total").value(1500.75))
                .andExpect(jsonPath("$.categories[1].purchases").value(2));
    }

    @Test
    void aPurchaseOrReversalShowsUpOnTheVeryNextRead() throws Exception {
        long card = issueCard("50000.00");
        authorize(card, "1000.00", "Croma", "SHOPPING");
        readAs(ASHA, "/api/cards/{id}/spending", card).andExpect(jsonPath("$.total").value(1000.00));

        long txn = idOf(authorize(card, "500.00", "Croma", "SHOPPING"));
        readAs(ASHA, "/api/cards/{id}/spending", card).andExpect(jsonPath("$.total").value(1500.00));

        call(GATEWAY, post("/api/transactions/{id}/reversal", txn), null).andExpect(status().isOk());
        readAs(ASHA, "/api/cards/{id}/spending", card).andExpect(jsonPath("$.total").value(1000.00));
    }

    @Test
    void theSecondReadComesFromRedis() throws Exception {
        long card = issueCard("50000.00");
        transactions.save(purchase(card, "700.00", "2026-11-10T10:00:00Z"));
        long version = cards.get(card).getVersion();
        SpendingSummary first = calculator.summarize(card, version, NOVEMBER);
        assertThat(redis.keys("spending::" + card + ":*")).containsExactly("spending::" + card + ":v" + version + ":2026-11");

        // Written behind the application's back, without touching the card, so only a cached answer can miss it.
        transactions.save(purchase(card, "300.00", "2026-11-11T10:00:00Z"));

        assertThat(calculator.summarize(card, version, NOVEMBER)).isEqualTo(first);
        assertThat(first.total()).isEqualByComparingTo("700.00");
    }

    /** The case that breaks "evict after commit": a reader starts, a purchase commits, then the reader stores its result. */
    @Test
    void aSlowReaderCannotPutAnOldTotalBack() throws Exception {
        long card = issueCard("50000.00");
        authorize(card, "1000.00", "Croma", "SHOPPING");
        YearMonth thisMonth = YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        long versionSeenBySlowReader = cards.get(card).getVersion();

        authorize(card, "500.00", "Croma", "SHOPPING");
        redis.opsForValue().set("spending::" + card + ":v" + versionSeenBySlowReader + ":" + thisMonth, """
                {"cardId": %d, "month": "%s", "total": 1000.00, "purchases": 1, "categories": []}"""
                .formatted(card, thisMonth));

        readAs(ASHA, "/api/cards/{id}/spending", card).andExpect(jsonPath("$.total").value(1500.00));
    }

    @Test
    void aMonthStartsAtMidnightInIndiaNotInUtc() throws Exception {
        long card = issueCard("50000.00");
        transactions.save(purchase(card, "1.00", "2026-10-31T18:29:59Z"));   // 31 Oct 23:59:59 in India
        transactions.save(purchase(card, "10.00", "2026-10-31T18:30:00Z"));  // 1 Nov 00:00:00
        transactions.save(purchase(card, "100.00", "2026-11-30T18:29:59Z")); // 30 Nov 23:59:59
        transactions.save(purchase(card, "1000.00", "2026-11-30T18:30:00Z")); // 1 Dec 00:00:00

        readAs(ASHA, "/api/cards/{id}/spending?month=2026-11", card).andExpect(jsonPath("$.total").value(110.00));
    }

    @Test
    void aMalformedMonthIsABadRequest() throws Exception {
        long card = issueCard("50000.00");

        readAs(ASHA, "/api/cards/{id}/spending?month=November", card).andExpect(status().isBadRequest());
    }

    private static CardTransaction purchase(long card, String amount, String at) {
        return CardTransaction.approved(card, new BigDecimal(amount), "Store", MerchantCategory.SHOPPING, 0, null, Instant.parse(at));
    }
}
