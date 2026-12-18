#!/usr/bin/env bash
# Generates an Internal Root CA and TLS 1.3 Server Certificate for Closed-LAN DM-B deployments (DEC-12).
# Complies with strict X.509 v3 trust stores (CA:TRUE, serverAuth EKU, LAN IP SAN, <=398 day leaf validity, chmod 600 keys).
set -euo pipefail

OUT_DIR="${1:-./certs}"
HOST_NAME="${2:-qms.local}"
LAN_IP="${3:-127.0.0.1}"
mkdir -p "$OUT_DIR"

umask 077

cat > "$OUT_DIR/ca.ext" <<EOF
[req]
distinguished_name = dn
x509_extensions = v3_ca
prompt = no

[dn]
CN = oneQMS Internal Root CA
O = oneQMS

[v3_ca]
subjectKeyIdentifier = hash
authorityKeyIdentifier = keyid:always,issuer
basicConstraints = critical, CA:TRUE, pathlen:0
keyUsage = critical, digitalSignature, cRLSign, keyCertSign
EOF

openssl genrsa -out "$OUT_DIR/oneqms-root-ca.key" 4096
chmod 600 "$OUT_DIR/oneqms-root-ca.key"
openssl req -x509 -new -nodes -key "$OUT_DIR/oneqms-root-ca.key" -sha256 -days 3650 \
  -config "$OUT_DIR/ca.ext" -out "$OUT_DIR/oneqms-root-ca.crt"

openssl genrsa -out "$OUT_DIR/server.key" 2048
chmod 600 "$OUT_DIR/server.key"
openssl req -new -key "$OUT_DIR/server.key" -subj "/CN=${HOST_NAME}" -out "$OUT_DIR/server.csr"

SAN_LINE="DNS:${HOST_NAME},DNS:localhost,IP:127.0.0.1"
if [[ "${LAN_IP}" != "127.0.0.1" && -n "${LAN_IP}" ]]; then
  SAN_LINE="${SAN_LINE},IP:${LAN_IP}"
fi

cat > "$OUT_DIR/server.ext" <<EOF
authorityKeyIdentifier=keyid,issuer
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
subjectAltName=${SAN_LINE}
EOF

# Leaf validity 397 days (< 398-day Apple/Chrome TLS requirement)
openssl x509 -req -in "$OUT_DIR/server.csr" -CA "$OUT_DIR/oneqms-root-ca.crt" \
  -CAkey "$OUT_DIR/oneqms-root-ca.key" -CAcreateserial -out "$OUT_DIR/server.crt" \
  -days 397 -sha256 -extfile "$OUT_DIR/server.ext"

chmod 644 "$OUT_DIR/oneqms-root-ca.crt" "$OUT_DIR/server.crt"
rm -f "$OUT_DIR/server.csr" "$OUT_DIR/ca.ext" "$OUT_DIR/server.ext"

echo "Generated Internal Root CA and TLS 1.3 leaf certificate (397d) for ${HOST_NAME} (${LAN_IP}) in ${OUT_DIR}"
