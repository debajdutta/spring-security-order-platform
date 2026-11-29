#!/usr/bin/env bash
# Start order-service locally: run the tests, then start the app.
# Usage: ./start.sh            (tests + run)
#        ./start.sh --skip-tests
set -euo pipefail

cd "$(dirname "$0")"   # run from the project folder, wherever it is cloned

# DB credentials live in .env.local (git-ignored), not in this script.
# First time: cp .env.example .env.local and fill in your values.
if [[ -f .env.local ]]; then
  set -a; source .env.local; set +a
fi
: "${DB_USERNAME:?DB_USERNAME not set - add it to .env.local}"
: "${DB_PASSWORD:?DB_PASSWORD not set - add it to .env.local}"

# Password given to the demo users paige, penn, ada and noah when they are first created in the
# database (phase 2). Local development only: override it in .env.local with APP_USER_PASSWORD='...'.
export APP_USER_PASSWORD="${APP_USER_PASSWORD:-password}"

# Stop a previous run of this app still holding the port (only if it is a Java process).
PORT="${SERVER_PORT:-8080}"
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
  ./mvnw test        # stops here if any test fails (set -e)
fi
./mvnw spring-boot:run
