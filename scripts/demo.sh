#!/usr/bin/env bash
# Walks through the API as each of its callers. Start the stack first: docker compose up -d --build --wait
# Usage: ./scripts/demo.sh            (or BASE_URL=http://localhost:8085 ./scripts/demo.sh)
set -euo pipefail
cd "$(dirname "$0")"
BASE_URL="${BASE_URL:-http://localhost:8080}"

step() { printf '\n\033[1m== %s\033[0m\n' "$1"; }
field() { sed -E "s/.*\"$1\":([0-9]+).*/\1/"; }
# as TOKEN METHOD PATH [curl options...]
as() { local token="$1" method="$2" path="$3"; shift 3
  curl -sS -X "$method" "$BASE_URL$path" -H "Authorization: Bearer $token" -H 'Content-Type: application/json' "$@"; }

step "1. Get a token for each caller"
STAFF="$(./token.sh priya)"; ASHA="$(./token.sh asha)"; ROHAN="$(./token.sh rohan)"; GATEWAY="$(./token.sh gateway)"
echo "Priya (card operations), Asha and Rohan (cardholders), and the payment gateway"

step "2. Priya issues Asha a card (Amex test number, Rs 50,000 limit)"
CARD=$(as "$STAFF" POST /api/cards \
  -d '{"ownerId":"asha","holderName":"Asha Verma","cardNumber":"378282246310005","creditLimit":50000.00}')
echo "$CARD"
CARD_ID=$(echo "$CARD" | field id)

step "3. The gateway authorizes a travel purchase: approved, earns 3x points"
BUY='{"amount":12000.00,"merchantName":"IndiGo Airlines","merchantCategory":"TRAVEL"}'
TXN=$(as "$GATEWAY" POST "/api/cards/$CARD_ID/transactions" -H "Idempotency-Key: order-1001" -d "$BUY")
echo "$TXN"
TXN_ID=$(echo "$TXN" | field id)

step "4. The gateway retries with the same Idempotency-Key: 200, original result, no second charge"
as "$GATEWAY" POST "/api/cards/$CARD_ID/transactions" -H "Idempotency-Key: order-1001" -d "$BUY" -i \
  | grep -E "^HTTP|^Idempotent|^\{"

step "5. A purchase above the available credit: declined with a plain-language reason"
as "$GATEWAY" POST "/api/cards/$CARD_ID/transactions" \
  -d '{"amount":45000.00,"merchantName":"Croma","merchantCategory":"SHOPPING"}'; echo

step "6. Asha sees her card and this month's spending"
as "$ASHA" GET "/api/cards/$CARD_ID"; echo
as "$ASHA" GET "/api/cards/$CARD_ID/spending"; echo

step "7. Rohan tries Asha's card: 404, as if it did not exist"
as "$ROHAN" GET "/api/cards/$CARD_ID"; echo

step "8. Asha tries to create a purchase herself: 403, only the gateway can"
as "$ASHA" POST "/api/cards/$CARD_ID/transactions" -d "$BUY"; echo

step "9. Asha redeems 200 points"
as "$ASHA" POST "/api/cards/$CARD_ID/rewards/redemptions" -d '{"points":200}'; echo

step "10. The gateway reverses the travel purchase: credit restored, remaining points clawed back"
as "$GATEWAY" POST "/api/transactions/$TXN_ID/reversal"; echo

step "11. Asha blocks her card, then tries to unblock it: only staff can"
as "$ASHA" PATCH "/api/cards/$CARD_ID/status" -d '{"status":"BLOCKED"}'; echo
as "$ASHA" PATCH "/api/cards/$CARD_ID/status" -d '{"status":"ACTIVE"}'; echo

step "12. No token at all: 401"
curl -sS "$BASE_URL/api/cards"; echo

printf '\nPortal: http://localhost:8081  (asha, rohan or priya; password: password)\nSwagger UI: %s/swagger-ui.html\n' "$BASE_URL"
