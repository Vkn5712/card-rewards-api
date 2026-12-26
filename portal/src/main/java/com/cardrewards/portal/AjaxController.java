package com.cardrewards.portal;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import org.springframework.http.HttpMethod;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** What portal.js calls. Each method is one thing a page can do, so the portal is not an open relay to the API. */
@RestController
@RequestMapping("/ajax")
class AjaxController {

    enum TransactionStatus { APPROVED, DECLINED, REVERSED }

    record NewCard(String ownerId, String holderName, String cardNumber, BigDecimal creditLimit) {
    }

    record Redemption(long points) {
    }

    private final CardApi api;

    AjaxController(CardApi api) {
        this.api = api;
    }

    @GetMapping("/cards/{id}/transactions")
    JsonNode transactions(@PathVariable long id, @RequestParam(required = false) TransactionStatus status,
                          @RequestParam(defaultValue = "0") int page) {
        return status == null
                ? api.get("/api/cards/{id}/transactions?size=10&page={page}", Map.of("id", id, "page", page))
                : api.get("/api/cards/{id}/transactions?size=10&page={page}&status={status}",
                        Map.of("id", id, "page", page, "status", status));
    }

    @GetMapping("/cards/{id}/spending")
    JsonNode spending(@PathVariable long id, @RequestParam YearMonth month) {
        return api.get("/api/cards/{id}/spending?month={month}", Map.of("id", id, "month", month));
    }

    @PostMapping("/cards")
    JsonNode issue(@RequestBody NewCard card) {
        return api.send(HttpMethod.POST, "/api/cards", Map.of(), card);
    }

    @PostMapping("/cards/{id}/block")
    JsonNode block(@PathVariable long id) {
        return api.send(HttpMethod.PATCH, "/api/cards/{id}/status", Map.of("id", id), Map.of("status", "BLOCKED"));
    }

    @PostMapping("/cards/{id}/unblock")
    JsonNode unblock(@PathVariable long id) {
        return api.send(HttpMethod.PATCH, "/api/cards/{id}/status", Map.of("id", id), Map.of("status", "ACTIVE"));
    }

    @PostMapping("/cards/{id}/redemptions")
    JsonNode redeem(@PathVariable long id, @RequestBody Redemption redemption) {
        return api.send(HttpMethod.POST, "/api/cards/{id}/rewards/redemptions", Map.of("id", id), redemption);
    }

    @PostMapping("/transactions/{id}/reversal")
    JsonNode reverse(@PathVariable long id) {
        return api.send(HttpMethod.POST, "/api/transactions/{id}/reversal", Map.of("id", id), null);
    }
}
