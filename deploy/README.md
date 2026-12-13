# Deployments

The platform on a remote Kubernetes cluster, with Helm, from this machine. Access: a kubeconfig of its own,
`~/.kube/pta-remote.yaml` (see [pta-auth](../pta-auth/README.md), On Kubernetes); namespace `pta`.

| Release | Chart | Values | Secret |
|---|---|---|---|
| `pta-auth` | `pta-auth/chart` | `pta-auth/chart/values-operhythm.yaml` (https://auth.operhythm.online) | `pta-auth` |
| `pta-nats` | `nats/nats` (official) | `jcloud/nats.yaml` | `pta-nats` |
| `pta-tenant`, `pta-shopping`, `pta-training`, `pta-customer`, `pta-booking`, `pta-invoicing` | `charts/pta-service` | `jcloud/services.yaml`, `jcloud/<module>.yaml` | `pta-<module>` |
| `pta-customers-portal`, `pta-backoffice-portal`, `pta-coaches-portal`, `pta-admin-portal` | `charts/pta-service` | `jcloud/portals.yaml`, `jcloud/<portal>.yaml` | `pta-<portal>` |

The services are reached inside the cluster only (`http://pta-<module>:8080`), but for Stripe's notifications:
`https://env-4792067.jcloud.ik-server.com/pta-invoicing/webhooks/stripe`.

## Addresses and TLS

The ingress node (node222598) has the public IP 83.228.253.72; the cluster's own name points to it as well. The
records `auth`, `move`, `office`, `coach`, `console` of operhythm.online point to it:

| Address | What |
|---|---|
| `https://auth.operhythm.online` | Keycloak (pta-auth) |
| `https://move.operhythm.online` | pta-customers-portal |
| `https://office.operhythm.online`, `coach.`, `console.` | the back office, coaches' and admin portals |

Certificates come from Let's Encrypt through the Issuers of `jcloud/issuers.yaml` (the cluster's ClusterIssuers solve
with an ingress class nothing serves): an Ingress annotated `cert-manager.io/issuer: letsencrypt` with a TLS secret
gets one. The cluster's own name has its own (`jcloud/cluster-name-tls.yaml`): kubectl reaches the API through
ingress-nginx.

**Capacity**: two worker nodes of 4 GiB (node222598, with the public IP and ingress-nginx, and node223165). Keycloak is
updated with `Recreate` (the old pod stops first).

A business registered in the console has no brand: `scripts/push-brand.py instances/<slug> <pta-tenant URL>
--keep-languages` sends an instance folder's (texts and files) through `kubectl -n pta port-forward svc/pta-tenant
18086:8080`, keeping what the console set.

A portal serves the business whose portal answers at the request's host, as pta-tenant registers it: until a business
is registered in the console with `www:move.operhythm.online`, `backoffice:office.operhythm.online`,
`workspace:coach.operhythm.online`, those three answer 404.

## Before the first deployment

1. **The Secrets' files**, outside the repository, with new random passwords (none printed):
   `scripts/new-service-secrets.sh ~/.pta/config/pta`. It also writes `pta-schemas.sql`, the services' PostgreSQL
   users and schemas with the same passwords; the portals' files take their Keycloak client's secret from
   `pta-auth.env` in the same folder.
2. **PostgreSQL**: a database `pta` (`create database pta;`), then `pta-schemas.sql` run in it as its owner.
3. **Stripe**, test mode: in the Dashboard, two webhook endpoints at the URL above, one for the account's events, one
   for Connect's (`account.updated`); their signing secrets and the secret key `sk_test_…` in `pta-invoicing.env`.
4. **The Secrets**: for each of `pta-nats`, `pta-tenant`, `pta-shopping`, `pta-training`, `pta-customer`,
   `pta-booking`, `pta-invoicing` and the four `pta-*-portal`:
   `kubectl -n pta create secret generic <name> --from-env-file=$HOME/.pta/config/pta/<name>.env`.
   Their keys are listed in `secrets/<name>.example.env`.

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
