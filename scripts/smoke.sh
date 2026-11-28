#!/usr/bin/env bash
set -euo pipefail

# End-to-end smoke test against a running Takaar API instance.
# Usage: BASE_URL=http://localhost:8080 ADMIN_USER=admin ADMIN_PASS=admin-dev-password ./scripts/smoke.sh

BASE_URL="${BASE_URL:-http://localhost:8080}"
ADMIN_USER="${ADMIN_USER:-admin}"
ADMIN_PASS="${ADMIN_PASS:-admin-dev-password}"
RUN_ID="$(date +%s)"
SKU="SMK-${RUN_ID}"

echo "1) Health check"
curl -fsS "${BASE_URL}/actuator/health" | grep -q '"UP"'
echo "   OK: /actuator/health is UP"

echo "2) Login"
TOKEN="$(curl -fsS -X POST "${BASE_URL}/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d "{\"username\":\"${ADMIN_USER}\",\"password\":\"${ADMIN_PASS}\"}" \
  | sed -n 's/.*"accessToken":"\([^"]*\)".*/\1/p')"
test -n "${TOKEN}"
echo "   OK: acquired Bearer token"

echo "3) Create item (${SKU}, reorderLevel=3)"
ITEM_ID="$(curl -fsS -X POST "${BASE_URL}/api/v1/items" \
  -H "Authorization: Bearer ${TOKEN}" \
  -H "Content-Type: application/json" \
  -d "{\"sku\":\"${SKU}\",\"name\":\"Smoke Test Bolt\",\"unit\":\"pcs\",\"reorderLevel\":3}" \
  | sed -n 's/.*"id":\([0-9]*\).*/\1/p')"
test -n "${ITEM_ID}"
echo "   OK: created item id=${ITEM_ID}"

echo "4) Stock IN (+10) with idempotency key"
curl -fsS -X POST "${BASE_URL}/api/v1/items/${ITEM_ID}/movements" \
  -H "Authorization: Bearer ${TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: smoke-in-${RUN_ID}" \
  -d '{"type":"IN","quantity":10,"reason":"opening balance","reference":"SMOKE"}' >/dev/null
echo "   OK: stock IN applied"

echo "5) Stock OUT (-7 -> balance 3, triggers low-stock alert)"
curl -fsS -X POST "${BASE_URL}/api/v1/items/${ITEM_ID}/movements" \
  -H "Authorization: Bearer ${TOKEN}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: smoke-out-${RUN_ID}" \
  -d '{"type":"OUT","quantity":7,"reason":"smoke sale","reference":"SMOKE"}' >/dev/null
echo "   OK: stock OUT applied"

echo "6) Verify live low-stock list contains ${SKU}"
curl -fsS "${BASE_URL}/api/v1/alerts/low-stock" \
  -H "Authorization: Bearer ${TOKEN}" | grep -q "${SKU}"
echo "   OK: low-stock item visible"

echo "7) Generate Code 128 label PDF"
TMP_PDF="$(mktemp)"
curl -fsS "${BASE_URL}/api/v1/labels/pdf?itemIds=${ITEM_ID}&copies=2&type=CODE128" \
  -H "Authorization: Bearer ${TOKEN}" -o "${TMP_PDF}"
head -c 5 "${TMP_PDF}" | grep -q '%PDF-'
rm -f "${TMP_PDF}"
echo "   OK: valid PDF generated"

echo "Smoke test completed successfully."
