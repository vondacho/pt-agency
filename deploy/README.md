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

**The network**: which pod may reach which service, and NATS, is in `jcloud/network.yaml`; it is applied apart, by
`scripts/deploy-services.sh network`, and checked by `scripts/check-network.sh` (PLAYBOOK.md, section 16).

**Capacity**: two worker nodes of 4 GiB at least.

A business registered in the console has no brand texts: `scripts/push-brand.py .instances/<slug> <pta-tenant URL>
--keep-languages` (`PTA_CALLER_KEY`: the console's) sends an instance folder's (texts and files) through `kubectl -n pta port-forward svc/pta-tenant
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
   Also the keys with which the services know their callers (PLAYBOOK.md, section 15).
2. **PostgreSQL**: a database `pta` (`create database pta;`), then `pta-schemas.sql` run in it as its owner.
3. **Stripe**, test mode: in the Dashboard, two webhook endpoints at the URL above, one for the account's events, one
   for Connect's (`account.updated`); their signing secrets and the secret key `sk_test_…` in `pta-invoicing.env`.
   **The mailbox** invitations are sent from: its password, as given to Zitadel's setup, as `PTA_SMTP_PASSWORD` in
   `pta-customer.env`.
4. **The Secrets**: for each of `pta-nats`, `pta-login`, `pta-tenant`, `pta-shopping`, `pta-training`, `pta-customer`,
   `pta-booking`, `pta-invoicing`, `pta-backup` (its store and key: [PLAYBOOK.md](PLAYBOOK.md), section 8), `pta-watch`
   (section 14) and the four `pta-*-portal-zitadel`:
   `kubectl -n pta create secret generic <name> --from-env-file=.env/secrets/<name>.env`.
   Their keys are listed in `secrets/<release>.example.env`.

## Deploying

```shell
scripts/deploy-services.sh                    # NATS, the six services, the four portals, the backups and the watcher, in order
scripts/deploy-services.sh pta-booking        # one of them
PTA_IMAGE_TAG=sha-1234567 scripts/deploy-services.sh pta-booking
```

Each service's image is by default the one its last successful `ci-<module>` run on `main` published. Each script
checks its Secrets' keys (by name, never the values) and waits for the pods to be ready; a service migrates its
schema at start (Liquibase). A Secret changed later is taken at the next start:
`kubectl -n pta rollout restart deployment/<name>`.

## Deploying from GitHub

The same script, run by GitHub Actions (`.github/workflows/cd-deploy.yml`): from the phone, without this machine.

- **By hand**: Actions → cd-deploy → Run workflow, with the modules (`pta-booking pta-tenant`, or `all`), and
  optionally an image tag (`sha-1234567`, `0.4.0`; empty: each one's last successful image of `main`) and the variant.
  Going back to an earlier version is the same, with its tag.
- **By itself**: after each successful `ci-<module>` run of a push to `main`, that module with the image the run
  published (`sha-<commit>`), when the repository variable `PTA_DEPLOY_MODE` is `continuous`. Otherwise (`manual`, or
  not set) such a run is skipped: nothing deploys by itself. Version tags (`v*-<module>`) never deploy by themselves.

| Mode | `PTA_DEPLOY_MODE` | Required reviewer on `jcloud` |
|---|---|---|
| By hand only | `manual` (or not set) | no |
| Every merge, after one tap on Approve | `continuous` | yes |
| Every merge | `continuous` | no |

With a required reviewer, every deployment, by hand too, waits for its approval (Review deployments, also in the
GitHub app's notification). Switching modes changes nothing else.

Once:

1. **The deployer**, an identity that is admin of the namespace `pta` only, never the cluster's:
   `kubectl apply -f deploy/ci-deployer.yaml` (with the cluster's own kubeconfig).
2. **Its kubeconfig**, built in a temporary file without showing the token:

   ```sh
   K=$(mktemp)
   kubectl config view --minify --raw -o jsonpath='{.clusters[0].cluster.certificate-authority-data}' | base64 -d > "$K.ca"
   KUBECONFIG=$K kubectl config set-cluster pta-remote \
     --server="$(kubectl config view --minify -o jsonpath='{.clusters[0].cluster.server}')" \
     --certificate-authority="$K.ca" --embed-certs
   KUBECONFIG=$K kubectl config set-credentials pta-deployer \
     --token="$(kubectl -n pta get secret pta-deployer-token -o jsonpath='{.data.token}' | base64 -d)"
   KUBECONFIG=$K kubectl config set-context pta-deployer --cluster=pta-remote --user=pta-deployer --namespace=pta
   KUBECONFIG=$K kubectl config use-context pta-deployer
   KUBECONFIG=$K kubectl auth can-i create deployments -n pta   # yes
   KUBECONFIG=$K kubectl auth can-i get nodes                   # no
   ```

   (If the cluster's kubeconfig has no `certificate-authority-data`, give its CA file to `--certificate-authority`.)
3. **The environment** `jcloud` (Settings → Environments → New environment):
   - its secrets `PTA_KUBECONFIG`, the file of step 2 (`gh secret set PTA_KUBECONFIG --env jcloud < "$K"`, then
     `rm "$K" "$K.ca"`), and `PTA_JCLOUD_ENV`, the file `.env/deploy/.jcloud.env`
     (`gh secret set PTA_JCLOUD_ENV --env jcloud < .env/deploy/.jcloud.env`);
   - Deployment branches and tags: Selected, `main`;
   - optionally Required reviewers: yourself.
4. **The mode**: `gh variable set PTA_DEPLOY_MODE --body manual` (or `continuous`).

The cluster's API must answer GitHub's runners, at the address of the kubeconfig. Each run's summary shows the modules'
last Helm revisions and their images. A changed `.env/deploy/.jcloud.env` must be set again as `PTA_JCLOUD_ENV`. A
token that leaks: `kubectl -n pta delete secret pta-deployer-token`, `kubectl apply -f deploy/ci-deployer.yaml`, then
steps 2 and 3 again.
