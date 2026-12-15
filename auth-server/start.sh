#!/usr/bin/env bash
# Start auth-server locally: run the tests, then start the app.
# Usage: ./start.sh            (tests + run)
#        ./start.sh --skip-tests
set -euo pipefail

cd "$(dirname "$0")"   # run from the project folder, wherever it is cloned

# DB credentials for the auth-server's own database (auth_db) live in .env.local (git-ignored), not in this script.
# First time: cp .env.example .env.local and fill in your values.
if [[ -f .env.local ]]; then
  set -a; source .env.local; set +a
fi
: "${AUTH_DB_PASSWORD:?AUTH_DB_PASSWORD not set - add it to .env.local}"

# The key that signs tokens (git-ignored keystore). Without it, tokens stop verifying after every restart.
if [[ -n "${SIGNING_KEYSTORE:-}" && ! -f "${SIGNING_KEYSTORE}" ]]; then
  echo "SIGNING_KEYSTORE is set to ${SIGNING_KEYSTORE}, but the file does not exist."
  echo "Create it with ./scripts/create-signing-key.sh (or remove SIGNING_KEYSTORE from .env.local)."
  exit 1
fi
if [[ -z "${SIGNING_KEYSTORE:-}" ]]; then
  echo "Note: no SIGNING_KEYSTORE in .env.local: tokens won't survive a restart. Create one: ./scripts/create-signing-key.sh"
fi

# Stop a previous run of this app still holding the port (only if it is a Java process).
PORT="${SERVER_PORT:-9000}"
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
