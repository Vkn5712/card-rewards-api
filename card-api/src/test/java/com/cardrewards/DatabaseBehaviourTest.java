package com.cardrewards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cardrewards.card.Card;
import com.cardrewards.card.CardRepository;
import com.cardrewards.card.CardService;
import com.cardrewards.transaction.CardTransaction;
import com.cardrewards.transaction.CardTransactionRepository;
import com.cardrewards.transaction.MerchantCategory;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Behaviour the application relies on that PostgreSQL and SQL Server do not share by default. Each test would
 * fail on SQL Server with a straight translation of the PostgreSQL schema; see sqlserver/V1__init_schema.sql.
 */
class DatabaseBehaviourTest extends ApiTestSupport {

    @Autowired
    private CardRepository cards;
    @Autowired
    private CardService cardService;
    @Autowired
    private CardTransactionRepository transactions;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void namesInAnyScriptAreKept() throws Exception {
        long card = idOf(call(OPS, post("/api/cards"), cardJson("asha", "आशा वर्मा", "50000.00")));
        authorize(card, "100.00", "சரவண பவன்", "DINING").andExpect(jsonPath("$.merchantName").value("சரவண பவன்"));

        assertThat(cardService.get(card).getHolderName()).isEqualTo("आशा वर्मा");
        readAs(ASHA, "/api/cards/{id}/transactions", card)
                .andExpect(jsonPath("$.content[0].merchantName").value("சரவண பவன்"));
    }

    @Test
    void idempotencyKeysDifferingOnlyInCaseAreDifferentPurchases() throws Exception {
        long card = issueCard("50000.00");
        for (String key : new String[]{"order-a1", "ORDER-A1"}) {
            call(GATEWAY, post("/api/cards/{id}/transactions", card).header("Idempotency-Key", key),
                    purchaseJson("100.00", "Cafe", "DINING")).andExpect(status().isCreated());
        }
        readAs(ASHA, "/api/cards/{id}/transactions", card).andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void userIdsDifferingOnlyInCaseAreDifferentPeople() throws Exception {
        long card = issueCard("50000.00"); // asha's

        readAs(TestTokens.cardholder("ASHA"), "/api/cards/{id}", card).andExpect(status().isNotFound());
    }

    @Test
    void theDatabaseItselfRefusesADuplicateIdempotencyKeyButAllowsMissingOnes() throws Exception {
        long card = issueCard("50000.00");
        transactions.saveAndFlush(purchase(card, null));
        transactions.saveAndFlush(purchase(card, null));
        transactions.saveAndFlush(purchase(card, "order-1"));

        assertThatThrownBy(() -> transactions.saveAndFlush(purchase(card, "order-1")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void timestampsKeepMicroseconds() throws Exception {
        Instant precise = Instant.parse("2026-12-12T23:59:59.123457Z");
        Card saved = cards.save(new Card("asha", "Asha Verma", "0005", new BigDecimal("1000.00"), precise));

        assertThat(cardService.get(saved.getId()).getCreatedAt()).isEqualTo(precise);
    }

    @Test
    void readingACardDoesNotWaitForAPurchaseInProgress() throws Exception {
        long card = issueCard("50000.00");
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> purchase = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                    cards.findByIdForUpdate(card).orElseThrow().debit(new BigDecimal("100.00"));
                    cards.flush();
                    locked.countDown();
                    await(release);
                }));
        await(locked);
        try {
            Card seen = CompletableFuture.supplyAsync(() -> cardService.get(card)).get(5, TimeUnit.SECONDS);
            assertThat(seen.getAvailableCredit()).isEqualByComparingTo("50000.00"); // the last committed value
        } finally {
            release.countDown();
        }
        purchase.get(10, TimeUnit.SECONDS);
        assertThat(cardService.get(card).getAvailableCredit()).isEqualByComparingTo("49900.00");
    }

    private static CardTransaction purchase(long card, String key) {
        return CardTransaction.approved(card, new BigDecimal("10.00"), "Cafe", MerchantCategory.DINING, 0, key, Instant.now());
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(20, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
