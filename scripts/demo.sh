#!/usr/bin/env bash
set -euo pipefail

# Every failure a vendor integration actually has, and the status code the
# bridge turns it into. `make run` first.

PORT="${APP_PORT:-8084}"
BASE="http://localhost:${PORT}"

if ! curl -sf "${BASE}/actuator/health" >/dev/null 2>&1; then
    echo "nothing is listening on ${BASE}. run 'make run' first." >&2
    exit 1
fi

say() { printf '\n\033[1m%s\033[0m\n' "$*"; }

show() {
    printf '%-14s ' "$1"
    curl -s -o /tmp/bridge-body -w 'HTTP %{http_code}  %{time_total}s\n' "${BASE}$2"
    head -c 200 /tmp/bridge-body
    echo
}

say "The contract, served by the vendor side"
curl -s "${BASE}/ws/inventory.wsdl" | head -5

say "Four failures, four status codes"
echo "Every one of these arrives from the SOAP side as HTTP 500 with a fault"
echo "body. A bridge that reads the status code alone returns 500 for all of"
echo "them, and the caller cannot tell 'this will never work' from 'try again'."
echo

show "in stock"     "/api/products/SKU-1001"
show "out of stock" "/api/products/SKU-1003"
show "not found"    "/api/products/SKU-9999"
show "bad sku"      "/api/products/lower-case"
show "vendor down"  "/api/products/SKU-BOOM"

say "A vendor that accepts the connection and then goes quiet"
echo "It takes 8 seconds. The read timeout is 3, so this returns rather than"
echo "holding a request thread until there are none left."
echo
show "no answer"    "/api/products/SKU-SLOW"

say "Enough failures and the calls stop being made at all"
for _ in $(seq 1 4); do
    curl -s -o /dev/null "${BASE}/api/products/SKU-BOOM"
done
show "breaker open" "/api/products/SKU-BOOM"
echo
echo "Note the time on that last one. Nothing left the process."

say "The breaker's own view"
curl -s "${BASE}/actuator/circuitbreakers" | head -c 400
echo
