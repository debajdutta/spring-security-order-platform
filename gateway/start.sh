#!/usr/bin/env bash
# Start the gateway locally: run the tests, then start the app (http://localhost:8081).
# Usage: ./start.sh            (tests + run)
#        ./start.sh --skip-tests
#        SPRING_PROFILES_ACTIVE=entra ./start.sh --skip-tests   (sign-in at the gateway, see README "Sign-in")
set -euo pipefail

cd "$(dirname "$0")"   # run from the project folder, wherever it is cloned

# Routes /api/** to order-service (http://localhost:8080 by default; override with ORDER_SERVICE_URL).
# order-service needn't be running for the gateway to start: calls answer 503 until it is.

# Profile entra: sign-in at the gateway (BFF). The tenant-specific values come from the file Terraform writes in
# infra/entra (git-ignored); the gateway's certificate from certs/generate-dev-certs.sh.
if [[ ",${SPRING_PROFILES_ACTIVE:-}," == *,entra,* ]]; then
  ENTRA_ENV="../infra/entra/generated/entra.env"
  if [[ ! -f "$ENTRA_ENV" ]]; then
    echo "Profile entra needs $ENTRA_ENV: run 'terraform apply' in infra/entra first (see infra/entra/README.md)."
    exit 1
  fi
  if [[ ! -f "${CERTS_DIR:-../certs/dev}/gateway.key" ]]; then
    echo "Profile entra needs the gateway's certificate: run ../certs/generate-dev-certs.sh, then terraform apply in infra/entra."
    exit 1
  fi
  set -a; source "$ENTRA_ENV"; set +a
  if [[ -z "${ENTRA_GATEWAY_CLIENT_ID:-}" ]]; then
    echo "$ENTRA_ENV has no ENTRA_GATEWAY_CLIENT_ID: run 'terraform apply' in infra/entra again (it adds the gateway)."
    exit 1
  fi
  echo "Profile entra: sign-in at http://localhost:${SERVER_PORT:-8081}/oauth2/authorization/entra (${ENTRA_ISSUER_URI})"
fi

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
  # Stand-ins for order-service and Entra in the tests; nothing else needs to run. Tests choose their own profiles.
  env -u SPRING_PROFILES_ACTIVE ./mvnw test
fi
./mvnw spring-boot:run
