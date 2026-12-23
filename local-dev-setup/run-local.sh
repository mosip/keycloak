#!/usr/bin/env bash
# Local Keycloak 26. Postgres in Compose. Provider jar is built on the host.
#
#   bash run-local.sh up | run | start | init | migrate | smoke | test | stop | wipe | status | logs | help
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
COMPOSE_DIR="$SCRIPT_DIR/deps"
COMPOSE=(docker compose --project-directory "$COMPOSE_DIR")
JAR="$REPO_ROOT/keycloak-providers/target/mosip-keycloak-providers.jar"
MIGRATE_JSON="$SCRIPT_DIR/.local/export/mosip-realm.json"
BASE="http://127.0.0.1:8180/auth"
READY="$BASE/realms/master"

log() { printf '%s\n' "$*"; }
info() { printf '[INFO] %s\n' "$*"; }
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }

need_cmd() { command -v "$1" >/dev/null 2>&1 || die "Required command not found: $1"; }

wait_ready() {
  local i
  info "Waiting for $READY"
  for i in $(seq 1 90); do
    if curl -fsS "$READY" >/dev/null 2>&1; then
      info "Keycloak is up"
      return 0
    fi
    sleep 4
  done
  die "Keycloak did not become ready. Check: bash run-local.sh logs"
}

require_jar() {
  [[ -f "$JAR" ]] || die "Missing $JAR — run: bash run-local.sh rebuild"
}

cmd_up() {
  need_cmd docker
  info "Starting Postgres :5456"
  "${COMPOSE[@]}" up -d postgres
}

cmd_rebuild() {
  need_cmd mvn
  info "Packaging keycloak-providers"
  mvn -B -f "$REPO_ROOT/keycloak-providers/pom.xml" -DskipTests package
}

cmd_start() {
  need_cmd docker
  require_jar
  "${COMPOSE[@]}" up -d postgres keycloak
  wait_ready
  show_urls
}

cmd_run() {
  cmd_rebuild
  cmd_start
}

cmd_init() {
  need_cmd docker
  wait_ready
  info "Creating the mosip realm (captcha keys are local placeholders)"
  docker run --rm --network keycloak-local_default \
    -v "$REPO_ROOT/keycloak-init/keycloak_init.py:/opt/init/keycloak_init.py:ro" \
    -v "$SCRIPT_DIR/input.yaml:/opt/init/input.yaml:ro" \
    python:3.11-slim \
    sh -c "pip install -q 'python-keycloak==0.26.1' 'PyYAML==6.0.1' && env ctk-captcha-site-key=local-site-key ctk-captcha-secret-key=local-secret ctk-captcha-use-recaptcha-net=false python /opt/init/keycloak_init.py 'http://keycloak:8080/auth/' admin admin /opt/init/input.yaml"
  show_urls
}

cmd_smoke() {
  need_cmd curl
  curl -fsS "$READY" >/dev/null
  log "OK $READY"
  show_urls
}

cmd_test() {
  need_cmd docker
  wait_ready
  docker run --rm --network keycloak-local_default \
    -v "$SCRIPT_DIR/apitest.py:/opt/apitest.py:ro" \
    python:3.11-slim \
    python /opt/apitest.py http://keycloak:8080/auth/ admin admin
}

show_urls() {
  cat <<EOF

Open in a browser:
  Admin console    http://localhost:8180/auth/admin/
  Sign in          admin / admin
  MOSIP console    http://localhost:8180/auth/admin/mosip/console/    after init or migrate
  Account page     http://localhost:8180/auth/realms/mosip/account/   after init or migrate
  16 data          see migration.md  (bash run-local.sh migrate)
Captcha keys are local placeholders, so a Google check will not pass.
EOF
}

require_migrate_json() {
  [[ -f "$MIGRATE_JSON" ]] || die "Missing $MIGRATE_JSON — decrypt the 16.1.1 bundle and copy export/mosip-realm.json there. See migration.md"
}

migrate_py() {
  docker run --rm --network keycloak-local_default \
    -v "$SCRIPT_DIR/migrate.py:/opt/migrate.py:ro" \
    -v "$MIGRATE_JSON:/data/mosip-realm.json:ro" \
    python:3.11-slim \
    python /opt/migrate.py "$@"
}

cmd_migrate() {
  need_cmd docker
  require_migrate_json
  [[ -f "$JAR" ]] || cmd_rebuild
  info "Wiping local volumes, then importing mosip-realm.json into Keycloak 26"
  cmd_wipe
  cmd_start
  migrate_py all http://keycloak:8080/auth/ admin admin /data/mosip-realm.json
}

cmd_migrate_import() {
  need_cmd docker
  require_migrate_json
  wait_ready
  migrate_py import http://keycloak:8080/auth/ admin admin /data/mosip-realm.json
}

cmd_migrate_repair() {
  need_cmd docker
  wait_ready
  docker run --rm --network keycloak-local_default \
    -v "$SCRIPT_DIR/migrate.py:/opt/migrate.py:ro" \
    python:3.11-slim \
    python /opt/migrate.py repair http://keycloak:8080/auth/ admin admin
}

cmd_migrate_verify() {
  need_cmd docker
  wait_ready
  docker run --rm --network keycloak-local_default \
    -v "$SCRIPT_DIR/migrate.py:/opt/migrate.py:ro" \
    python:3.11-slim \
    python /opt/migrate.py verify http://keycloak:8080/auth/ admin admin
  show_urls
}

cmd_stop() { "${COMPOSE[@]}" stop; }
cmd_wipe() { "${COMPOSE[@]}" down -v; }
cmd_status() { "${COMPOSE[@]}" ps; }
cmd_logs() { "${COMPOSE[@]}" logs -f "${1:-}"; }

usage() {
  cat <<EOF
bash run-local.sh <command>

  up        Start Postgres only (:5456)
  rebuild   mvn package keycloak-providers
  run       rebuild + start Keycloak
  start     Start Keycloak with the existing jar
  init      Provision an empty mosip realm (not imported 16 data)
  migrate   Wipe, start 26, import .local/export/mosip-realm.json, repair, verify
  migrate-import  Import mosip JSON only (Keycloak already running)
  migrate-repair  26 user-profile / session_state / basic / PMS action
  migrate-verify  Count users/clients and print local URLs
  smoke     GET /auth/realms/master
  test      API checks (themes, discovery, token, providers)
  stop      Stop containers, keep data
  wipe      compose down -v (deletes the local realm database)
  status    docker compose ps
  logs      follow Keycloak and Postgres logs
EOF
  show_urls
}

main() {
  local cmd="${1:-help}"
  shift || true
  case "$cmd" in
    up) cmd_up ;;
    rebuild) cmd_rebuild ;;
    run) cmd_run ;;
    start) cmd_start ;;
    init) cmd_init ;;
    migrate) cmd_migrate ;;
    migrate-import) cmd_migrate_import ;;
    migrate-repair) cmd_migrate_repair ;;
    migrate-verify) cmd_migrate_verify ;;
    smoke) cmd_smoke ;;
    test|apitest) cmd_test ;;
    stop) cmd_stop ;;
    wipe) cmd_wipe ;;
    status) cmd_status ;;
    logs) cmd_logs "${1:-}" ;;
    help|-h|--help) usage ;;
    *) die "unknown command '$cmd'" ;;
  esac
}

main "$@"
