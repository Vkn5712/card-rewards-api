-- Cards. Only the last 4 digits of the card number are stored, never the full number.
CREATE TABLE cards (
    id               BIGSERIAL PRIMARY KEY,
    holder_name      VARCHAR(100)   NOT NULL,
    last4            VARCHAR(4)     NOT NULL,
    credit_limit     NUMERIC(12, 2) NOT NULL CHECK (credit_limit > 0),
    available_credit NUMERIC(12, 2) NOT NULL CHECK (available_credit >= 0),
    status           VARCHAR(20)    NOT NULL,
    reward_points    BIGINT         NOT NULL DEFAULT 0 CHECK (reward_points >= 0),
    version          BIGINT         NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ    NOT NULL,
    CONSTRAINT chk_available_within_limit CHECK (available_credit <= credit_limit)
);

-- Every authorization attempt is recorded, approved or declined, as an audit trail.
CREATE TABLE card_transactions (
    id                BIGSERIAL PRIMARY KEY,
    card_id           BIGINT         NOT NULL REFERENCES cards (id),
    amount            NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    merchant_name     VARCHAR(100)   NOT NULL,
    merchant_category VARCHAR(20)    NOT NULL,
    status            VARCHAR(20)    NOT NULL,
    decline_reason    VARCHAR(40),
    points_earned     BIGINT         NOT NULL DEFAULT 0,
    idempotency_key   VARCHAR(64),
    created_at        TIMESTAMPTZ    NOT NULL,
    reversed_at       TIMESTAMPTZ,
    -- A retried request with the same key must never create a second charge.
    CONSTRAINT uq_card_idempotency_key UNIQUE (card_id, idempotency_key)
);

-- History screen and velocity rule: "this card's transactions, newest first / since time X".
CREATE INDEX idx_txn_card_created ON card_transactions (card_id, created_at DESC);
-- Status filter and the amount rule's "recent approved transactions" lookup.
CREATE INDEX idx_txn_card_status_created ON card_transactions (card_id, status, created_at DESC);

-- Append-only ledger: the points balance on a card can always be explained entry by entry.
CREATE TABLE reward_ledger (
    id             BIGSERIAL PRIMARY KEY,
    card_id        BIGINT       NOT NULL REFERENCES cards (id),
    transaction_id BIGINT REFERENCES card_transactions (id),
    entry_type     VARCHAR(20)  NOT NULL,
    points         BIGINT       NOT NULL,
    description    VARCHAR(200) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_ledger_card_created ON reward_ledger (card_id, created_at DESC);
