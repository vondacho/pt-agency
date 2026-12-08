#!/usr/bin/env bash
# Starts the participant booking stack in dev mode, each service with its own PostgreSQL database (Dev Services):
#   pta-customer :8082   pta-shopping :8083   pta-booking :8080   pta-invoicing :8084   pta-www :8081 (+ Keycloak :8180)
#   pta-backoffice :8085   pta-tenant :8086 (the businesses, registered from instances/ at its start)
#   pta-workspace :8087 (the coaches)   pta-console :8088 (the platform's operator)   pta-training :8089 (exercises)
#   GreenMail (the dev SMTP server Keycloak sends its e-mails to: SMTP :3025, read them on :8090)
# Logs go to <module>/target/dev.log; Ctrl-C stops everything.
# Online payment needs Stripe test keys in pta-invoicing/.env (see pta-invoicing/README.md); without them, the shop
# only offers requests confirmed by the coach.
#
# Needs Docker (Dev Services). With Rancher Desktop, if /var/run/docker.sock is not available:
#   DOCKER_HOST=unix://$HOME/.rd/docker.sock scripts/dev-all.sh
#
# Every business's site, on one pta-www: http://<slug>.localhost:8081 (e.g. luisa-castaneda; http://localhost:8081 is
# the first one's, francois-marques), each with its brand from pta-tenant; its back office likewise on :8085, its coach
# workspace on :8087.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
pids=()

stop() {
  echo "Stopping..."
  for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
  wait 2>/dev/null || true
}
trap stop EXIT INT TERM

start() {
  local module=$1 debug=$2
  shift 2
  mkdir -p "$root/$module/target"
  echo "Starting $module (debug port $debug), log: $module/target/dev.log"
  (cd "$root/$module" && exec mvn -B quarkus:dev -Ddebug="$debug" -Dquarkus.console.enabled=false "$@" \
      > "$root/$module/target/dev.log" 2>&1) &
  pids+=($!)
}

wait_for() {
  local name=$1 url=$2
  # --fail: an error answer (e.g. a service started without its database) is not "up"; the probes read François
  # Marques' seeded records, in his business (the fronts ignore the header)
  if curl -sf -o /dev/null -H "X-PTA-Tenant: francois-marques" --retry 120 --retry-delay 2 --retry-connrefused --retry-all-errors "$url"; then
    echo "$name is up: $url"
  else
    echo "$name did not start, see its target/dev.log" >&2
    exit 1
  fi
}

# GreenMail: Keycloak (in its container) sends the sign-up and password e-mails to host.docker.internal:3025
greenmail_version=2.1.15
greenmail_jar="$root/pta-auth/target/greenmail-standalone.jar"
if [ ! -f "$greenmail_jar" ]; then
  mkdir -p "$root/pta-auth/target"
  mvn -B -q dependency:copy -Dartifact="com.icegreen:greenmail-standalone:$greenmail_version" \
    -DoutputDirectory="$root/pta-auth/target" -Dmdep.stripVersion=true
fi
echo "Starting GreenMail, log: pta-auth/target/greenmail.log"
(exec java -Dgreenmail.setup.test.smtp -Dgreenmail.hostname=0.0.0.0 -Dgreenmail.auth.disabled \
  -Dgreenmail.api.hostname=0.0.0.0 -Dgreenmail.api.port=8090 -jar "$greenmail_jar" \
  > "$root/pta-auth/target/greenmail.log" 2>&1) &
pids+=($!)
wait_for GreenMail http://localhost:8090/api/service/readiness

# pta-booking and pta-invoicing need pta-customer and pta-shopping; pta-www needs them all.
# pta-customer first, alone: its Dev Services start the RabbitMQ broker the other services then find and share
# (started together, each would start a broker of its own and their messages would not meet)
start pta-customer 5006
wait_for pta-customer http://localhost:8082/customers/20000000-0000-0000-0000-00000000000a
start pta-shopping 5007
start pta-booking 5005
start pta-invoicing 5010
start pta-tenant 5011
start pta-training 5014
start pta-www 5008

# readiness probed on seeded records (health endpoints live on the management ports)
wait_for pta-shopping http://localhost:8083/articles/50000000-0000-0000-0000-000000000001
wait_for pta-booking http://localhost:8080/sessions
wait_for pta-invoicing http://localhost:8084/checkouts/availability
wait_for pta-tenant http://localhost:8086/tenants/by-host/localhost
wait_for pta-training http://localhost:8089/platform/vocabulary
wait_for pta-www http://localhost:8081/api/me
# only once pta-www is up: pta-backoffice then finds and shares the Keycloak that pta-www started (and its realm);
# started together, both would start a Keycloak on :8180 and one would fail
start pta-backoffice 5009
# anonymous: redirected to the sign-in (302), which counts as up
wait_for pta-backoffice http://localhost:8085/api/me
start pta-workspace 5012
wait_for pta-workspace http://localhost:8087/api/me
start pta-console 5013
wait_for pta-console http://localhost:8088/api/me

echo
echo "Open http://francois-marques.localhost:8081 (or http://localhost:8081) and sign in as alice (has a pass), bob (no"
echo "subscription) or carol (account not linked); Luisa's Zumba site: http://luisa-castaneda.localhost:8081."
echo "Back offices: http://francois-marques.localhost:8085, http://luisa-castaneda.localhost:8085; sign in as dana (staff)."
echo "Coach workspaces: http://<slug>.localhost:8087; sign in as lea (coaches for both), marco (François) or luisa."
echo "Owners (payments, back office): francois, luisa. The platform's console: http://localhost:8088; sign in as olga."
echo "E-mails sent by Keycloak (sign-up, password): http://localhost:8090 (GreenMail; API /api/user/<e-mail>/messages/INBOX/)."
echo "Test credentials: pta-auth/realm/dev/pta-realm.json"
wait
