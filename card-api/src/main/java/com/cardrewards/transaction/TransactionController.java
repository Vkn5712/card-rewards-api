package com.cardrewards.transaction;

import com.cardrewards.common.PageResponse;
import com.cardrewards.security.CardAccess;
import com.cardrewards.transaction.TransactionDtos.AuthorizeRequest;
import com.cardrewards.transaction.TransactionDtos.TransactionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Transactions")
public class TransactionController {

    private final AuthorizationService authorizationService;
    private final TransactionService transactionService;
    private final CardAccess access;

    public TransactionController(AuthorizationService authorizationService, TransactionService transactionService,
                                 CardAccess access) {
        this.authorizationService = authorizationService;
        this.transactionService = transactionService;
        this.access = access;
    }

    @PostMapping("/api/cards/{cardId}/transactions")
    @Operation(summary = "Authorize a purchase",
            description = """
                    Called by the payment gateway, not by cardholders. \
                    201 with status APPROVED or DECLINED (a decline is a normal outcome, with a reason). \
                    Send an Idempotency-Key to make retries safe: a repeat returns 200 with the original \
                    result and the header Idempotent-Replayed: true.""")
    public ResponseEntity<TransactionResponse> authorize(
            @PathVariable Long cardId,
            @Parameter(description = "Unique per purchase, e.g. a UUID")
            @RequestHeader(name = "Idempotency-Key", required = false) @Size(min = 1, max = 64) String idempotencyKey,
            @Valid @RequestBody AuthorizeRequest request) {
        AuthorizationService.Result result = authorizationService.authorize(cardId, request, idempotencyKey);
        TransactionResponse body = TransactionResponse.from(result.transaction());
        if (result.replayed()) {
            return ResponseEntity.ok().header("Idempotent-Replayed", "true").body(body);
        }
        return ResponseEntity.created(URI.create("/api/transactions/" + body.id())).body(body);
    }

    @GetMapping("/api/cards/{cardId}/transactions")
    @Operation(summary = "Transaction history, newest first", description = "Filter by status and an ISO-8601 time range [from, to).")
    public PageResponse<TransactionResponse> history(
            @PathVariable Long cardId,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        access.requireView(cardId);
        return PageResponse.of(transactionService.history(cardId, status, from, to, page, size), TransactionResponse::from);
    }

    @GetMapping("/api/transactions/{id}")
    @Operation(summary = "Get one transaction")
    public TransactionResponse get(@PathVariable Long id) {
        CardTransaction transaction = transactionService.get(id);
        access.requireViewOfTransaction(transaction);
        return TransactionResponse.from(transaction);
    }

    @PostMapping("/api/transactions/{id}/reversal")
    @Operation(summary = "Reverse (refund) an approved transaction",
            description = "Restores the card's available credit and claws back the points it earned. 409 if not APPROVED.")
    public TransactionResponse reverse(@PathVariable Long id) {
        return TransactionResponse.from(transactionService.reverse(id));
    }
}
