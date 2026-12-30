#!/usr/bin/env bash
# The demo businesses on the cluster: demo/demo.ts through port-forwards to the services, and Zitadel as its setup
# account (its PAT read from the cluster's Secret into a file only this run sees).
#
#   demo/demo.sh add all --dry-run        then without --dry-run
#   demo/demo.sh reset demo-gym
#   demo/demo.sh remove all
#   demo/demo.sh list
#
# Needs kubectl (Rancher Desktop's), ~/.kube/pta-remote.yaml and .env/deploy/.jcloud.env (PTA_AUTH_HOST).
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
export PATH="$HOME/.rd/bin:$PATH"
export KUBECONFIG="${KUBECONFIG_PTA:-$HOME/.kube/pta-remote.yaml}"
context="$(kubectl config current-context)"
if [ "$context" != "pta-remote" ]; then
  echo "kubectl's context is $context, not pta-remote: stopped" >&2
  exit 1
fi
set -a +u; source "$root/.env/deploy/.jcloud.env"; set +a -u   # the file may name variables it does not set

work="$(mktemp -d)"
pids=()
cleanup() {
  for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
  rm -rf "$work"
}
trap cleanup EXIT

forward() { # service, local port
  kubectl port-forward "svc/$1" "$2:8080" > "$work/$1.log" 2>&1 &
  pids+=("$!")
}
forward pta-tenant 18186
forward pta-booking 18180
forward pta-shopping 18183
forward pta-customer 18182
for port in 18186 18180 18183 18182; do
  for _ in $(seq 1 30); do nc -z localhost "$port" 2>/dev/null && break; sleep 1; done
done

umask 077
kubectl get secret pta-setup-sa-pat -o 'jsonpath={.data.pat}' | base64 -d > "$work/setup.pat"
# the back office's key for the services (deploy/PLAYBOOK.md, section 15)
PTA_CALLER_KEY="$(kubectl get secret pta-backoffice-portal-zitadel -o 'jsonpath={.data.PTA_CALLER_KEY}' | base64 -d)"
export PTA_CALLER_KEY

cd "$root"
# a shell without the user's profile (nvm's node) has no npx
command -v npx >/dev/null || { [ -s "${NVM_DIR:-$HOME/.nvm}/nvm.sh" ] && set +u && . "${NVM_DIR:-$HOME/.nvm}/nvm.sh" && set -u; }
command -v npx >/dev/null || { echo "demo.sh: npx not found (Node.js 20+ needed)" >&2; exit 1; }
PTA_TENANT_URL=http://localhost:18186 PTA_BOOKING_URL=http://localhost:18180 \
PTA_SHOPPING_URL=http://localhost:18183 PTA_CUSTOMER_URL=http://localhost:18182 \
ZITADEL_URL="https://$PTA_AUTH_HOST" ZITADEL_TOKEN_FILE="$work/setup.pat" DEMO_DOMAIN=operhythm.online \
  npx tsx demo/demo.ts "$@"
