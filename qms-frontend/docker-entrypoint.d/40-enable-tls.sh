#!/bin/sh
# Enables TLS 1.3 on port 8443 automatically whenever /etc/nginx/certs/server.crt & server.key are mounted (DEC-12).
set -eu

CERT="/etc/nginx/certs/server.crt"
KEY="/etc/nginx/certs/server.key"
TLS_CONF="/etc/nginx/conf.d/tls-8443.conf"

if [ -f "${CERT}" ] && [ -f "${KEY}" ]; then
  cat > "${TLS_CONF}" <<EOF
server {
    listen 8443 ssl;
    http2 on;
    server_name _;

    ssl_certificate     ${CERT};
    ssl_certificate_key ${KEY};
    ssl_protocols       TLSv1.3 TLSv1.2;
    ssl_prefer_server_ciphers on;

    include /etc/nginx/conf.d/oneqms-locations.inc;
}
EOF
  echo "oneQMS Nginx: TLS 1.3 enabled on port 8443 using ${CERT}"
else
  rm -f "${TLS_CONF}"
  echo "oneQMS Nginx: No TLS certificate mounted at ${CERT}; serving HTTP on port 8080 only."
fi
