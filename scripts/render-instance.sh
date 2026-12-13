#!/usr/bin/env bash
# Prints a file of the instance with its placeholders filled from the instance's env file, for kubectl apply:
#
#   scripts/render-instance.sh deploy/jcloud/issuers.yaml | kubectl -n pta apply -f -
#
# Environment: PTA_INSTANCE, PTA_INSTANCE_ENV (see scripts/k8s-lib.sh)
set -euo pipefail
[[ $# -eq 1 && -f "$1" ]] || { echo "usage: $0 <file of deploy/<instance>>" >&2; exit 1; }
source "$(dirname "$0")/k8s-lib.sh"
load_instance
render "$1"
