#!/usr/bin/env bash
# Deploys pta-auth (Keycloak) to the remote Kubernetes cluster with Helm (chart pta-auth/chart).
#
#   scripts/deploy-auth.sh <values file> [image tag]
#
# <values file>  the instance's values (nothing secret), see pta-auth/chart/values-example.yaml
# [image tag]    a published tag of ghcr.io/vondacho/pt-agency/pta-auth: sha-<commit> or x.y.z; default the image of
#                the last successful ci-auth run on main
#
# Environment:
#   KUBECONFIG     the remote cluster's kubeconfig (default ~/.kube/pta-remote.yaml, see pta-auth/README.md);
#                  ~/.kube/config is never used
#   PTA_NAMESPACE  the namespace (default pta)
#
# Before the first deployment, the Secret pta-auth must exist in the namespace with the keys of
# pta-auth/chart/secret.example.env (only their names are checked here, never their values).
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
chart="$root/pta-auth/chart"
values=${1:?usage: scripts/deploy-auth.sh <values file> [image tag]}
tag=${2:-}
namespace=${PTA_NAMESPACE:-pta}
export KUBECONFIG=${KUBECONFIG:-$HOME/.kube/pta-remote.yaml}

# Rancher Desktop puts helm and kubectl here
[[ -d "$HOME/.rd/bin" ]] && PATH="$HOME/.rd/bin:$PATH"
for tool in kubectl helm; do command -v "$tool" >/dev/null || { echo "$tool is needed" >&2; exit 1; }; done

[[ -f "$values" ]] || { echo "no values file $values" >&2; exit 1; }
[[ -f "$KUBECONFIG" ]] || { echo "no kubeconfig $KUBECONFIG (see pta-auth/README.md, On Kubernetes)" >&2; exit 1; }

# the remote cluster only: refuse a local one
server=$(kubectl config view --minify -o jsonpath='{.clusters[0].cluster.server}')
if [[ "$server" =~ ://(localhost|127\.|\[::1\]|0\.0\.0\.0) ]]; then
  echo "the context $(kubectl config current-context) points to a local cluster ($server): not deployed" >&2
  exit 1
fi
echo "Cluster: $server (context $(kubectl config current-context)), namespace $namespace"
kubectl version --request-timeout=15s >/dev/null || { echo "the cluster does not answer" >&2; exit 1; }

# the image: the last one ci-auth published from main, unless given
if [[ -z "$tag" ]]; then
  # a push to main publishes; gh's --status filter misses recent runs, hence the selection in jq
  sha=$(gh run list --workflow ci-auth.yml --branch main --limit 20 --json headSha,event,conclusion \
    --jq '[.[] | select(.event == "push" and .conclusion == "success")][0].headSha // empty' 2>/dev/null || true)
  [[ -n "$sha" ]] || { echo "no image tag given and no successful ci-auth run found: give one" >&2; exit 1; }
  tag="sha-${sha:0:7}"
fi
echo "Image: ghcr.io/vondacho/pt-agency/pta-auth:$tag"

# the namespace
kubectl get namespace "$namespace" >/dev/null 2>&1 || kubectl create namespace "$namespace"

# the Secret: every key of secret.example.env, by name only
secret=$(helm show values "$chart" | sed -n 's/^existingSecret: *//p')
keys=$(kubectl -n "$namespace" get secret "$secret" -o go-template='{{range $k, $v := .data}}{{$k}}{{"\n"}}{{end}}' 2>/dev/null) || {
  echo "the Secret $secret is missing in $namespace: kubectl -n $namespace create secret generic $secret --from-env-file=<file outside the repo>" >&2
  exit 1
}
missing=$(grep -o '^[A-Z_]*=' "$chart/secret.example.env" | tr -d = | while read -r key; do grep -qx "$key" <<<"$keys" || echo "$key"; done)
[[ -z "$missing" ]] || { echo "the Secret $secret lacks: $(echo $missing)" >&2; exit 1; }

helm upgrade --install pta-auth "$chart" --namespace "$namespace" -f "$values" --set image.tag="$tag" --wait --timeout 10m
kubectl -n "$namespace" rollout status deployment/pta-auth --timeout=60s
helm -n "$namespace" get notes pta-auth
