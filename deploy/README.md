# Deployments

The platform on a remote Kubernetes cluster, with Helm, from this machine. Access: a kubeconfig of its own,
`~/.kube/pta-remote.yaml` (see [pta-auth](../pta-auth/README.md), On Kubernetes); namespace `pta`.

| Release | Chart | Values | Secret |
|---|---|---|---|
| `pta-auth` | `pta-auth/chart` | `pta-auth/chart/values-jcloud.yaml` | `pta-auth` |
| `pta-nats` | `nats/nats` (official) | `jcloud/nats.yaml` | `pta-nats` |
| `pta-tenant`, `pta-shopping`, `pta-training`, `pta-customer`, `pta-booking`, `pta-invoicing` | `charts/pta-service` | `jcloud/services.yaml`, `jcloud/<module>.yaml` | `pta-<module>` |

The services are reached inside the cluster only (`http://pta-<module>:8080`), but for Stripe's notifications:
`https://env-4792067.jcloud.ik-server.com/pta-invoicing/webhooks/stripe`. The portals come later, each at a host of its
own.

## Before the first deployment

1. **The Secrets' files**, outside the repository, with new random passwords (none printed):
   `scripts/new-service-secrets.sh ~/.config/pta`. It also writes `pta-schemas.sql`, the services' PostgreSQL users
   and schemas with the same passwords.
2. **PostgreSQL**: a database `pta` (`create database pta;`), then `pta-schemas.sql` run in it as its owner.
3. **Stripe**, test mode: in the Dashboard, two webhook endpoints at the URL above, one for the account's events, one
   for Connect's (`account.updated`); their signing secrets and the secret key `sk_test_…` in `pta-invoicing.env`.
4. **The Secrets**: for each of `pta-nats`, `pta-tenant`, `pta-shopping`, `pta-training`, `pta-customer`,
   `pta-booking`, `pta-invoicing`:
   `kubectl -n pta create secret generic <name> --from-env-file=$HOME/.config/pta/<name>.env`.
   Their keys are listed in `secrets/<name>.example.env`.

## Deploying

```shell
scripts/deploy-services.sh                    # NATS, then the six services, in order
scripts/deploy-services.sh pta-booking        # one of them
PTA_IMAGE_TAG=sha-1234567 scripts/deploy-services.sh pta-booking
```

Each service's image is by default the one its last successful `ci-<module>` run on `main` published. Each script
checks its Secrets' keys (by name, never the values) and waits for the pods to be ready; a service migrates its
schema at start (Liquibase). A Secret changed later is taken at the next start:
`kubectl -n pta rollout restart deployment/<name>`.
