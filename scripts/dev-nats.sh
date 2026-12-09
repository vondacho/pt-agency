#!/usr/bin/env bash
# NATS with JetStream for development, on :4222 (monitoring :8222): pta-booking's events to pta-customer and
# pta-invoicing (stream PTA_BOOKING, declared by the services at their start). Runs in the foreground; the streams live
# in the container, removed when it stops (a message pta-booking could not send waits in its outbox).
#
# Inspect with the nats CLI (e.g. `nats stream info PTA_BOOKING`, `nats consumer info PTA_BOOKING pta-customer`), or
# http://localhost:8222/jsz?streams=true&consumers=true.
#
# Needs Docker. With Rancher Desktop, if /var/run/docker.sock is not available:
#   DOCKER_HOST=unix://$HOME/.rd/docker.sock scripts/dev-nats.sh
set -euo pipefail

version="${NATS_VERSION:-2.15}"
name="${NATS_CONTAINER:-pta-nats-dev}"

# a container left by an earlier run that did not stop cleanly
docker rm -f "$name" >/dev/null 2>&1 || true

exec docker run --rm --init --name "$name" -p 4222:4222 -p 8222:8222 "nats:$version" -js -m 8222
