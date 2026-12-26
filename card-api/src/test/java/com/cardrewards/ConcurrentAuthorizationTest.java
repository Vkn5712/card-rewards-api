package com.cardrewards;

import static org.assertj.core.api.Assertions.assertThat;

import com.cardrewards.card.Card;
import com.cardrewards.card.CardDtos.CreateCardRequest;
import com.cardrewards.card.CardService;
import com.cardrewards.transaction.AuthorizationService;
import com.cardrewards.transaction.MerchantCategory;
import com.cardrewards.transaction.TransactionDtos.AuthorizeRequest;
import com.cardrewards.transaction.TransactionStatus;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Ten purchases of Rs 1,000 hit a card with a Rs 3,000 limit at the same moment.
 * Without the row lock, several threads could read "3,000 available" together and all approve.
 * With it, exactly three are approved and available credit ends at exactly zero.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ConcurrentAuthorizationTest {

    private static final int THREADS = 10;

    @Autowired
    private CardService cardService;

    @Autowired
    private AuthorizationService authorizationService;

    @Test
    void parallelPurchasesNeverOverspendTheCreditLimit() throws Exception {
        Card card = cardService.create(
                new CreateCardRequest("asha", "Race Test", "378282246310005", new BigDecimal("3000.00")));
        AuthorizeRequest purchase = new AuthorizeRequest(new BigDecimal("1000.00"), "Flash Sale", MerchantCategory.SHOPPING);

        CountDownLatch startTogether = new CountDownLatch(1);
        List<Future<TransactionStatus>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(THREADS)) {
            for (int i = 0; i < THREADS; i++) {
                results.add(pool.submit(() -> {
                    startTogether.await();
                    return authorizationService.authorize(card.getId(), purchase, null).transaction().getStatus();
                }));
            }
            startTogether.countDown();
        }

        long approved = 0;
        for (Future<TransactionStatus> result : results) {
            if (result.get() == TransactionStatus.APPROVED) {
                approved++;
            }
        }
        assertThat(approved).isEqualTo(3);
        assertThat(cardService.get(card.getId()).getAvailableCredit()).isEqualByComparingTo("0.00");
    }
}
