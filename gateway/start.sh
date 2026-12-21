#!/usr/bin/env bash
# Start the gateway locally: run the tests, then start the app (http://localhost:8081).
# Usage: ./start.sh            (tests + run)
#        ./start.sh --skip-tests
set -euo pipefail

cd "$(dirname "$0")"   # run from the project folder, wherever it is cloned

# Routes /api/** to order-service (http://localhost:8080 by default; override with ORDER_SERVICE_URL).
# order-service needn't be running for the gateway to start: calls answer 503 until it is.

# Stop a previous run of this app still holding the port (only if it is a Java process).
PORT="${SERVER_PORT:-8081}"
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
  ./mvnw test   # a stand-in order-service in the tests; nothing else needs to run
fi
./mvnw spring-boot:run
