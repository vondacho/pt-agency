#!/usr/bin/env bash
# Starts the participant booking stack in dev mode. Its infrastructure comes from Quarkus' Compose Dev Services
# (compose-devservices.yml, Compose project pta-dev, started by pta-customer, the first service up, and shared by the
# others): PostgreSQL (one database, a schema per service), NATS :4222 (JetStream, pta-booking's events; monitoring
# :8222), Zitadel :8180 (the sign-in, set up from pta-auth/zitadel/setup/dev.json).
#   GreenMail (the dev SMTP server Zitadel sends its e-mails to: SMTP :3025,
#   read them on :8090)
#   pta-customer :8082   pta-shopping :8083   pta-booking :8080   pta-invoicing :8084   pta-tenant :8086 (the businesses,
#   registered from its dev-instances/ and from .instances/ at its start)   pta-training :8089 (exercises)
#   the portals (Node, each in front of its Angular dev server): pta-customers-portal :8081 (ng :4200),
#   pta-backoffice-portal :8085 (:4201), pta-coaches-portal :8087 (:4202), pta-admin-portal :8088 (the platform's
#   operator, :4203)
# Logs go to <module>/target/dev.log (a portal's: <portal>/dev.log); Ctrl-C stops everything.
# Online payment needs Stripe test keys in pta-invoicing/.env (see pta-invoicing/README.md); without them, the shop
# only offers requests confirmed by the coach.
#
# Needs Docker with Compose v2 (Dev Services) and Node 24 (see .nvmrc; e.g. nvm use). With Rancher Desktop, if /var/run/docker.sock is not available:
#   DOCKER_HOST=unix://$HOME/.rd/docker.sock scripts/dev-all.sh
#
# PTA_PORTALS_BUILT=true: the portals serve their pages built once, without the Angular dev servers (4 GB less; no live
# reload). For pta-journeys.
#
# Every business's site, on one pta-customers-portal: http://<slug>.localhost:8081 (e.g. lucia-nunez;
# http://localhost:8081 is the first one's, fabien-gerard), each with its brand from pta-tenant; its back office
# likewise on :8085, its coach workspace on :8087.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
pids=()

# who calls the services: they refuse whoever has no key, as in production (PTA_CALLERS=off: they ask nobody); a main key
# for the time they run, from which each caller's is worked out
main_key=$(openssl rand -hex 32)
key_of() { PTA_CALLERS_KEY=$main_key "$root/scripts/caller-key.sh" "$1"; }
site_key=$(key_of pta-customers-portal)
# for the sign-in pages, in compose-devservices.yml
export PTA_LOGIN_CALLER_KEY
PTA_LOGIN_CALLER_KEY=$(key_of pta-login)

# who works signs in with a second factor, as in production: a code of an app on your phone, or your device, set up at
# the first sign-in of each account (a new instance each time). PTA_REQUIRE_MFA=false: a password is enough
export PTA_REQUIRE_MFA=${PTA_REQUIRE_MFA:-true}
export PTA_MFA_PORTALS=""
if [ "$PTA_REQUIRE_MFA" = true ]; then PTA_MFA_PORTALS=BACKOFFICE,WORKSPACE,CONSOLE; fi

stop() {
  echo "Stopping..."
  for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
  wait 2>/dev/null || true
}
trap stop EXIT INT TERM

start() {
  local module=$1 debug=$2
  shift 2
  # Maven compiles afresh: an IDE that builds into target/ too (VS Code's Java extension) can leave classes there that
  # Maven takes as up to date, e.g. "Unresolved compilation problems" stubs from a stale classpath
  rm -rf "$root/$module/target/classes" "$root/$module/target/test-classes"
  mkdir -p "$root/$module/target"
  echo "Starting $module (debug port $debug), log: $module/target/dev.log"
  (cd "$root/$module" && PTA_CALLERS=${PTA_CALLERS:-refuse} PTA_CALLERS_KEY=$main_key exec mvn -B quarkus:dev -Ddebug="$debug" -Dquarkus.console.enabled=false \
      -Dquarkus.compose.devservices.env-variables.PTA_LOGIN_CALLER_KEY="$PTA_LOGIN_CALLER_KEY" \
      -Dquarkus.compose.devservices.env-variables.PTA_MFA_PORTALS="$PTA_MFA_PORTALS" "$@" \
      > "$root/$module/target/dev.log" 2>&1) &
  pids+=($!)
}

# a portal: its Node server (restarted on change) in front of its Angular dev server, signing in as its Zitadel app
# (the client id and secret the setup wrote, PTA_<app>_CLIENT_ID and _SECRET)
start_portal() {
  local portal=$1 app=$2
  local id_var="PTA_${app}_CLIENT_ID" secret_var="PTA_${app}_CLIENT_SECRET" key
  key=$(key_of "$portal")
  echo "Starting $portal, log: $portal/dev.log"
  if [ "${PTA_PORTALS_BUILT:-}" = true ]; then
    (cd "$root/$portal" && PTA_CALLER_KEY=$key PTA_OIDC_CLIENT_ID="${!id_var}" PTA_OIDC_SECRET="${!secret_var}" NODE_ENV=development \
      exec node --import tsx src/main.ts > "$root/$portal/dev.log" 2>&1) &
    pids+=($!)
    return
  fi
  (cd "$root" && PTA_CALLER_KEY=$key PTA_OIDC_CLIENT_ID="${!id_var}" PTA_OIDC_SECRET="${!secret_var}" \
    exec npm run dev -w "$portal" > "$root/$portal/dev.log" 2>&1) &
  pids+=($!)
}

wait_for() {
  local name=$1 url=$2 caller=()
  # a service asks who calls
  [[ -d "$root/$name/src/main/java" ]] && caller=(-H "X-PTA-Caller: pta-customers-portal" -H "X-PTA-Caller-Key: $site_key")
  # --fail: an error answer (e.g. a service started without its database) is not "up"; the probes read Fabien
  # Gérard's seeded records, in his business (the fronts ignore the header)
  if curl -sf -o /dev/null -H "X-PTA-Tenant: fabien-gerard" ${caller[@]+"${caller[@]}"} --retry 120 --retry-delay 2 --retry-connrefused --retry-all-errors "$url"; then
    echo "$name is up: $url"
  else
    echo "$name did not start, see its target/dev.log" >&2
    exit 1
  fi
}

node_major=$(node -p 'process.versions.node.split(".")[0]' 2>/dev/null || echo 0)
if [ "$node_major" -lt 24 ]; then
  echo "The portals need Node 24 or later (found: $(node -v 2>/dev/null || echo none)): e.g. nvm use" >&2
  exit 1
fi
# a checkout installed before the pages came along has no @angular yet
if [ ! -d "$root/node_modules/@angular" ]; then
  echo "Installing the portals' packages..."
  (cd "$root" && npm ci)
fi

if [ "${PTA_PORTALS_BUILT:-}" = true ]; then
  for portal in pta-customers-portal pta-backoffice-portal pta-coaches-portal pta-admin-portal; do
    echo "Building $portal's pages, log: $portal/dev.log"
    (cd "$root" && npm run build:webui -w "$portal") > "$root/$portal/dev.log" 2>&1 || { echo "$portal was not built" >&2; exit 1; }
  done
fi

# on Linux: the containers reach the machine by a name given to them, and only what listens beyond localhost (the sign-in
# pages read the brands from pta-tenant)
tenant_options=()
if [ "$(uname)" = Linux ]; then
  # one file: Quarkus refuses two which speak of the same service
  mkdir -p "$root/pta-auth/target"
  docker compose -f "$root/compose-devservices.yml" -f "$root/compose-linux.yml" config > "$root/pta-auth/target/compose-devservices.yml"
  export QUARKUS_COMPOSE_DEVSERVICES_FILES="$root/pta-auth/target/compose-devservices.yml"
  tenant_options=(-Dquarkus.http.host=0.0.0.0)
fi

# GreenMail: Zitadel (in its container) sends the sign-up and password e-mails to host.docker.internal:3025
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

# Zitadel writes its setup account's token here at its first start (a new instance each time)
zitadel_bootstrap="$root/pta-auth/target/zitadel-bootstrap"
rm -rf "$zitadel_bootstrap"
mkdir -p "$zitadel_bootstrap"

# pta-customer first, alone: it starts the Compose project (PostgreSQL, NATS, Zitadel), which the other services then
# find running and share (started together, each would start its own). It removes the project when it stops.
start pta-customer 5006
wait_for pta-customer http://localhost:8082/customers/20000000-0000-0000-0000-00000000000a

# pta-booking and pta-invoicing need pta-customer and pta-shopping; the portals need them all.
start pta-shopping 5007
start pta-booking 5005
start pta-invoicing 5010
start pta-tenant 5011 ${tenant_options[@]+"${tenant_options[@]}"}
start pta-training 5014

# readiness probed on seeded records (health endpoints live on the management ports)
wait_for pta-shopping http://localhost:8083/articles/50000000-0000-0000-0000-000000000001
wait_for pta-booking http://localhost:8080/sessions
wait_for pta-invoicing http://localhost:8084/checkouts/availability
wait_for pta-tenant http://localhost:8086/tenants/by-host/localhost
wait_for pta-training http://localhost:8089/platform/vocabulary
wait_for Zitadel http://localhost:8180/.well-known/openid-configuration

# Zitadel set up for development: the project, roles, the portals' apps and machine users, the test accounts
# (pta-auth/zitadel/setup/dev.json); the apps' client ids and secrets, new with each instance, into zitadel.env
for _ in $(seq 1 60); do [ -s "$zitadel_bootstrap/setup.pat" ] && break; sleep 2; done
zitadel_env="$root/pta-auth/target/zitadel.env"
echo "Setting up Zitadel, log: pta-auth/target/zitadel-setup.log"
if ! (cd "$root" && ZITADEL_URL=http://localhost:8180 ZITADEL_TOKEN_FILE="$zitadel_bootstrap/setup.pat" \
    npx tsx pta-auth/zitadel/setup/setup.ts pta-auth/zitadel/setup/dev.json "$zitadel_env" \
    > "$root/pta-auth/target/zitadel-setup.log" 2>&1); then
  echo "Zitadel was not set up, see pta-auth/target/zitadel-setup.log" >&2
  exit 1
fi
set -a
# shellcheck disable=SC1090
source "$zitadel_env"
set +a

start_portal pta-customers-portal WWW
start_portal pta-backoffice-portal BACKOFFICE
start_portal pta-coaches-portal WORKSPACE
start_portal pta-admin-portal CONSOLE
# the customer site's SPA through its server (the Angular dev server's first build takes a while); the other portals
# redirect anonymous visitors to the sign-in (302), which counts as up
wait_for pta-customers-portal http://localhost:8081/
wait_for pta-backoffice-portal http://localhost:8085/
wait_for pta-coaches-portal http://localhost:8087/
wait_for pta-admin-portal http://localhost:8088/

echo
echo "Sign in with e-mail addresses (<name>@example.ch). Open http://fabien-gerard.localhost:8081 (or"
echo "http://localhost:8081) and sign in as alice (has a pass), bob (no subscription) or carol (account not linked);"
echo "Lucia's Zumba site: http://lucia-nunez.localhost:8081."
echo "Back offices: http://fabien-gerard.localhost:8085, http://lucia-nunez.localhost:8085; sign in as dana (staff)."
echo "Coach workspaces: http://<slug>.localhost:8087; sign in as lea (coaches for both), marco (Fabien) or lucia."
echo "Who works sets up a second factor at their first sign-in; PTA_REQUIRE_MFA=false scripts/dev-all.sh: a password is enough."
echo "Owners (payments, back office): fabien, lucia. The platform's console: http://localhost:8088; sign in as olga."
echo "E-mails sent by Zitadel (sign-up, password): http://localhost:8090 (GreenMail; API /api/user/<e-mail>/messages/INBOX/)."
echo "Test credentials: pta-auth/zitadel/setup/dev.json. Zitadel's console: http://localhost:8180/ui/console"
echo "(zitadel-admin@zitadel.localhost, Password1!)."
wait
