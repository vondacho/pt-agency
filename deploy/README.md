# Deployments

The platform on a remote Kubernetes cluster, with Helm, from this machine. Access: a kubeconfig of its own,
`~/.kube/pta-remote.yaml` (below); namespace `pta`.

The everyday commands (deploy, roll back, look into a problem, secrets, backups) are in [PLAYBOOK.md](PLAYBOOK.md).

`deploy/jcloud` is a template for a Jelastic (jcloud) cluster: its files hold `${NAME}` placeholders (the cluster's
name, the database's address, the public hosts), filled from `.env/deploy/.jcloud.env`, which git ignores.
Its variables are described in `jcloud/jcloud.example.env`. Another instance: a folder `deploy/<instance>` and
`.env/deploy/.<instance>.env`, with `PTA_INSTANCE=<instance>`.

| Release | Chart | Values | Secret |
|---|---|---|---|
| `pta-zitadel` | `pta-auth/zitadel/chart` | `pta-auth/zitadel/chart/values-<instance>.yaml` | `pta-zitadel` |
| `pta-nats` | `nats/nats` (official) | `jcloud/nats.yaml` | `pta-nats` |
| `pta-tenant`, `pta-shopping`, `pta-training`, `pta-customer`, `pta-booking`, `pta-invoicing` | `charts/pta-service` | `jcloud/services.yaml`, `jcloud/<module>.yaml` | `pta-<module>` |
| `pta-customers-portal`, `pta-backoffice-portal`, `pta-coaches-portal`, `pta-admin-portal` | `charts/pta-service` | `jcloud/portals.yaml`, `jcloud/<portal>.yaml` | `pta-<portal>-zitadel` |

The services are reached inside the cluster only (`http://pta-<module>:8080`), but for Stripe's notifications:
`https://<JCLOUD_HOST>/pta-invoicing/webhooks/stripe`.

## The kubeconfig

A file of its own (never merged into `~/.kube/config`), for the remote API endpoint and its access token. The token is
set without being shown or kept in the shell's history:

```sh
export KUBECONFIG=~/.kube/pta-remote.yaml
kubectl config set-cluster pta-remote --server=https://<api endpoint> --certificate-authority=<ca.crt> --embed-certs
read -s T && kubectl config set-credentials pta-remote --token="$T"; unset T
kubectl config set-context pta-remote --cluster=pta-remote --user=pta-remote --namespace=pta
kubectl config use-context pta-remote && chmod 600 ~/.kube/pta-remote.yaml
```

## Traces

The six services send their traces (OpenTelemetry, OTLP over HTTP) to `PTA_OTEL_ENDPOINT`, a collector in the
cluster: Jaeger's (`http://jaeger-collector.<namespace>:4318`) or Grafana Alloy's. Each one is named after its module
(`pta-booking`, …). A trace follows a request through the HTTP calls between the services and the events they publish
on NATS (the trace context travels in the message's headers), their PostgreSQL queries included. The portals are not
traced: a trace starts at the service a portal calls.
Elsewhere (development, tests) tracing is off, unless `PTA_OTEL_DISABLED=false` and `PTA_OTEL_ENDPOINT` are set.
With `tracing: true` (`jcloud/services.yaml`) a trace also names its namespace and pod (`k8s.namespace.name`,
`k8s.pod.name`).

The Grafana dashboard **Traces by service** (`grafana/pta-traces.json`) lists the last 20 traces of each service chosen,
in the namespace chosen (both from Prometheus' kube-state-metrics), from a Jaeger data source of uid `jaeger`. On the
cluster's Grafana, a Helm release installed by Jelastic, it is one of the release's dashboards:

```shell
helm -n kubernetes-monitoring upgrade monitoring-grafana <its chart> --reuse-values \
  --set-file dashboards.default.pta-traces.json=deploy/grafana/pta-traces.json
```

Its chart is the one the release holds (it bundles Jelastic's dashboards, which the public grafana chart lacks): rebuilt
from the release's record (`sh.helm.release.v1.monitoring-grafana.v<n>`), never taken from the public repository.

## Addresses and TLS

The ingress node (the one running ingress-nginx, on ports 80 and 443) has a public IP; Jelastic then points the
cluster's own name, `JCLOUD_HOST`, to it as well. The DNS records of the public hosts point to it:

| Address | What |
|---|---|
| `https://<PTA_AUTH_HOST>` | Zitadel and its sign-in pages ([pta-zitadel](../pta-auth/zitadel/README.md)) |
| `https://<PTA_WWW_HOST>` | pta-customers-portal |
| `https://<PTA_OFFICE_HOST>`, `<PTA_COACH_HOST>`, `<PTA_CONSOLE_HOST>` | the back office, coaches' and admin portals |

Certificates come from Let's Encrypt through the Issuers of `jcloud/issuers.yaml` (the cluster's ClusterIssuers solve
with an ingress class nothing serves): an Ingress annotated `cert-manager.io/issuer: letsencrypt` with a TLS secret
gets one. The cluster's own name has its own (`jcloud/cluster-name-tls.yaml`): kubectl reaches the API through
ingress-nginx. Both are applied once, filled in:

```shell
scripts/render-instance.sh deploy/jcloud/issuers.yaml | kubectl -n pta apply -f -
scripts/render-instance.sh deploy/jcloud/cluster-name-tls.yaml | kubectl -n pta apply -f -
```

**Capacity**: two worker nodes of 4 GiB at least.

A business registered in the console has no brand texts: `scripts/push-brand.py instances/<slug> <pta-tenant URL>
--keep-languages` sends an instance folder's (texts and files) through `kubectl -n pta port-forward svc/pta-tenant
18086:8080`, keeping what the console set. Its brand files can also be managed in the console.

A portal serves the business whose portal answers at the request's host, as pta-tenant registers it: until a business
is registered in the console with the hosts `PTA_WWW_HOST` (customers), `PTA_OFFICE_HOST` (office) and
`PTA_COACH_HOST` (coaches), those three answer 404.

## Before the first deployment

0. **The instance's values**: `mkdir -p .env/deploy && cp deploy/jcloud/jcloud.example.env
   .env/deploy/.jcloud.env`, then fill it in.
1. **The Secrets' files**, in `.env/secrets` (ignored by git), with new random passwords (none printed):
   `scripts/new-service-secrets.sh`. It also writes `pta-schemas.sql`, the services' PostgreSQL
   users and schemas with the same passwords; the portals' files take their Zitadel app's client id and
   secret from `.env/secrets/zitadel-<instance>.env`, which Zitadel's setup writes: run it first.
2. **PostgreSQL**: a database `pta` (`create database pta;`), then `pta-schemas.sql` run in it as its owner.
3. **Stripe**, test mode: in the Dashboard, two webhook endpoints at the URL above, one for the account's events, one
   for Connect's (`account.updated`); their signing secrets and the secret key `sk_test_…` in `pta-invoicing.env`.
4. **The Secrets**: for each of `pta-nats`, `pta-tenant`, `pta-shopping`, `pta-training`, `pta-customer`,
   `pta-booking`, `pta-invoicing` and the four `pta-*-portal-zitadel`:
   `kubectl -n pta create secret generic <name> --from-env-file=.env/secrets/<name>.env`.
   Their keys are listed in `secrets/<release>.example.env`.

## Deploying

```shell
scripts/deploy-services.sh                    # NATS, the six services, then the four portals, in order
scripts/deploy-services.sh pta-booking        # one of them
PTA_IMAGE_TAG=sha-1234567 scripts/deploy-services.sh pta-booking
```

Each service's image is by default the one its last successful `ci-<module>` run on `main` published. Each script
checks its Secrets' keys (by name, never the values) and waits for the pods to be ready; a service migrates its
schema at start (Liquibase). A Secret changed later is taken at the next start:
`kubectl -n pta rollout restart deployment/<name>`.
