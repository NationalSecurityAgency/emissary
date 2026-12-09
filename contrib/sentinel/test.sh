#!/usr/bin/env bash
#
# Manual end-to-end check for Sentinel.
#
# Adds a deliberately slow DelayPlace, enables Sentinel with a one minute poll
# and a one minute time limit, feeds a payload, and verifies that Sentinel's
# stack trace action reports the stuck agent.
#
# Usage: contrib/sentinel/test.sh
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

BASE_CONFIG="$ROOT/target/config"
DEMO_CONFIG="$ROOT/target/sentinel-config"
INPUT_DIR="$ROOT/target/data/InputData"
LOG_DIR="$ROOT/target/logs"
SERVER_LOG="$LOG_DIR/sentinel-server.log"
GATING_LOG="$LOG_DIR/sentinel-gating.log"

if curl -sf http://localhost:8001/api/health >/dev/null 2>&1; then
    echo "Something is already listening on port 8001; stop it first." >&2
    exit 1
fi

echo "==> Building (resources + classes)"
mvn -q -o -DskipTests compile

if [[ ! -d "$BASE_CONFIG" ]]; then
    echo "Missing $BASE_CONFIG; run a build first." >&2
    exit 1
fi

echo "==> Preparing demo config in $DEMO_CONFIG"
rm -rf "$DEMO_CONFIG"
cp -R "$BASE_CONFIG" "$DEMO_CONFIG"
mkdir -p "$LOG_DIR" "$INPUT_DIR"
rm -f "$LOG_DIR"/sentinel-*.json "$SERVER_LOG" "$GATING_LOG"

if ! grep -q '/DelayPlace' "$DEMO_CONFIG/places.cfg"; then
    printf '\nPLACE = "@{URL}/DelayPlace"\n' >> "$DEMO_CONFIG/places.cfg"
fi
cat > "$DEMO_CONFIG/emissary.place.sample.DelayPlace.cfg" <<'EOF'
PLACE_NAME = "DelayPlace"
SERVICE_NAME = "DELAY"
SERVICE_TYPE = "ANALYZE"
SERVICE_DESCRIPTION = "delay stuff"
SERVICE_COST = 50
SERVICE_QUALITY = 50
SERVICE_PROXY = "*"
SERVICE_PROXY_DENY = "MYFORM"
DELAY_TIME_MILLIS = 600000
PLACE_RESOURCE_LIMIT_MILLIS = 600000
EOF

cat > "$DEMO_CONFIG/emissary.core.sentinel.Sentinel.cfg" <<'EOF'
ENABLED = true
POLLING_INTERVAL_MINUTES = 1
PROTOCOL = emissary.core.sentinel.protocols.ProtocolSample.cfg
EOF

cat > "$DEMO_CONFIG/emissary.core.sentinel.protocols.ProtocolSample.cfg" <<'EOF'
PROTOCOL_CLASS = "emissary.core.sentinel.protocols.AgentProtocol"
ENABLED = true
ACTION = "emissary.core.sentinel.protocols.actions.LogStackTrace"
RULE_ID = "DELAY"
DELAY_PLACE_MATCHER = "DelayPlace"
DELAY_PLACE_THRESHOLD = "0.1"
DELAY_RULE = "emissary.core.sentinel.protocols.rules.AnyMaxTime"
DELAY_TIME_LIMIT_MINUTES = "1"
EOF

echo "==> Starting Emissary"
./emissary server -a 2 -c "$DEMO_CONFIG" > "$SERVER_LOG" 2>&1 &
SERVER_PID=$!
cleanup() {
    pkill -f "emissary.Emissary server .*${DEMO_CONFIG}" 2>/dev/null || true
    pkill -P "$SERVER_PID" 2>/dev/null || true
    kill "$SERVER_PID" 2>/dev/null || true
    wait "$SERVER_PID" 2>/dev/null || true
}
trap cleanup EXIT

echo "==> Waiting for the server to become ready"
READY=false
for _ in $(seq 1 120); do
    if curl -sf http://localhost:8001/api/health >/dev/null 2>&1; then
        READY=true
        break
    fi
    if ! kill -0 "$SERVER_PID" 2>/dev/null; then
        echo "Server exited early; see $SERVER_LOG" >&2
        tail -50 "$SERVER_LOG" >&2 || true
        exit 1
    fi
    sleep 1
done
if [[ "$READY" != "true" ]]; then
    echo "Server did not become ready; see $SERVER_LOG" >&2
    tail -80 "$SERVER_LOG" >&2 || true
    exit 1
fi

echo "==> Feeding a payload"
PAYLOAD="$INPUT_DIR/sentinel-$(date +%s).txt"
printf 'sentinel demo payload\n' > "$PAYLOAD"
echo "    wrote $PAYLOAD"

echo "==> Waiting for Sentinel to report the stuck agent (up to 4 minutes)"
FOUND=false
DEADLINE=$(( $(date +%s) + 240 ))
while [[ $(date +%s) -lt $DEADLINE ]]; do
    if grep -qs 'Sentinel rules matched' "$SERVER_LOG" && grep -qs 'DelayPlace.process' "$SERVER_LOG"; then
        FOUND=true
        break
    fi
    if ! kill -0 "$SERVER_PID" 2>/dev/null; then
        echo "Server exited while waiting; see $SERVER_LOG" >&2
        exit 1
    fi
    sleep 5
done

echo
echo "==> Sentinel output"
grep -h 'Sentinel rules matched' "$SERVER_LOG" | tail -3 || true
grep -h 'In agent .*DelayPlace' "$SERVER_LOG" | tail -3 || true

if [[ "$FOUND" != "true" ]]; then
    echo "FAILED: Sentinel did not report a stuck DelayPlace agent" >&2
    echo "--- server log tail ---" >&2
    tail -80 "$SERVER_LOG" >&2 || true
    exit 1
fi

echo
echo "PASSED: Sentinel detected and reported the stuck DelayPlace agent"

echo
echo "==> Verifying terminating action gating"
cleanup
SERVER_PID=""
for _ in $(seq 1 30); do
    if ! curl -sf http://localhost:8001/api/health >/dev/null 2>&1; then
        break
    fi
    sleep 1
done

cat > "$DEMO_CONFIG/emissary.core.sentinel.protocols.ProtocolSample.cfg" <<'EOF'
PROTOCOL_CLASS = "emissary.core.sentinel.protocols.AgentProtocol"
ENABLED = true
ACTION = "emissary.core.sentinel.protocols.actions.Exit"
RULE_ID = "DELAY"
DELAY_PLACE_MATCHER = "DelayPlace"
DELAY_PLACE_THRESHOLD = "0.1"
DELAY_RULE = "emissary.core.sentinel.protocols.rules.AnyMaxTime"
DELAY_TIME_LIMIT_MINUTES = "1"
EOF

./emissary server -a 2 -c "$DEMO_CONFIG" > "$GATING_LOG" 2>&1 &
SERVER_PID=$!
READY=false
for _ in $(seq 1 120); do
    if curl -sf http://localhost:8001/api/health >/dev/null 2>&1; then
        READY=true
        break
    fi
    if ! kill -0 "$SERVER_PID" 2>/dev/null; then
        echo "Server exited early during gating check; see $GATING_LOG" >&2
        tail -50 "$GATING_LOG" >&2 || true
        exit 1
    fi
    sleep 1
done
if [[ "$READY" != "true" ]]; then
    echo "Server did not become ready during gating check; see $GATING_LOG" >&2
    tail -80 "$GATING_LOG" >&2 || true
    exit 1
fi

if ! grep -q 'Terminating action.*Exit.*disabled' "$GATING_LOG"; then
    echo "FAILED: terminating action was not gated" >&2
    echo "--- gating log tail ---" >&2
    tail -80 "$GATING_LOG" >&2 || true
    exit 1
fi
if ! kill -0 "$SERVER_PID" 2>/dev/null; then
    echo "FAILED: server exited during terminating action gating check" >&2
    exit 1
fi

echo "PASSED: terminating action was gated and the server stayed up"
