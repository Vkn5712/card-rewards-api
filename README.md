# Card Transaction & Rewards API

A REST API for a credit card: issue cards, authorize purchases with fraud checks, keep a transaction history, reverse purchases, and earn and redeem reward points.

**Stack:** Java 21 · Spring Boot 4 · Spring Data JPA · PostgreSQL · Flyway · OpenAPI/Swagger · JUnit 5 · Mockito · Testcontainers · Docker · GitHub Actions

![CI](../../actions/workflows/ci.yml/badge.svg)

## What it does

| Area | Behaviour |
|---|---|
| **Cards** | Card numbers are checked with the Luhn checksum. Only the last 4 digits are stored; responses show `XXXX-XXXX-XXXX-0005`. Cards can be blocked and unblocked. |
| **Authorization** | Every attempt is approved or declined and recorded either way. A decline carries a code (`INSUFFICIENT_CREDIT`) and a plain-language message. |
| **Fraud rules** | *Velocity:* more than 5 attempts in 10 minutes. *Unusual amount:* on a new card, anything over ₹2,00,000; on an established card, anything over ₹10,000 that is also more than 5× its recent average. Thresholds live in `application.yml`. |
| **Idempotency** | Send an `Idempotency-Key` header. A retry returns the original result (`200`, `Idempotent-Replayed: true`) and never charges twice. Reusing a key for a different purchase returns `409`. |
| **Rewards** | 1 point per full ₹100, times the category multiplier: travel 3×, dining and grocery 2×, everything else 1×. Points live in an append-only ledger, so every balance can be explained line by line. |
| **Reversals** | Refunding an approved purchase restores the available credit and claws back the points it earned. |
| **Errors** | Every error is RFC 9457 `application/problem+json`. Validation errors include a field → message map. |

## Run it

**With Docker (API + PostgreSQL):**

```bash
docker compose up -d --build
./scripts/demo.sh                  # curl walkthrough of every feature
```

Open Swagger UI at http://localhost:8080/swagger-ui.html. If port 8080 is taken, run `API_PORT=8085 docker compose up -d` and `BASE_URL=http://localhost:8085 ./scripts/demo.sh`.

**Without installing PostgreSQL (Docker must be running):**

```bash
./mvnw spring-boot:test-run        # starts PostgreSQL in a throwaway container
```

**Tests:**

```bash
./mvnw verify                      # 39 unit + integration tests; coverage in target/site/jacoco/index.html
```

## API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/cards` | Issue a card |
| `GET` | `/api/cards/{id}` | Card with available credit and points |
| `PATCH` | `/api/cards/{id}/status` | Block / unblock |
| `POST` | `/api/cards/{cardId}/transactions` | Authorize a purchase (`Idempotency-Key` header optional) |
| `GET` | `/api/cards/{cardId}/transactions` | History: `?status=&from=&to=&page=&size=` |
| `GET` | `/api/transactions/{id}` | One transaction |
| `POST` | `/api/transactions/{id}/reversal` | Refund an approved purchase |
| `GET` | `/api/cards/{cardId}/rewards` | Points balance and ledger |
| `POST` | `/api/cards/{cardId}/rewards/redemptions` | Redeem points (min 100) |

The full spec is in [`docs/openapi.json`](docs/openapi.json), and live at `/v3/api-docs`.

Example:

```bash
curl -X POST localhost:8080/api/cards/1/transactions \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1001' \
  -d '{"amount": 12000.00, "merchantName": "IndiGo Airlines", "merchantCategory": "TRAVEL"}'
```
```json
{ "id": 1, "cardId": 1, "amount": 12000.00, "status": "APPROVED", "pointsEarned": 360, "declineReason": null, ... }
```

## How an authorization is decided

```mermaid
sequenceDiagram
    participant C as Client
    participant A as AuthorizationService
    participant DB as PostgreSQL
    C->>A: POST /transactions (Idempotency-Key)
    A->>DB: SELECT card FOR UPDATE (row lock)
    A->>DB: key seen before?
    alt seen before
        A-->>C: 200, original result
    else new
        A->>A: blocked? enough credit? velocity? unusual amount?
        alt any check fails
            A->>DB: save DECLINED + reason
        else all pass
            A->>DB: debit credit, save APPROVED, add points + ledger entry
        end
        A-->>C: 201
    end
```

All of this runs in one database transaction. If any step fails, nothing is saved.

## Design decisions

- **Row lock on the card (`SELECT ... FOR UPDATE`).** Two purchases on the same card at the same moment could both read "₹3,000 available" and both approve. Locking the card row makes them run one after the other. `ConcurrentAuthorizationTest` fires 10 parallel ₹1,000 purchases at a ₹3,000 limit and checks that exactly 3 are approved. Cards are locked one at a time, so different cards never block each other.
- **Idempotency key, backed by a unique constraint.** Networks time out and clients retry. The service checks the key after taking the lock. The `UNIQUE (card_id, idempotency_key)` constraint is a second guarantee at the database level.
- **A decline is `201`, not `4xx`.** The request was valid and an authorization record was created; the business answer was "no". `4xx` is kept for requests that are actually wrong (validation, unknown card, key reuse).
- **Declines are stored.** They are the audit trail, and the velocity rule counts them. A burst of small declined charges is a typical sign of someone testing a stolen card.
- **Fraud rules are pluggable.** Each rule implements `FraudRule` and is a Spring `@Component`. `FraudEngine` runs them in `@Order`. Adding a rule means adding one class.
- **Money is `BigDecimal` / `NUMERIC(12,2)`**, never `double`. Database `CHECK` constraints stop available credit going negative or above the limit, even if the code had a bug.
- **Points ledger instead of only a balance column.** The balance is kept on the card for fast reads. The ledger records why it changed, and every change writes exactly one entry, in the same transaction.
- **Flyway owns the schema.** Hibernate runs with `ddl-auto: validate`, so a mismatch between entities and tables stops the app at startup instead of failing at runtime.
- **Indexes follow the queries:** `(card_id, created_at DESC)` serves history and the velocity count, and `(card_id, status, created_at DESC)` serves the status filter and the "recent approved purchases" lookup.
- **Tests run against real PostgreSQL** (Testcontainers), not an in-memory database, so locking, constraints and SQL behave as they do in production.
- **An injected `Clock`** lets time-based rules be unit tested at fixed times.

## Project structure

```
src/main/java/com/cardrewards/
  card/         Card entity, Luhn validation, issue/block endpoints
  transaction/  AuthorizationService (core flow), history, reversal
  fraud/        FraudRule interface, VelocityRule, UnusualAmountRule, FraudEngine
  rewards/      RewardCalculator, ledger, redemption
  common/       error handling (problem+json), paging, config
src/main/resources/db/migration/   Flyway SQL
src/test/java/                     unit tests, API integration tests, concurrency test
```

## Possible next steps

- Authentication (OAuth2 / JWT) and per-cardholder access checks
- Publish transaction events to Kafka for notifications and analytics
- Multi-currency with FX rates
- Rate limiting at the API gateway
