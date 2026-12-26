package com.cardrewards;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;

/** Who may do what. The card in every test belongs to Asha. */
class SecurityRulesTest extends ApiTestSupport {

    /** One row per endpoint, one column per caller. */
    @ParameterizedTest(name = "{0} {1}: nobody {3}, owner {4}, other cardholder {5}, staff {6}, gateway {7}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            # method | path                         | body         | none | owner | other | staff | gateway
            GET      | /api/cards                   |              | 401  | 200   | 200   | 200   | 403
            POST     | /api/cards                   | CARD         | 401  | 403   | 403   | 201   | 403
            GET      | /api/cards/{card}            |              | 401  | 200   | 404   | 200   | 403
            PATCH    | /api/cards/{card}/status     | BLOCK        | 401  | 200   | 404   | 200   | 403
            PATCH    | /api/cards/{card}/status     | UNBLOCK      | 401  | 403   | 404   | 200   | 403
            GET      | /api/cards/{card}/transactions |            | 401  | 200   | 404   | 200   | 403
            POST     | /api/cards/{card}/transactions | PURCHASE   | 401  | 403   | 403   | 403   | 201
            GET      | /api/transactions/{txn}      |              | 401  | 200   | 404   | 200   | 403
            POST     | /api/transactions/{txn}/reversal |          | 401  | 403   | 403   | 200   | 200
            GET      | /api/cards/{card}/rewards    |              | 401  | 200   | 404   | 200   | 403
            POST     | /api/cards/{card}/rewards/redemptions | REDEEM | 401 | 200 | 404   | 404   | 403
            GET      | /api/cards/{card}/spending   |              | 401  | 200   | 404   | 200   | 403
            GET      | /actuator/health             |              | 200  | 200   | 200   | 200   | 200
            GET      | /api/not-an-endpoint         |              | 401  | 404   | 404   | 404   | 403
            DELETE   | /api/cards/{card}            |              | 401  | 403   | 403   | 403   | 403
            """)
    void everyEndpointForEveryCaller(String method, String path, String body, int nobody, int owner, int other,
                                     int staff, int gateway) throws Exception {
        String[] tokens = {null, ASHA, ROHAN, OPS, GATEWAY};
        int[] expected = {nobody, owner, other, staff, gateway};
        for (int i = 0; i < tokens.length; i++) {
            long card = issueCard("50000.00"); // fresh each time, so one caller's change cannot affect the next
            long txn = idOf(authorize(card, "10000.00", "MakeMyTrip", "TRAVEL"));
            String url = path.replace("{card}", "" + card).replace("{txn}", "" + txn);

            call(tokens[i], request(HttpMethod.valueOf(method), url), bodyFor(body))
                    .andExpect(status().is(expected[i]));
        }
    }

    private static String bodyFor(String name) {
        return switch (name) {
            case null -> null;
            case "CARD" -> cardJson("asha", "Asha Verma", "50000.00");
            case "BLOCK" -> "{\"status\": \"BLOCKED\"}";
            case "UNBLOCK" -> "{\"status\": \"ACTIVE\"}";
            case "PURCHASE" -> purchaseJson("100.00", "Cafe", "DINING");
            case "REDEEM" -> "{\"points\": 100}";
            default -> throw new IllegalArgumentException(name);
        };
    }

    @Test
    void someoneElsesCardLooksExactlyLikeACardThatDoesNotExist() throws Exception {
        long card = issueCard("50000.00");

        readAs(ROHAN, "/api/cards/{id}", card).andExpect(status().isNotFound())
                .andExpect(content().json("""
                        {"title": "Not found", "status": 404, "detail": "Card %d was not found"}""".formatted(card)));
        readAs(ROHAN, "/api/cards/{id}", 987654321).andExpect(status().isNotFound())
                .andExpect(content().json("""
                        {"title": "Not found", "status": 404, "detail": "Card 987654321 was not found"}"""));
    }

    @Test
    void listShowsCardholdersOnlyTheirOwnCards() throws Exception {
        issueCard("50000.00");
        call(OPS, post("/api/cards"), cardJson("rohan", "Rohan Iyer", "20000.00")).andExpect(status().isCreated());

        readAs(ASHA, "/api/cards").andExpect(jsonPath("$.content[*].ownerId", everyItem(is("asha"))));
        readAs(ROHAN, "/api/cards").andExpect(jsonPath("$.content[*].ownerId", everyItem(is("rohan"))));
        readAs(OPS, "/api/cards").andExpect(jsonPath("$.content[0].ownerId").value("rohan"))
                .andExpect(jsonPath("$.content[1].ownerId").value("asha"));
    }

    @Test
    void anOwnerCanBlockACardButNotUnblockIt() throws Exception {
        long card = issueCard("50000.00");
        call(ASHA, patch("/api/cards/{id}/status", card), "{\"status\": \"BLOCKED\"}").andExpect(status().isOk());

        call(ASHA, patch("/api/cards/{id}/status", card), "{\"status\": \"ACTIVE\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("UNBLOCK_NOT_ALLOWED"));
        readAs(ASHA, "/api/cards/{id}", card).andExpect(jsonPath("$.status").value("BLOCKED"));
    }

    @Test
    void theStaffRoleIsNotEnoughWithoutTheScope() throws Exception {
        String readOnlyApp = TestTokens.user("priya", "CARD_OPS", claims -> claims.claim("scope", List.of("cards:read")));

        call(readOnlyApp, post("/api/cards"), cardJson("asha", "Asha Verma", "50000.00")).andExpect(status().isForbidden());
    }

    @Test
    void errorsFromTheSecurityFiltersAreProblemJsonToo() throws Exception {
        mvc.perform(get("/api/cards")).andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", startsWith("Bearer")))
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("A valid access token is required"));
        readAs(GATEWAY, "/api/cards").andExpect(status().isForbidden())
                .andExpect(content().contentType("application/problem+json"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("tokensThatMustBeRefused")
    void invalidTokensAreRefused(String why, String token) throws Exception {
        readAs(token, "/api/cards").andExpect(status().isUnauthorized());
    }

    static List<Object[]> tokensThatMustBeRefused() {
        Date anHourAgo = Date.from(Instant.now().minusSeconds(3600));
        String valid = ASHA;
        String[] parts = valid.split("\\.");
        String[] staffParts = OPS.split("\\.");
        return List.of(
                new Object[]{"expired", TestTokens.user("asha", "CARDHOLDER", c -> c.expirationTime(anHourAgo))},
                new Object[]{"from another issuer", TestTokens.user("asha", "CARDHOLDER", c -> c.issuer("http://evil.test"))},
                new Object[]{"meant for another service", TestTokens.user("asha", "CARDHOLDER", c -> c.audience("loans-api"))},
                new Object[]{"an ID token, whose audience is the portal", TestTokens.user("asha", "CARDHOLDER", c -> c.audience("portal"))},
                new Object[]{"signed with another key", TestTokens.signedByAStranger("asha")},
                new Object[]{"payload swapped for a staff member's", parts[0] + "." + staffParts[1] + "." + parts[2]},
                new Object[]{"unsigned (alg none)", new PlainJWT(new JWTClaimsSet.Builder().issuer(TestTokens.ISSUER)
                        .audience("card-api").subject("asha").claim("scope", "cards:read").build()).serialize()},
                new Object[]{"not a JWT", "hello"});
    }
}
