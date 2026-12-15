#!/usr/bin/env bash
# Create the RSA key pair that signs auth-server's tokens, in a PKCS12 keystore (git-ignored).
# Usage: ./scripts/create-signing-key.sh
#
# - Writes secrets/signing-key.p12 (alias auth-server-signing, RSA 2048), readable by you only.
# - Generates a random keystore password and adds SIGNING_KEYSTORE / SIGNING_KEYSTORE_PASSWORD to .env.local
#   (unless they are already there). The password is not printed.
# - Refuses to replace an existing keystore: a new key means tokens signed with the old one stop verifying.
set -euo pipefail

cd "$(dirname "$0")/.."   # the auth-server folder

KEYSTORE="secrets/signing-key.p12"
ALIAS="auth-server-signing"
KEYTOOL="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"

command -v "$KEYTOOL" >/dev/null || { echo "keytool not found: install a JDK or set JAVA_HOME."; exit 1; }

if [[ -e "$KEYSTORE" ]]; then
  echo "$KEYSTORE already exists; not replacing it (tokens signed with it would stop verifying)."
  echo "To start over on purpose, delete it and run this script again."
  exit 1
fi

if [[ -f .env.local ]] && grep -q '^SIGNING_KEYSTORE_PASSWORD=' .env.local; then
  set -a; source .env.local; set +a   # reuse the password already in .env.local
  ADD_TO_ENV=false
else
  SIGNING_KEYSTORE_PASSWORD="$(openssl rand -base64 24 | tr -d '/+=')"
  ADD_TO_ENV=true
fi
export SIGNING_KEYSTORE_PASSWORD

mkdir -p secrets
chmod 700 secrets
# :env makes keytool read the password from the environment, so it never appears in the process list
"$KEYTOOL" -genkeypair -alias "$ALIAS" -keyalg RSA -keysize 2048 -validity 3650 \
  -dname "CN=auth-server token signing" \
  -storetype PKCS12 -keystore "$KEYSTORE" -storepass:env SIGNING_KEYSTORE_PASSWORD
chmod 600 "$KEYSTORE"
echo "Created $KEYSTORE (alias $ALIAS)."

if [[ "$ADD_TO_ENV" == true ]]; then
  {
    echo ""
    echo "# Token signing key (created by scripts/create-signing-key.sh)"
    echo "SIGNING_KEYSTORE=$KEYSTORE"
    echo "SIGNING_KEYSTORE_PASSWORD='$SIGNING_KEYSTORE_PASSWORD'"
  } >> .env.local
  chmod 600 .env.local
  echo "Added SIGNING_KEYSTORE and SIGNING_KEYSTORE_PASSWORD to .env.local (password not shown)."
elif ! grep -q '^SIGNING_KEYSTORE=' .env.local; then
  echo "SIGNING_KEYSTORE=$KEYSTORE" >> .env.local
  echo "Added SIGNING_KEYSTORE to .env.local."
fi
echo "Start the server with ./start.sh: the log shows 'Signing key loaded from keystore (kid=...)'."
