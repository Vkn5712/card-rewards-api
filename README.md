# Card Transaction & Rewards

A credit card system in three services: an API that authorizes purchases with fraud checks and reward points, an OAuth2 login server, and a website for cardholders and bank staff.

**Stack:** Java 21 · Spring Boot 4 · Spring MVC · Spring Security · OAuth2 / OpenID Connect · Spring Data JPA · PostgreSQL or SQL Server · Redis · Flyway · JSP · jQuery · JUnit 5 · Testcontainers · Playwright · Docker · GitHub Actions

![CI](../../actions/workflows/ci.yml/badge.svg)

![A cardholder's page: available credit, spending by category, redeeming points and transactions](docs/images/portal-card.png)

## The three services

```mermaid
flowchart LR
    B[Browser] -- session cookie --> P[portal<br/>Spring MVC, JSP, jQuery]
    B -- logs in --> A[auth-server<br/>Spring Authorization Server]
    P -- code + PKCE verifier --> A
    P -- access token --> C[card-api<br/>REST]
    G[Payment gateway] -- client credentials --> A
    G -- access token --> C
    C --> D[(PostgreSQL or<br/>SQL Server)]
    C --> R[(Redis)]
    P --> R
```

| Service | What it does |
|---|---|
| **auth-server** | Logs people in and issues signed tokens that last five minutes. People use the authorization code grant with PKCE; the payment gateway uses client credentials. |
| **card-api** | Cards, authorizations, fraud rules, reversals, rewards and monthly spending. Checks every token itself, using the login server's public key. |
| **portal** | Cardholders see their cards, block them and redeem points. Staff issue and unblock cards and reverse purchases. |

## Who can do what

| | Cardholder | Card operations staff | Payment gateway |
|---|---|---|---|
| See a card, its history, points and spending | own cards | all | no |
| Create a purchase | no | no | yes |
| Reverse a purchase | no | yes | yes |
| Issue a card | no | yes | no |
| Block a card | own cards | yes | no |
| Unblock a card | no | yes | no |
| Redeem points | own cards | no | no |

`SecurityRulesTest` checks every endpoint for each of these callers, for a cardholder asking about someone else's card, and for nobody at all.

## Run it

You need Docker. The ports used are 8080, 8081, 9000 and 5432; set `API_PORT` or `DB_PORT` to move the first or the last.

```bash
docker compose up -d --build --wait
./scripts/demo.sh                  # the API as each caller, with curl
```

Then open the portal at http://localhost:8081 and log in as `asha` (cardholder, who has a card once the demo script has run), `rohan` (cardholder) or `priya` (staff). The password is `password`. Swagger UI is at http://localhost:8080/swagger-ui.html; `./scripts/token.sh priya` prints a token for its Authorize button.

**On SQL Server** (give Docker about 4 GB of memory):

```bash
docker compose -f docker-compose.yml -f docker-compose.sqlserver.yml up -d --build --wait
```

This uses Microsoft's free Developer edition, which is licensed for development and testing only.

**Tests:**

```bash
./mvnw verify                          # unit and integration tests on PostgreSQL
./mvnw verify -Dtest.db=sqlserver      # the same tests on SQL Server
./mvnw -Pe2e -pl e2e verify            # browser and failure tests against the running stack
```

CI runs all of these on both databases.

## How login works

1. The portal sends the browser to auth-server with the hash of a random secret (PKCE).
2. The person logs in there. The portal never sees the password.
3. The browser returns with a one-time code. The portal swaps the code, its client secret and the PKCE secret for tokens.
4. The tokens stay in the portal's session in Redis. The browser only gets an `HttpOnly` cookie, so a script injected into a page finds no token to steal.
5. Each call to card-api carries the access token. The portal renews it when it is about to expire.

card-api asks three questions of every request: is this *application* allowed to do this (scope), is this *person* (role), and is it *their* card (ownership)? Someone else's card is a `404`, the same as a card that does not exist, so nobody can find real cards by counting through ids.

## What Redis is for

| Use | If Redis stops |
|---|---|
| **Rate limits** per caller, shared by all API instances. A Lua script reads and takes from the bucket in one step. | Requests are let through |
| **Monthly spending totals**, cached per card | Totals come from the database |
| **Portal sessions**, so a portal restart logs nobody out | The portal is down; purchases carry on |

**The cache never shows an old total.** Its key contains the card's version number, which every purchase and reversal raises. The usual "delete the entry after saving" has a race: a slow reader can put the old total back just after the delete.

**Is the cache worth it?** Median time to get one month's total, measured in GitHub Actions:

| Purchases in the month | PostgreSQL | Redis | SQL Server | Redis |
|---|---|---|---|---|
| 100 | 0.3 ms | 0.2 ms | 0.9 ms | 0.5 ms |
| 2,000 | 0.8 ms | 0.2 ms | 4.6 ms | 0.4 ms |
| 20,000 | 4.9 ms | 0.2 ms | 47 ms | 0.4 ms |

For an ordinary card, hardly: the index already answers in under a millisecond, and on a laptop Redis was no faster at all. It pays off for cards with thousands of purchases a month, such as a company's. An index that also holds the amount and category might do as well; that has not been tried. `SpendingCacheMeasurement` repeats the measurement.

## Moving to SQL Server

Hibernate hides most of the difference between the databases, but not all of it. `DatabaseBehaviourTest` covers what a direct copy of the PostgreSQL schema gets wrong. With such a copy, all six of its tests fail:

| On SQL Server | What would go wrong | What the schema does |
|---|---|---|
| `VARCHAR` holds one code page | "आशा वर्मा" is stored as question marks | `NVARCHAR` for names |
| Text comparison ignores case | Keys `order-a1` and `ORDER-A1` count as the same purchase; user `ASHA` sees `asha`'s card | Binary collation on keys and user ids |
| `UNIQUE` allows one `NULL` | Only one purchase per card can leave out its `Idempotency-Key` | Unique index with `WHERE ... IS NOT NULL` |
| Readers wait for writers | Opening a card hangs while a purchase on it is being decided | `READ_COMMITTED_SNAPSHOT` on |
| `DATETIME` rounds to about 3 ms | Times change when saved | `DATETIMEOFFSET(6)` |

## API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/cards` | Own cards, or all cards for staff |
| `POST` | `/api/cards` | Issue a card |
| `GET` | `/api/cards/{id}` | Card with available credit and points |
| `PATCH` | `/api/cards/{id}/status` | Block / unblock |
| `POST` | `/api/cards/{cardId}/transactions` | Authorize a purchase (`Idempotency-Key` header optional) |
| `GET` | `/api/cards/{cardId}/transactions` | History: `?status=&from=&to=&page=&size=` |
| `GET` | `/api/cards/{cardId}/spending` | A month's spending by category: `?month=2026-12` |
| `GET` | `/api/transactions/{id}` | One transaction |
| `POST` | `/api/transactions/{id}/reversal` | Refund an approved purchase |
| `GET` | `/api/cards/{cardId}/rewards` | Points balance and ledger |
| `POST` | `/api/cards/{cardId}/rewards/redemptions` | Redeem points (min 100) |

```bash
curl -X POST localhost:8080/api/cards/1/transactions \
  -H "Authorization: Bearer $(./scripts/token.sh gateway)" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1001' \
  -d '{"amount": 12000.00, "merchantName": "IndiGo Airlines", "merchantCategory": "TRAVEL"}'
```
```json
{ "id": 1, "cardId": 1, "amount": 12000.00, "status": "APPROVED", "pointsEarned": 360, "declineReason": null, ... }
```

The full spec is in [`docs/openapi.json`](docs/openapi.json).

**Rules**

- **Fraud:** more than 5 attempts in 10 minutes is declined. So is an unusual amount: over ₹2,00,000 on a new card, or over ₹10,000 and more than 5× the recent average on an established one. Thresholds are in `application.yml`.
- **Rewards:** 1 point per full ₹100, times 3 for travel, 2 for dining and groceries, 1 for everything else.
- **Errors:** every error is RFC 9457 `application/problem+json`. Validation errors include a field → message map.

## How an authorization is decided

```mermaid
sequenceDiagram
    participant C as Client
    participant A as AuthorizationService
    participant DB as Database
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

**Money and data**

- **Row lock on the card (`SELECT ... FOR UPDATE`).** Two purchases on the same card at the same moment could both read "₹3,000 available" and both approve. Locking the card row makes them run one after the other. `ConcurrentAuthorizationTest` fires 10 parallel ₹1,000 purchases at a ₹3,000 limit and checks that exactly 3 are approved. Cards are locked one at a time, so different cards never block each other.
- **Idempotency key, backed by a unique constraint.** Networks time out and clients retry. The service checks the key after taking the lock. The `UNIQUE (card_id, idempotency_key)` constraint is a second guarantee at the database level.
- **A decline is `201`, not `4xx`.** The request was valid and an authorization record was created; the business answer was "no". `4xx` is kept for requests that are actually wrong (validation, unknown card, key reuse).
- **Declines are stored.** They are the audit trail, and the velocity rule counts them. A burst of small declined charges is a typical sign of someone testing a stolen card.
- **Fraud rules are pluggable.** Each rule implements `FraudRule` and is a Spring `@Component`. `FraudEngine` runs them in `@Order`. Adding a rule means adding one class.
- **Money is `BigDecimal` / `NUMERIC(12,2)`**, never `double`. Database `CHECK` constraints stop available credit going negative or above the limit, even if the code had a bug.
- **Points ledger instead of only a balance column.** The balance is kept on the card for fast reads. The ledger records why it changed, and every change writes exactly one entry, in the same transaction.
- **Flyway owns the schema.** Hibernate runs with `ddl-auto: validate`, so a mismatch between entities and tables stops the app at startup instead of failing at runtime.
- **Indexes follow the queries:** `(card_id, created_at DESC)` serves history and the velocity count, and `(card_id, status, created_at DESC)` serves the status filter and the "recent approved purchases" lookup.
- **Tests run against real databases** (Testcontainers), not an in-memory one, so locking, constraints and SQL behave as they do in production.
- **An injected `Clock`** lets time-based rules be unit tested at fixed times.

**Security**

- **Only staff can unblock a card.** Someone who stole a card may also have the password, so the owner can stop a card at any time but not start it again.
- **Refresh tokens are reused, not single-use.** Single-use is the usual advice, but it is meant for apps that cannot keep a secret. Here a page makes several calls at once; when the access token has just expired, they all renew with the same refresh token, and with single-use tokens all but one fail. Trying it broke 3 of the 9 portal tests.
- **ID tokens open nothing.** An access token names `card-api` as its audience and an ID token names the portal, so card-api refuses an ID token sent to it.
- **New endpoints start closed.** Under `/api`, anything without a rule needs at least `cards:read` to read and is refused for every other method.

**A bug the browser tests found.** Logging out failed with an error for anyone who had been logged in for more than about four minutes. Renewing an access token also replaces the ID token, and the portal went on using the old one, which auth-server no longer knew. Nothing showed up with normal five-minute tokens in a short test. The stack under test issues one-minute tokens, so every call renews them.

## Limits

- **auth-server is for demonstration.** Its users and clients are in a config file, there is no sign-up, password reset, second factor or lockout after wrong passwords. A real system would use Keycloak or the bank's own identity provider; card-api and the portal would only need new addresses.
- An access token cannot be taken back. It works until it expires, for up to five minutes, plus one minute allowed for clock differences.
- Set `AUTH_SIGNING_KEY` to keep tokens valid when auth-server restarts. Without it, each start makes a new key.
- Everything talks plain HTTP inside Docker. It has never been deployed, and all data is made up.
- No card network, settlement or multiple currencies.

## Project structure

```
auth-server/   login, clients, token contents, signing key
card-api/
  card/ transaction/ fraud/ rewards/   the card system
  security/      scopes, roles and card ownership
  ratelimit/     token bucket in Redis
  spending/      monthly totals and their cache
  resources/db/migration/   Flyway SQL for postgresql/ and sqlserver/
portal/          controllers, JSP pages, portal.js, card-api client
e2e/             browser tests, and tests that stop parts of the stack
scripts/         token.sh, demo.sh
```
