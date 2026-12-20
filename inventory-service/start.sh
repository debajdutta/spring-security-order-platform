#!/usr/bin/env bash
# Start inventory-service locally: run the tests, then start the app (https://localhost:8082, mutual TLS).
# Usage: ./start.sh            (tests + run)
#        ./start.sh --skip-tests
set -euo pipefail

cd "$(dirname "$0")"   # run from the project folder, wherever it is cloned

# DB credentials for inventory-service's own database (inventory_db) live in .env.local (git-ignored).
# First time: cp .env.example .env.local and fill in your values.
if [[ -f .env.local ]]; then
  set -a; source .env.local; set +a
fi
: "${INVENTORY_DB_PASSWORD:?INVENTORY_DB_PASSWORD not set - add it to .env.local}"

# HTTPS with mutual TLS: this service's certificate and the platform CA (phase 7.2).
CERTS_DIR="${CERTS_DIR:-../certs/dev}"
for FILE in inventory-service.crt inventory-service.key ca.crt; do
  [[ -f "${CERTS_DIR}/${FILE}" ]] || { echo "${CERTS_DIR}/${FILE} not found: run ../certs/generate-dev-certs.sh first"; exit 1; }
done

# Callers' tokens come from the auth-server (http://localhost:9000 by default; override with AUTH_ISSUER_URI).
# It needn't be running for this service to start: its keys are fetched on the first token.

# Stop a previous run of this app still holding the port (only if it is a Java process).
PORT="${SERVER_PORT:-8082}"
PIDS="$(lsof -ti "tcp:${PORT}" -sTCP:LISTEN 2>/dev/null || true)"
for PID in $PIDS; do
  CMD="$(ps -p "$PID" -o command= 2>/dev/null || true)"
  if [[ "$CMD" == *java* ]]; then
    echo "Port ${PORT} is used by a previous Java run (PID ${PID}); stopping it..."
    kill "$PID" 2>/dev/null || true
    for _ in {1..10}; do kill -0 "$PID" 2>/dev/null || break; sleep 1; done
    kill -0 "$PID" 2>/dev/null && { echo "Still running, forcing stop."; kill -9 "$PID" 2>/dev/null || true; }
  else
    echo "Port ${PORT} is used by a non-Java process (PID ${PID}): ${CMD}"
    echo "Not stopping it automatically. Free the port or set SERVER_PORT to another value."
    exit 1
  fi
done

if [[ "${1:-}" != "--skip-tests" ]]; then
  ./mvnw test   # in-memory H2, no MySQL needed; stops here if any test fails (set -e)
fi
./mvnw spring-boot:run
