#!/usr/bin/env bash
# Keycloak for development, on :8180, with the `pta` realm (pta-auth/realm/dev: users, clients, test credentials) and
# the sign-in theme of pta-auth/themes/pta, mounted: edits show at the next page (start-dev caches no theme). Its
# e-mails go to GreenMail on the host (host.docker.internal:3025, see dev-all.sh). Runs in the foreground; the realm is
# imported afresh at each start (its container is removed when it stops).
#
# Needs Docker. With Rancher Desktop, if /var/run/docker.sock is not available:
#   DOCKER_HOST=unix://$HOME/.rd/docker.sock scripts/dev-keycloak.sh
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
version="${KEYCLOAK_VERSION:-26.7.4}"
name="${KEYCLOAK_CONTAINER:-pta-keycloak-dev}"

# a container left by an earlier run that did not stop cleanly
docker rm -f "$name" >/dev/null 2>&1 || true

exec docker run --rm --init --name "$name" -p 8180:8080 \
  --add-host host.docker.internal:host-gateway \
  -e KC_BOOTSTRAP_ADMIN_USERNAME=admin -e KC_BOOTSTRAP_ADMIN_PASSWORD=admin \
  -v "$root/pta-auth/realm/dev:/opt/keycloak/data/import:ro" \
  -v "$root/pta-auth/themes/pta:/opt/keycloak/themes/pta:ro" \
  "quay.io/keycloak/keycloak:$version" start-dev --import-realm
