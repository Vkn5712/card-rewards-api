-- The cardholder's user id: the "sub" claim of their access token. Decides who may see the card.
-- Nullable because cards issued before logins existed have no owner; only card operations staff can see those.
ALTER TABLE cards ADD COLUMN owner_id VARCHAR(100);

CREATE INDEX idx_cards_owner ON cards (owner_id);
