package com.cardrewards.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Page;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Stops and restarts parts of the stack. Named to run after {@link PortalTest}, which needs all of it up. */
class ZFailureTest extends BrowserTest {

    @Test
    void aPortalRestartDoesNotLogAnyoneOut() throws Exception {
        long card = issueCard(loginAs("priya"), "asha", "Asha Verma", "50000");
        Page asha = loginAs("asha");

        Stack.compose("restart", "portal");
        Stack.compose("up", "-d", "--wait", "--no-recreate", "portal");

        openCard(asha, card); // the session, tokens included, came back out of Redis
        assertThat(asha.locator("#available")).hasText("₹50,000.00");
    }

    @Test
    void purchasesGoThroughWhileRedisIsDown() throws Exception {
        long card = issueCard(loginAs("priya"), "asha", "Asha Verma", "50000");
        String gateway = Stack.gatewayToken();
        Stack.compose("stop", "redis");
        try {
            Instant start = Instant.now();
            for (int i = 0; i < 5; i++) {
                assertThat(Stack.buy(gateway, card, "100.00", "Cafe", "DINING").body()).contains("APPROVED");
            }
            assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(5));
        } finally {
            Stack.compose("up", "-d", "--wait", "--no-recreate", "redis");
        }
        openCard(loginAs("asha"), card); // and the portal recovers by itself
    }

    /** No signing key is configured here, so a restart changes it. The API has to fetch the new one by itself. */
    @Test
    void theApiPicksUpANewSigningKey() throws Exception {
        long card = issueCard(loginAs("priya"), "asha", "Asha Verma", "50000");
        Stack.compose("restart", "auth-server");
        Stack.compose("up", "-d", "--wait", "--no-recreate", "auth-server");

        assertThat(Stack.buy(Stack.gatewayToken(), card, "100.00", "Cafe", "DINING").statusCode()).isEqualTo(201);
    }
}
