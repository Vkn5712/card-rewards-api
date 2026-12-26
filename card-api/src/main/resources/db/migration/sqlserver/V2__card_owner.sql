-- See postgresql/V2. Binary collation: user "asha" must never match a card owned by "Asha".
ALTER TABLE cards ADD owner_id VARCHAR(100) COLLATE Latin1_General_100_BIN2;

CREATE INDEX idx_cards_owner ON cards (owner_id);
