#!/usr/bin/env bash
# Deploys NATS, the platform's services and its portals to the remote Kubernetes cluster with Helm: NATS from the
# official chart nats/nats, each service or portal from charts/pta-service with deploy/<instance>/services.yaml (a
# portal: portals.yaml) and <module>.yaml.
#
#   scripts/deploy-services.sh [module ...]
#
# [module ...]  nats, pta-tenant, pta-shopping, pta-training, pta-customer, pta-booking, pta-invoicing,
#               pta-customers-portal, pta-backoffice-portal, pta-coaches-portal, pta-admin-portal, pta-backup (a job,
#               charts/pta-backup), pta-watch; default all, in that order (NATS first: the services that publish or
#               consume connect at start).
#               network: who may reach whom (deploy/<instance>/network.yaml), only when named, from a machine whose
#               kubeconfig sees the whole cluster; then scripts/check-network.sh
#
# Environment (besides KUBECONFIG, PTA_NAMESPACE, PTA_INSTANCE, PTA_INSTANCE_ENV: see scripts/k8s-lib.sh):
#   PTA_IMAGE_TAG  one image tag for every service; default each one's last successful ci-<x> run on main
#   PTA_IMAGE_VARIANT  native (default) or jvm: a Quarkus service's native image (tag <tag>-native, the ci-<x> job
#                  native) or its JVM one (with the chart's memory, 384Mi/768Mi); the portals have only one
#
# The values files are a template: their ${NAME} placeholders (hosts, database) come from the instance's env file,
# .env/deploy/.<instance>.env (see deploy/<instance>/<instance>.example.env).
#
# Before the first deployment, each release's Secret (existingSecret of its values) must exist in the namespace with the
# keys of deploy/secrets/<release>.example.env (only their names are checked here, never their values), and PostgreSQL's
# database pta its schemas and users (pta-storage/README.md).
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
source "$root/scripts/k8s-lib.sh"
all=(nats pta-tenant pta-shopping pta-training pta-customer pta-booking pta-invoicing
  pta-customers-portal pta-backoffice-portal pta-coaches-portal pta-admin-portal pta-backup pta-watch)
nats_chart_version=2.15.3

load_instance
modules=("$@")
[[ ${#modules[@]} -gt 0 ]] || modules=("${all[@]}")
for module in "${modules[@]}"; do
  [[ " ${all[*]} network " == *" $module "* ]] || { echo "unknown module $module (one of: ${all[*]} network)" >&2; exit 1; }
done

values=$(mktemp -d)
trap 'rm -rf "$values"' EXIT
for file in "$instance"/*.yaml; do render "$file" >"$values/${file##*/}"; done

k8s_init

for module in "${modules[@]}"; do
  if [[ $module == network ]]; then
    echo "--- network"
    PTA_INGRESS_FROM=$(ingress_from)
    export PTA_INGRESS_FROM
    render "$instance/network.yaml" | kubectl -n "$namespace" apply -f -
    echo "Now scripts/check-network.sh; to take the rules away: kubectl -n $namespace delete networkpolicy -l app.kubernetes.io/part-of=pta"
    continue
  fi
  if [[ $module == nats ]]; then
    echo "--- pta-nats (nats/nats $nats_chart_version)"
    check_secret pta-nats "$root/deploy/secrets/pta-nats.example.env"
    helm repo list -o json 2>/dev/null | grep -q '"https://nats-io.github.io/k8s/helm/charts/"' \
      || helm repo add nats https://nats-io.github.io/k8s/helm/charts/ >/dev/null
    helm repo update nats >/dev/null
    helm upgrade --install pta-nats nats/nats --version "$nats_chart_version" --namespace "$namespace" \
      -f "$values/nats.yaml" --wait --timeout 10m
    kubectl -n "$namespace" rollout status statefulset/pta-nats --timeout=120s
    continue
  fi
  tag=${PTA_IMAGE_TAG:-$(ci_tag "ci-${module#pta-}.yml")}
  if [[ $module == pta-backup ]]; then
    echo "--- pta-backup ($tag)"
    check_secret pta-backup "$root/deploy/secrets/pta-backup.example.env"
    helm upgrade --install pta-backup "$root/charts/pta-backup" --namespace "$namespace" -f "$values/pta-backup.yaml" --set image.tag="$tag"
    kubectl -n "$namespace" get cronjob pta-backup
    continue
  fi
  if [[ $module == pta-watch ]]; then
    echo "--- pta-watch ($tag)"
    check_secret pta-watch "$root/deploy/secrets/pta-watch.example.env"
    helm upgrade --install pta-watch "$root/charts/pta-service" --namespace "$namespace" -f "$values/pta-watch.yaml" \
      --set image.tag="$tag" --wait --timeout 5m
    continue
  fi
  if [[ $module != *-portal && ${PTA_IMAGE_VARIANT:-native} == native && $tag != *-native ]]; then
    tag=$tag-native
  fi
  # a JVM image needs the memory of the chart's defaults, not the native images' of services.yaml
  jvm=()
  if [[ $module != *-portal && $tag != *-native ]]; then
    jvm=(--set resources.requests.memory=384Mi --set resources.limits.memory=768Mi)
  fi
  echo "--- $module ($tag)"
  check_secret "$(sed -n 's/^existingSecret: *//p' "$values/$module.yaml")" "$root/deploy/secrets/$module.example.env"
  [[ $module == *-portal ]] && shared=portals.yaml || shared=services.yaml
  helm upgrade --install "$module" "$root/charts/pta-service" --namespace "$namespace" \
    -f "$values/$shared" -f "$values/$module.yaml" --set image.tag="$tag" ${jvm[@]+"${jvm[@]}"} --wait --timeout 10m
  helm -n "$namespace" get notes "$module"
done
