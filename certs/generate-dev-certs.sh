#!/usr/bin/env bash
# Local development CA and one certificate per workload: for mutual TLS between order-service and
# inventory-service, and the gateway's identity towards Microsoft Entra ID. Everything goes to certs/dev/ (git-ignored); private keys get file mode 600.
#
#   ./certs/generate-dev-certs.sh            create what is missing (existing files are kept)
#   ./certs/generate-dev-certs.sh --force    delete certs/dev/ and create everything again (new CA)
#
# What it creates (PEM files, no passwords; EC P-256 keys unless noted):
#   ca.crt / ca.key                        "order-platform dev CA", valid 2 years. Signs the certificates below.
#                                          Both services trust ONLY this CA for their mutual-TLS connection.
#   inventory-service.crt / .key           server certificate (extendedKeyUsage serverAuth), valid 1 year,
#                                          names: localhost, inventory-service, 127.0.0.1
#   order-service.crt / .key               client certificate (clientAuth), CN=order-service, valid 1 year,
#                                          SAN URI spiffe://order-platform.local/order-service (workload ID format
#                                          used by service meshes; inventory-service reads the CN)
#   postman.crt / .key                     client certificate (clientAuth), CN=postman: for trying the API by hand
#                                          (allowed by inventory-service's development config only)
#   gateway.crt / .key                     client certificate (clientAuth), CN=gateway, valid 1 year, RSA 3072 key:
#                                          the gateway signs its sign-in requests to Entra with this key instead of
#                                          sending a client secret (infra/entra uploads gateway.crt; Entra app
#                                          credentials are RSA keys)
#
# A development CA only: never use these files outside your machine. In production the certificates come from
# the organisation's PKI or a service mesh, and are rotated automatically.
set -euo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)/dev"
CA_DAYS=730
LEAF_DAYS=365

if [[ "${1:-}" == "--force" ]]; then
  rm -rf "$DIR"
fi
mkdir -p "$DIR"
umask 077                                # new keys readable by you only
command -v openssl >/dev/null || { echo "openssl not found"; exit 1; }

# A private key, PKCS#8 PEM ("BEGIN PRIVATE KEY"); these commands work with OpenSSL and macOS LibreSSL alike.
# new_key <file> [rsa]: EC P-256 by default, RSA 3072 with "rsa".
new_key() {
  if [[ "${2:-}" == "rsa" ]]; then
    openssl genrsa 3072 2>/dev/null | openssl pkcs8 -topk8 -nocrypt -out "$1"
  else
    openssl ecparam -name prime256v1 -genkey -noout | openssl pkcs8 -topk8 -nocrypt -out "$1"
  fi
  chmod 600 "$1"
}

if [[ ! -f "$DIR/ca.crt" ]]; then
  new_key "$DIR/ca.key"
  openssl req -x509 -new -sha256 -days "$CA_DAYS" -key "$DIR/ca.key" -subj "/CN=order-platform dev CA" \
    -out "$DIR/ca.crt" -config <(cat <<'EOF'
[req]
distinguished_name = dn
x509_extensions = ca
[dn]
[ca]
basicConstraints = critical, CA:true, pathlen:0
keyUsage = critical, keyCertSign, cRLSign
subjectKeyIdentifier = hash
EOF
)
  echo "Created the dev CA: $DIR/ca.crt"
fi

# issue <name> <extendedKeyUsage> <subjectAltName> [rsa]
issue() {
  local name="$1" eku="$2" san="$3" keytype="${4:-}"
  [[ -f "$DIR/$name.crt" ]] && { echo "Exists, kept: $name.crt (use --force to recreate everything)"; return; }
  new_key "$DIR/$name.key" "$keytype"
  openssl req -new -sha256 -key "$DIR/$name.key" -subj "/CN=$name" -out "$DIR/$name.csr"
  openssl x509 -req -sha256 -days "$LEAF_DAYS" -in "$DIR/$name.csr" \
    -CA "$DIR/ca.crt" -CAkey "$DIR/ca.key" -CAcreateserial -CAserial "$DIR/ca.srl" \
    -out "$DIR/$name.crt" -extensions leaf -extfile <(cat <<EOF
[leaf]
basicConstraints = critical, CA:false
keyUsage = critical, digitalSignature
extendedKeyUsage = $eku
subjectAltName = $san
authorityKeyIdentifier = keyid
EOF
)
  rm -f "$DIR/$name.csr"
  echo "Created $name.crt"
}

issue inventory-service serverAuth "DNS:localhost, DNS:inventory-service, IP:127.0.0.1"
issue order-service     clientAuth "URI:spiffe://order-platform.local/order-service"
issue postman           clientAuth "URI:spiffe://order-platform.local/postman"
issue gateway           clientAuth "URI:spiffe://order-platform.local/gateway" rsa
chmod 644 "$DIR"/*.crt

echo
echo "Certificates in $DIR:"
for name in inventory-service order-service postman gateway; do
  openssl verify -CAfile "$DIR/ca.crt" "$DIR/$name.crt" >/dev/null \
    || { echo "  $name.crt does NOT verify against ca.crt"; exit 1; }
  printf '  %-22s %s, expires %s\n' "$name.crt" \
    "$(openssl x509 -in "$DIR/$name.crt" -noout -subject | sed 's/^subject= *//')" \
    "$(openssl x509 -in "$DIR/$name.crt" -noout -enddate | cut -d= -f2)"
done
echo "All verify against ca.crt. Private keys (*.key) stay on this machine: certs/dev/ is git-ignored."
