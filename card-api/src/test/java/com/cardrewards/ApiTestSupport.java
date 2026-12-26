package com.cardrewards;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Calls the API as one of its real callers, through HTTP, Spring Security, JPA and a real database. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
abstract class ApiTestSupport {

    static final String AMEX_TEST_NUMBER = "378282246310005";
    static final String ASHA = TestTokens.cardholder("asha");
    static final String ROHAN = TestTokens.cardholder("rohan");
    static final String OPS = TestTokens.cardOps();
    static final String GATEWAY = TestTokens.gateway();

    @Autowired
    MockMvc mvc;

    /** Card operations issue every card, here always to Asha. Each test issues its own, so tests share no state. */
    long issueCard(String creditLimit) throws Exception {
        String json = call(OPS, post("/api/cards"), cardJson("asha", "Asha Verma", creditLimit))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    ResultActions authorize(long cardId, String amount, String merchant, String category) throws Exception {
        return call(GATEWAY, post("/api/cards/{id}/transactions", cardId), purchaseJson(amount, merchant, category));
    }

    void setStatus(long cardId, String status) throws Exception {
        call(OPS, patch("/api/cards/{id}/status", cardId), "{\"status\": \"%s\"}".formatted(status))
                .andExpect(status().isOk());
    }

    ResultActions readAs(String token, String path, Object... variables) throws Exception {
        return call(token, get(path, variables), null);
    }

    ResultActions call(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (token != null) {
            request.header("Authorization", TestTokens.bearer(token));
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    static String cardJson(String ownerId, String holderName, String creditLimit) {
        return """
                {"ownerId": "%s", "holderName": "%s", "cardNumber": "%s", "creditLimit": %s}"""
                .formatted(ownerId, holderName, AMEX_TEST_NUMBER, creditLimit);
    }

    static String purchaseJson(String amount, String merchant, String category) {
        return """
                {"amount": %s, "merchantName": "%s", "merchantCategory": "%s"}""".formatted(amount, merchant, category);
    }

    static long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }
}
