package com.cardrewards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;

/** Redis stops while the service is running. Purchases and correct totals must not depend on it. */
@TestPropertySource(properties = "test.name=redis-down") // its own context, because it breaks it
@DirtiesContext
class RedisDownTest extends ApiTestSupport {

    @Autowired
    private GenericContainer<?> redis;

    @Test
    void theApiKeepsWorkingWithoutRedis() throws Exception {
        long card = issueCard("50000.00");
        authorize(card, "1000.00", "Croma", "SHOPPING").andExpect(jsonPath("$.status").value("APPROVED"));
        readAs(ASHA, "/api/cards/{id}/spending", card).andExpect(jsonPath("$.total").value(1000.00));

        redis.stop();
        Instant stopped = Instant.now();

        authorize(card, "500.00", "Croma", "SHOPPING").andExpect(jsonPath("$.status").value("APPROVED"));
        readAs(ASHA, "/api/cards/{id}/spending", card).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1500.00));
        readAs(ASHA, "/actuator/health").andExpect(status().isOk());

        // Each request fails fast instead of waiting out a timeout for every Redis command.
        assertThat(Duration.between(stopped, Instant.now())).isLessThan(Duration.ofSeconds(4));
    }
}
