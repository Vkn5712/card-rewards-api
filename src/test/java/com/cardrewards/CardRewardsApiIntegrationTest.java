package com.cardrewards;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * End-to-end through HTTP, Spring, JPA and a real PostgreSQL (Testcontainers).
 * Each test issues its own card, so tests never share state.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardRewardsApiIntegrationTest {

    private static final String AMEX_TEST_NUMBER = "378282246310005";

    @Autowired
    private MockMvc mvc;

    // ---- cards ---------------------------------------------------------------------------------

    @Test
    void issuedCardIsMaskedAndStartsWithFullCredit() throws Exception {
        mvc.perform(post("/api/cards").contentType(MediaType.APPLICATION_JSON).content("""
                        {"holderName": "Asha Verma", "cardNumber": "3782 822463 10005", "creditLimit": 50000.00}"""))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.maskedNumber").value("XXXX-XXXX-XXXX-0005"))
                .andExpect(jsonPath("$.availableCredit").value(50000.00))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.rewardPoints").value(0))
                .andExpect(jsonPath("$.cardNumber").doesNotExist());
    }

    @Test
    void invalidCardRequestReturnsFieldErrors() throws Exception {
        mvc.perform(post("/api/cards").contentType(MediaType.APPLICATION_JSON).content("""
                        {"holderName": "", "cardNumber": "378282246310006", "creditLimit": 10}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors.cardNumber").value("must be a valid 15 or 16 digit card number"))
                .andExpect(jsonPath("$.errors.holderName").exists())
                .andExpect(jsonPath("$.errors.creditLimit").exists());
    }

    @Test
    void unknownCardReturns404ProblemDetail() throws Exception {
        mvc.perform(get("/api/cards/999999"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.detail").value("Card 999999 was not found"));
    }

    // ---- authorization -------------------------------------------------------------------------

    @Test
    void approvedPurchaseDebitsCreditAndEarnsCategoryPoints() throws Exception {
        long cardId = issueCard("50000.00");

        authorize(cardId, "2450.00", "IndiGo Airlines", "TRAVEL")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.pointsEarned").value(72)); // 24 hundreds x 3 (travel)

        mvc.perform(get("/api/cards/{id}", cardId))
                .andExpect(jsonPath("$.availableCredit").value(47550.00))
                .andExpect(jsonPath("$.rewardPoints").value(72));
    }

    @Test
    void purchaseAboveAvailableCreditIsDeclinedAndChargesNothing() throws Exception {
        long cardId = issueCard("5000.00");

        authorize(cardId, "5000.01", "Croma", "SHOPPING")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.declineReason").value("INSUFFICIENT_CREDIT"))
                .andExpect(jsonPath("$.declineMessage").value("The amount is more than the card's available credit."))
                .andExpect(jsonPath("$.pointsEarned").value(0));

        mvc.perform(get("/api/cards/{id}", cardId)).andExpect(jsonPath("$.availableCredit").value(5000.00));
    }

    @Test
    void blockedCardIsDeclinedUntilUnblocked() throws Exception {
        long cardId = issueCard("50000.00");
        setStatus(cardId, "BLOCKED");

        authorize(cardId, "100.00", "Cafe", "DINING")
                .andExpect(jsonPath("$.declineReason").value("CARD_BLOCKED"));

        setStatus(cardId, "ACTIVE");
        authorize(cardId, "100.00", "Cafe", "DINING")
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void sixthAttemptInsideTenMinutesHitsTheVelocityLimit() throws Exception {
        long cardId = issueCard("50000.00");
        for (int i = 0; i < 5; i++) {
            authorize(cardId, "10.00", "Metro Card Top-up", "OTHER")
                    .andExpect(jsonPath("$.status").value("APPROVED"));
        }

        authorize(cardId, "10.00", "Metro Card Top-up", "OTHER")
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.declineReason").value("VELOCITY_LIMIT"));
    }

    @Test
    void largePurchaseOnANewCardIsFlaggedAsUnusual() throws Exception {
        long cardId = issueCard("500000.00");

        authorize(cardId, "250000.00", "Jewellery Store", "SHOPPING")
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.declineReason").value("UNUSUAL_AMOUNT"));
    }

    // ---- idempotency ---------------------------------------------------------------------------

    @Test
    void retryWithTheSameIdempotencyKeyDoesNotChargeTwice() throws Exception {
        long cardId = issueCard("50000.00");
        String body = purchaseJson("1500.00", "Swiggy", "DINING");

        String first = mvc.perform(post("/api/cards/{id}/transactions", cardId)
                        .header("Idempotency-Key", "order-42").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        int firstId = JsonPath.read(first, "$.id");

        mvc.perform(post("/api/cards/{id}/transactions", cardId)
                        .header("Idempotency-Key", "order-42").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(firstId));

        mvc.perform(get("/api/cards/{id}", cardId))
                .andExpect(jsonPath("$.availableCredit").value(48500.00)); // charged once
    }

    @Test
    void reusingAnIdempotencyKeyForADifferentPurchaseIsRejected() throws Exception {
        long cardId = issueCard("50000.00");
        mvc.perform(post("/api/cards/{id}/transactions", cardId).header("Idempotency-Key", "order-7")
                        .contentType(MediaType.APPLICATION_JSON).content(purchaseJson("100.00", "Cafe", "DINING")))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/cards/{id}/transactions", cardId).header("Idempotency-Key", "order-7")
                        .contentType(MediaType.APPLICATION_JSON).content(purchaseJson("999.00", "Cafe", "DINING")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    // ---- history -------------------------------------------------------------------------------

    @Test
    void historyIsNewestFirstAndFiltersByStatus() throws Exception {
        long cardId = issueCard("3000.00");
        authorize(cardId, "1000.00", "Store A", "SHOPPING");
        authorize(cardId, "1500.00", "Store B", "SHOPPING");
        authorize(cardId, "2000.00", "Store C", "SHOPPING"); // declined: only 500 left

        mvc.perform(get("/api/cards/{id}/transactions", cardId))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].merchantName").value("Store C"));

        mvc.perform(get("/api/cards/{id}/transactions", cardId).param("status", "APPROVED").param("size", "1"))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[*].status", everyItem(is("APPROVED"))));
    }

    @Test
    void historyRejectsAPageSizeOver100() throws Exception {
        long cardId = issueCard("3000.00");

        mvc.perform(get("/api/cards/{id}/transactions", cardId).param("size", "500"))
                .andExpect(status().isBadRequest());
    }

    // ---- reversal ------------------------------------------------------------------------------

    @Test
    void reversalRestoresCreditAndClawsBackPoints() throws Exception {
        long cardId = issueCard("50000.00");
        long txnId = idOf(authorize(cardId, "10000.00", "Taj Hotels", "TRAVEL")); // 300 points

        mvc.perform(post("/api/transactions/{id}/reversal", txnId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVERSED"))
                .andExpect(jsonPath("$.reversedAt").exists());

        mvc.perform(get("/api/cards/{id}", cardId))
                .andExpect(jsonPath("$.availableCredit").value(50000.00))
                .andExpect(jsonPath("$.rewardPoints").value(0));

        mvc.perform(post("/api/transactions/{id}/reversal", txnId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_REVERSIBLE"));
    }

    // ---- rewards -------------------------------------------------------------------------------

    @Test
    void redeemingPointsUpdatesBalanceAndLedger() throws Exception {
        long cardId = issueCard("50000.00");
        authorize(cardId, "10000.00", "MakeMyTrip", "TRAVEL"); // 300 points

        mvc.perform(post("/api/cards/{id}/rewards/redemptions", cardId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"points\": 200}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(100))
                .andExpect(jsonPath("$.history.content[0].type").value("REDEEM"))
                .andExpect(jsonPath("$.history.content[0].points").value(-200))
                .andExpect(jsonPath("$.history.content[1].type").value("EARN"))
                .andExpect(jsonPath("$.history.content[1].points").value(300));

        mvc.perform(post("/api/cards/{id}/rewards/redemptions", cardId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"points\": 500}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_POINTS"));
    }

    @Test
    void redemptionBelowTheMinimumIsAValidationError() throws Exception {
        long cardId = issueCard("50000.00");

        mvc.perform(post("/api/cards/{id}/rewards/redemptions", cardId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"points\": 50}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.points").exists());
    }

    // ---- helpers -------------------------------------------------------------------------------

    private long issueCard(String creditLimit) throws Exception {
        String json = mvc.perform(post("/api/cards").contentType(MediaType.APPLICATION_JSON).content("""
                        {"holderName": "Test Holder", "cardNumber": "%s", "creditLimit": %s}"""
                        .formatted(AMEX_TEST_NUMBER, creditLimit)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private void setStatus(long cardId, String status) throws Exception {
        mvc.perform(patch("/api/cards/{id}/status", cardId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"%s\"}".formatted(status)))
                .andExpect(status().isOk());
    }

    private ResultActions authorize(long cardId, String amount, String merchant, String category) throws Exception {
        return mvc.perform(post("/api/cards/{id}/transactions", cardId)
                .contentType(MediaType.APPLICATION_JSON).content(purchaseJson(amount, merchant, category)));
    }

    private static String purchaseJson(String amount, String merchant, String category) {
        return """
                {"amount": %s, "merchantName": "%s", "merchantCategory": "%s"}""".formatted(amount, merchant, category);
    }

    private static long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }
}
