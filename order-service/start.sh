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

# Mutual TLS to inventory-service: order-service's client certificate and the platform CA (phase 7.2).
CERTS_DIR="${CERTS_DIR:-../certs/dev}"
for FILE in order-service.crt order-service.key ca.crt; do
  [[ -f "${CERTS_DIR}/${FILE}" ]] || { echo "${CERTS_DIR}/${FILE} not found: run ../certs/generate-dev-certs.sh first"; exit 1; }
done

# Users sign in at the authorization server (auth-server, http://localhost:9000 by default;
# override with AUTH_ISSUER_URI). Start it before calling the API with a token.
#
# One profile per token issuer: auth-server (the default), entra, or both: SPRING_PROFILES_ACTIVE=auth-server,entra.
# For entra, the tenant-specific values (ENTRA_ISSUER_URI, ENTRA_API_CLIENT_ID) come from the file Terraform writes
# in infra/entra (git-ignored).
if [[ ",${SPRING_PROFILES_ACTIVE:-}," == *,entra,* ]]; then
  ENTRA_ENV="../infra/entra/generated/entra.env"
  if [[ ! -f "$ENTRA_ENV" ]]; then
    echo "Profile entra needs $ENTRA_ENV: run 'terraform apply' in infra/entra first (see infra/entra/README.md)."
    exit 1
  fi
  set -a; source "$ENTRA_ENV"; set +a
  echo "Profile entra: trusting tokens from ${ENTRA_ISSUER_URI}"
fi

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
  # Tests choose their own profiles: don't pass this run's SPRING_PROFILES_ACTIVE (e.g. entra) to them
  env -u SPRING_PROFILES_ACTIVE ./mvnw test   # stops here if any test fails (set -e)
fi
./mvnw spring-boot:run
