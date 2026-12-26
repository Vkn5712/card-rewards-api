#!/usr/bin/env bash
# Prints an access token for card-api, valid for five minutes.
#   ./scripts/token.sh gateway          the payment gateway, with the client credentials grant
#   ./scripts/token.sh asha|rohan       a cardholder, with the authorization code grant and PKCE
#   ./scripts/token.sh priya            card operations staff, the same way
# Example: curl -H "Authorization: Bearer $(./scripts/token.sh asha)" localhost:8080/api/cards
set -euo pipefail
WHO="${1:?usage: token.sh gateway|asha|rohan|priya}"
AUTH_URL="${AUTH_URL:-http://localhost:9000}"

access_token() { sed -nE 's/.*"access_token":"([^"]+)".*/\1/p' | grep . || { echo "No token was issued" >&2; exit 1; }; }

if [ "$WHO" = gateway ]; then
  curl -sS -u payment-gateway:gateway-secret "$AUTH_URL/oauth2/token" \
    -d grant_type=client_credentials -d scope="payments:authorize payments:reverse" | access_token
  exit
fi

# What a browser and an application do together when someone logs in.
JAR="$(mktemp)"; trap 'rm -f "$JAR"' EXIT
REDIRECT=http://127.0.0.1:8765/callback
browse() { curl -sS -b "$JAR" -c "$JAR" -H 'Accept: text/html' "$@"; }

# PKCE: send the hash of a secret now, and the secret itself when swapping the code for a token.
VERIFIER="$(openssl rand -hex 32)"
CHALLENGE="$(printf %s "$VERIFIER" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=')"

CSRF="$(browse "$AUTH_URL/login" | sed -nE 's/.*name="_csrf"[^>]*value="([^"]+)".*/\1/p')"
browse -o /dev/null "$AUTH_URL/login" --data-urlencode "_csrf=$CSRF" -d "username=$WHO" -d "password=${PASSWORD:-password}"
CODE="$(browse -o /dev/null -w '%{redirect_url}' -G "$AUTH_URL/oauth2/authorize" \
  -d response_type=code -d client_id=demo-cli --data-urlencode "redirect_uri=$REDIRECT" \
  --data-urlencode "scope=cards:read cards:manage rewards:redeem" \
  -d "code_challenge=$CHALLENGE" -d code_challenge_method=S256 | sed -nE 's/.*[?&]code=([^&]+).*/\1/p')"
[ -n "$CODE" ] || { echo "Login failed for $WHO" >&2; exit 1; }
curl -sS "$AUTH_URL/oauth2/token" -d grant_type=authorization_code -d client_id=demo-cli \
  --data-urlencode "redirect_uri=$REDIRECT" -d "code=$CODE" -d "code_verifier=$VERIFIER" | access_token
