package com.cardrewards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** Ten requests at once per person, then one more every four seconds. The payment gateway's limit stays high. */
@TestPropertySource(properties = {"rate-limit.user.capacity=10", "rate-limit.user.refill-per-second=0.25"})
class RateLimitTest extends ApiTestSupport {

    @Test
    void simultaneousRequestsGetExactlyTheCapacityAndNoMore() throws Exception {
        String token = TestTokens.cardholder("burst-user");
        List<Future<Integer>> responses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < 25; i++) {
                responses.add(pool.submit(() -> readAs(token, "/api/cards").andReturn().getResponse().getStatus()));
            }
        }
        long ok = 0;
        long limited = 0;
        for (Future<Integer> response : responses) {
            switch (response.get()) {
                case 200 -> ok++;
                case 429 -> limited++;
                default -> throw new AssertionError("Unexpected status " + response.get());
            }
        }
        assertThat(ok).isBetween(10L, 11L); // 11 if the burst took long enough for one more to be earned
        assertThat(ok + limited).isEqualTo(25);
    }

    @Test
    void aLimitedCallerIsToldWhenToComeBackAndThenGetsIn() throws Exception {
        String token = TestTokens.cardholder("patient-user");
        for (int i = 0; i < 10; i++) {
            readAs(token, "/api/cards").andExpect(status().isOk());
        }
        int wait = Integer.parseInt(readAs(token, "/api/cards").andExpect(status().isTooManyRequests())
                .andExpect(content().contentType("application/problem+json"))
                .andReturn().getResponse().getHeader("Retry-After"));
        assertThat(wait).isBetween(1, 4);

        readAs(TestTokens.cardholder("someone-else"), "/api/cards").andExpect(status().isOk());

        Thread.sleep(wait * 1000L);
        readAs(token, "/api/cards").andExpect(status().isOk());
    }
}
