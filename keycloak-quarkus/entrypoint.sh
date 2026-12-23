#!/bin/sh
# Accept the Bitnami KEYCLOAK_* names existing charts and scripts already set.
set -eu

map() {
  current="$1"
  legacy="$2"
  eval "current_value=\${$current-}"
  eval "legacy_value=\${$legacy-}"
  if [ -z "$current_value" ] && [ -n "$legacy_value" ]; then
    export "$current=$legacy_value"
  fi
}

map KC_BOOTSTRAP_ADMIN_USERNAME KEYCLOAK_ADMIN_USER
map KC_BOOTSTRAP_ADMIN_PASSWORD KEYCLOAK_ADMIN_PASSWORD
map KC_DB_URL_HOST KEYCLOAK_DATABASE_HOST
map KC_DB_URL_PORT KEYCLOAK_DATABASE_PORT
map KC_DB_URL_DATABASE KEYCLOAK_DATABASE_NAME
map KC_DB_USERNAME KEYCLOAK_DATABASE_USER
map KC_DB_PASSWORD KEYCLOAK_DATABASE_PASSWORD
map KC_HTTP_PORT KEYCLOAK_HTTP_PORT
map KC_HOSTNAME KEYCLOAK_HOSTNAME

# Cluster must set KEYCLOAK_HOSTNAME / KC_HOSTNAME. Do not turn hostname-strict
# off when it is missing (Host / X-Forwarded-Host would mint issuer and reset URLs).
# Laptop Compose sets KC_HOSTNAME_STRICT=false itself.
if [ "${KEYCLOAK_PROXY_ADDRESS_FORWARDING:-}" = "true" ] && [ -z "${KC_PROXY_HEADERS:-}" ]; then
  export KC_PROXY_HEADERS=xforwarded
fi
if [ -z "${KC_HTTP_ENABLED:-}" ]; then
  export KC_HTTP_ENABLED=true
fi

if [ "$#" -eq 0 ]; then
  set -- start --optimized
fi
exec /opt/keycloak/bin/kc.sh "$@"
