-- The same schema as postgresql/V1, written for SQL Server. Four things do not carry over as they are:
--
--   1. Names are NVARCHAR. VARCHAR holds one code page, so a Hindi name would be stored as "????".
--   2. Keys and ids compared for identity use a binary collation. The default collation ignores case,
--      so "order-1" and "ORDER-1" would count as the same Idempotency-Key.
--   3. UNIQUE treats NULLs as equal, so only one purchase per card could omit its Idempotency-Key.
--      A filtered unique index gives the PostgreSQL behaviour.
--   4. DATETIMEOFFSET(6) stores a moment in time with its offset, to the microsecond, as TIMESTAMPTZ does.
--      DATETIME has no offset and rounds to about 3 ms.
CREATE TABLE cards (
    id               BIGINT IDENTITY (1, 1) CONSTRAINT pk_cards PRIMARY KEY,
    holder_name      NVARCHAR(100)  NOT NULL,
    last4            VARCHAR(4)     NOT NULL,
    credit_limit     NUMERIC(12, 2) NOT NULL CONSTRAINT chk_credit_limit CHECK (credit_limit > 0),
    available_credit NUMERIC(12, 2) NOT NULL CONSTRAINT chk_available_credit CHECK (available_credit >= 0),
    status           VARCHAR(20)    NOT NULL,
    reward_points    BIGINT         NOT NULL CONSTRAINT df_reward_points DEFAULT 0
                                             CONSTRAINT chk_reward_points CHECK (reward_points >= 0),
    version          BIGINT         NOT NULL CONSTRAINT df_version DEFAULT 0,
    created_at       DATETIMEOFFSET(6)   NOT NULL,
    CONSTRAINT chk_available_within_limit CHECK (available_credit <= credit_limit)
);

CREATE TABLE card_transactions (
    id                BIGINT IDENTITY (1, 1) CONSTRAINT pk_card_transactions PRIMARY KEY,
    card_id           BIGINT         NOT NULL CONSTRAINT fk_txn_card REFERENCES cards (id),
    amount            NUMERIC(12, 2) NOT NULL CONSTRAINT chk_amount CHECK (amount > 0),
    merchant_name     NVARCHAR(100)  NOT NULL,
    merchant_category VARCHAR(20)    NOT NULL,
    status            VARCHAR(20)    NOT NULL,
    decline_reason    VARCHAR(40),
    points_earned     BIGINT         NOT NULL CONSTRAINT df_points_earned DEFAULT 0,
    idempotency_key   VARCHAR(64) COLLATE Latin1_General_100_BIN2,
    created_at        DATETIMEOFFSET(6)   NOT NULL,
    reversed_at       DATETIMEOFFSET(6)
);

CREATE UNIQUE INDEX uq_card_idempotency_key ON card_transactions (card_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
CREATE INDEX idx_txn_card_created ON card_transactions (card_id, created_at DESC);
CREATE INDEX idx_txn_card_status_created ON card_transactions (card_id, status, created_at DESC);

CREATE TABLE reward_ledger (
    id             BIGINT IDENTITY (1, 1) CONSTRAINT pk_reward_ledger PRIMARY KEY,
    card_id        BIGINT        NOT NULL CONSTRAINT fk_ledger_card REFERENCES cards (id),
    transaction_id BIGINT        CONSTRAINT fk_ledger_txn REFERENCES card_transactions (id),
    entry_type     VARCHAR(20)   NOT NULL,
    points         BIGINT        NOT NULL,
    description    NVARCHAR(200) NOT NULL,
    created_at     DATETIMEOFFSET(6)  NOT NULL
);

CREATE INDEX idx_ledger_card_created ON reward_ledger (card_id, created_at DESC);
