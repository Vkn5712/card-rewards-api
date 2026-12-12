#!/usr/bin/env bash
# Walks through the API end to end. Start the stack first: docker compose up -d --build
# Usage: ./scripts/demo.sh            (or BASE_URL=http://localhost:8085 ./scripts/demo.sh)
set -euo pipefail
BASE_URL="${BASE_URL:-http://localhost:8080}"
JSON='Content-Type: application/json'

step() { printf '\n\033[1m== %s\033[0m\n' "$1"; }
field() { sed -E "s/.*\"$1\":([0-9]+).*/\1/"; }

step "1. Issue a card (Amex test number, Rs 50,000 limit)"
CARD=$(curl -s -X POST "$BASE_URL/api/cards" -H "$JSON" \
  -d '{"holderName":"Asha Verma","cardNumber":"378282246310005","creditLimit":50000.00}')
echo "$CARD"
CARD_ID=$(echo "$CARD" | field id)

step "2. Travel purchase: approved, earns 3x points"
TXN=$(curl -s -X POST "$BASE_URL/api/cards/$CARD_ID/transactions" -H "$JSON" -H "Idempotency-Key: order-1001" \
  -d '{"amount":12000.00,"merchantName":"IndiGo Airlines","merchantCategory":"TRAVEL"}')
echo "$TXN"
TXN_ID=$(echo "$TXN" | field id)

step "3. Same request retried with the same Idempotency-Key: 200, original result, no second charge"
curl -s -i -X POST "$BASE_URL/api/cards/$CARD_ID/transactions" -H "$JSON" -H "Idempotency-Key: order-1001" \
  -d '{"amount":12000.00,"merchantName":"IndiGo Airlines","merchantCategory":"TRAVEL"}' | grep -E "^HTTP|^Idempotent|^\{"

step "4. Purchase above available credit: declined with a plain-language reason"
curl -s -X POST "$BASE_URL/api/cards/$CARD_ID/transactions" -H "$JSON" \
  -d '{"amount":45000.00,"merchantName":"Croma","merchantCategory":"SHOPPING"}'; echo

step "5. Card balance after the purchase"
curl -s "$BASE_URL/api/cards/$CARD_ID"; echo

step "6. Redeem 200 points"
curl -s -X POST "$BASE_URL/api/cards/$CARD_ID/rewards/redemptions" -H "$JSON" -d '{"points":200}'; echo

step "7. Reverse the travel purchase: credit restored, remaining points clawed back"
curl -s -X POST "$BASE_URL/api/transactions/$TXN_ID/reversal"; echo

step "8. Transaction history (declined only)"
curl -s "$BASE_URL/api/cards/$CARD_ID/transactions?status=DECLINED"; echo

step "9. Validation error: bad card number"
curl -s -X POST "$BASE_URL/api/cards" -H "$JSON" \
  -d '{"holderName":"X","cardNumber":"1234567812345678","creditLimit":50000}'; echo

printf '\nSwagger UI: %s/swagger-ui.html\n' "$BASE_URL"
