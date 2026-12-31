#!/usr/bin/env bash
# Says whether the network lets through whom it should, and stops the others (deploy/<instance>/network.yaml): for a few
# seconds, a pod nobody knows and pods named as known callers try to reach each service and NATS. They only open a
# connection: nothing is asked, nothing changes, and each pod is removed after.
#
#   scripts/check-network.sh
#
# Before the rules are applied, everything is open: the stranger's lines say so, and the script ends with 1.
# Environment: KUBECONFIG, PTA_NAMESPACE, PTA_INSTANCE, PTA_INSTANCE_ENV (see scripts/k8s-lib.sh); PTA_CHECK_IMAGE, an
# image with a shell and nc (default busybox:1.37)
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
source "$root/scripts/k8s-lib.sh"
load_instance
k8s_init

services="pta-tenant:8080 pta-shopping:8080 pta-training:8080 pta-customer:8080 pta-booking:8080 pta-invoicing:8080"
wrong=0; stopped=0; let_in=0

# tries <who> <open|closed: what it should find> <service:port ...>; "who" has the name of a caller but not the label of
# its release, so that no Service sends it anything
tries() {
  local who=$1 expected=$2 targets=$3 answers target state
  answers=$(kubectl -n "$namespace" run "check-network-$who" --rm -i --quiet --restart=Never \
    --image="${PTA_CHECK_IMAGE:-busybox:1.37}" --labels="app.kubernetes.io/name=$who" -- sh -c '
      # the network learns of a new pod in a few seconds
      sleep 8
      for target in "$@"; do
        if said=$(nc -z -w 4 "${target%:*}" "${target#*:}" 2>&1); then state=open
        else case "$said" in *"bad address"*) state=unknown ;; *) state=closed ;; esac; fi
        echo "$target $state"
      done' sh $targets </dev/null)
  for target in $targets; do
    state=$(awk -v t="$target" '$1 == t {print $2}' <<<"$answers")
    if [[ "$state" == "$expected" ]]; then
      echo "  ok     $who -> $target: $state"
      [[ $who != stranger ]] || stopped=$((stopped + 1))
    else
      echo "  WRONG  $who -> $target: ${state:-no answer}, not $expected"
      wrong=1
      [[ $who$state != strangeropen ]] || let_in=$((let_in + 1))
    fi
  done
}

echo "Known callers:"
tries pta-backoffice-portal open "$services"
tries pta-booking open "pta-nats:4222 pta-customer:8080 pta-shopping:8080"
tries pta-customer open "pta-nats:4222 pta-shopping:8080 pta-tenant:8080 pta-booking:8080 pta-training:8080"
echo "What a known caller has nothing to do with:"
tries pta-admin-portal closed "pta-customer:8080 pta-nats:4222"
echo "A stranger:"
tries stranger closed "$services pta-nats:4222 pta-nats-headless:8222"

if [[ -n "${JCLOUD_HOST:-}" ]]; then
  echo "Stripe's notifications, from the outside:"
  # without Stripe's signature: refused by pta-invoicing itself (400), which shows that it is reached
  url=https://$JCLOUD_HOST/pta-invoicing/webhooks/stripe
  status=$(curl -s -o /dev/null -m 20 -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$url" || true)
  if [[ "$status" == 400 ]]; then echo "  ok     $url reaches pta-invoicing"
  else
    echo "  WRONG  $url answers $status, not 400: to let them in, kubectl -n $namespace delete networkpolicy pta-invoicing"
    wrong=1
  fi
fi

if [[ $wrong == 0 ]]; then echo "Everything is as it should be."; exit 0; fi
if [[ $let_in -gt 0 && $stopped == 0 ]]; then
  echo "The stranger finds everything open: the rules are not applied, or this cluster enforces none (PLAYBOOK.md, section 16)." >&2
else
  echo "Not as it should be: see the lines WRONG (PLAYBOOK.md, section 16)." >&2
fi
exit 1
