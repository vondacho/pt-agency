#!/usr/bin/env bash
# Deploys pta-auth (Keycloak) to the remote Kubernetes cluster with Helm (chart pta-auth/chart).
#
#   scripts/deploy-auth.sh <values file> [image tag]
#
# <values file>  the instance's values (nothing secret), see pta-auth/chart/values-example.yaml
# [image tag]    a published tag of ghcr.io/vondacho/pt-agency/pta-auth: sha-<commit> or x.y.z; default the image of
#                the last successful ci-auth run on main
#
# Environment: KUBECONFIG, PTA_NAMESPACE (see scripts/k8s-lib.sh)
#
# Before the first deployment, the Secret pta-auth must exist in the namespace with the keys of
# pta-auth/chart/secret.example.env (only their names are checked here, never their values).
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
source "$root/scripts/k8s-lib.sh"
chart="$root/pta-auth/chart"
values=${1:?usage: scripts/deploy-auth.sh <values file> [image tag]}
[[ -f "$values" ]] || { echo "no values file $values" >&2; exit 1; }

k8s_init
tag=${2:-$(ci_tag ci-auth.yml)}
echo "Image: ghcr.io/vondacho/pt-agency/pta-auth:$tag"
check_secret "$(helm show values "$chart" | sed -n 's/^existingSecret: *//p')" "$chart/secret.example.env"

helm upgrade --install pta-auth "$chart" --namespace "$namespace" -f "$values" --set image.tag="$tag" --wait --timeout 10m
kubectl -n "$namespace" rollout status deployment/pta-auth --timeout=60s
helm -n "$namespace" get notes pta-auth
