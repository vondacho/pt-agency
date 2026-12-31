#!/usr/bin/env bash
# The modules to test for the files changed (one per line on stdin), as job matrices: services=[…], native=[…] (those
# of them that run on the cluster) and node=[…].
set -euo pipefail

services=(pta-common pta-storage pta-booking pta-customer pta-invoicing pta-shopping pta-tenant pta-training)
native=(pta-booking pta-customer pta-invoicing pta-shopping pta-tenant pta-training)
node=(pta-portal-kit pta-webui-kit pta-backup pta-watch pta-admin-portal pta-backoffice-portal pta-coaches-portal pta-customers-portal pta-journeys pta-documentation)

files=$(cat)
changed() { grep -qE "^($1)" <<<"$files"; }

# what a module is built with, or what decides here, changed: all of them
all_services=false
all_node=false
if changed '\.github/(workflows/ci-pull-request\.yml|scripts/)'; then all_services=true; all_node=true; fi
if changed '(pta-quarkus-parent|pta-modules|pta-common|pta-storage)/'; then all_services=true; fi
if changed 'pta-portal-kit/|(package(-lock)?\.json|\.nvmrc)$'; then all_node=true; fi

# the pages of the four portals share it
if changed 'pta-webui-kit/'; then files+=$'\npta-admin-portal/\npta-backoffice-portal/\npta-coaches-portal/\npta-customers-portal/'; fi

# scenarios play the services they need from their contracts and examples
if changed 'pta-(customer|shopping)/doc/'; then files+=$'\npta-booking/'; fi
if changed 'pta-(shopping|tenant)/doc/'; then files+=$'\npta-customer/'; fi
if changed 'pta-(booking|customer|shopping|tenant|training)/doc/'; then files+=$'\npta-invoicing/'; fi
if changed 'pta-((invoicing|tenant)/doc|acceptance)/'; then files+=$'\npta-admin-portal/'; fi
if changed 'pta-((booking|customer|invoicing|shopping|tenant)/doc|acceptance)/'; then files+=$'\npta-backoffice-portal/'; fi
if changed 'pta-((booking|customer|invoicing|shopping|training)/doc|acceptance)/'; then files+=$'\npta-customers-portal/'; fi
if changed 'pta-((booking|customer|invoicing|shopping|tenant|training)/doc|acceptance)/'; then files+=$'\npta-coaches-portal/'; fi
if changed 'pta-acceptance/'; then files+=$'\npta-journeys/\npta-backup/\npta-watch/'; fi
# the functional documentation is made from all the scenarios
if changed '.*\.feature$|docs/functional/'; then files+=$'\npta-documentation/'; fi
# pta-watch reads the outbox and the orders as those two write them
if changed 'pta-(booking|invoicing)/src/main/resources/db/|pta-invoicing/src/main/java/.*/(Order|OrderDocument)\.java|scripts/watch-user\.sql'; then files+=$'\npta-watch/'; fi

matrix() {
  local all=$1 list=() module
  shift
  for module in "$@"; do
    if $all || changed "$module/"; then list+=("\"$module\""); fi
  done
  (IFS=,; echo "[${list[*]-}]")
}

echo "services=$(matrix $all_services "${services[@]}")"
echo "native=$(matrix $all_services "${native[@]}")"
echo "node=$(matrix $all_node "${node[@]}")"
