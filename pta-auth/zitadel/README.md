# pta-zitadel

The platform's sign-in on Zitadel (`docs/architecture/0010-zitadel-project-roles.md`). There
is one organization (`platform`) and one project (`pta`). A business's people have project roles `<slug>:owner`,
`<slug>:staff` and `<slug>:coach`, and the operators have `operator`. The sign-in pages are `pta-login`
(`../login`).

| Folder | |
|---|---|
| `chart/` | The Helm chart `pta-zitadel`: Zitadel's own chart (10.5.0, Zitadel v4.22.1) with our values |
| `setup/` | `setup.ts` brings an instance to what the platform needs (project, roles, the portals' apps and machine users, login policy, second factors and the lock after ten wrong codes, languages, SMTP), described by `<instance>.json` |
| `dev/` | The Caddy proxy of the development Compose stack |

## Development

`scripts/dev-all.sh` starts Zitadel, pta-login and the proxy (`compose-devservices.yml`, http://localhost:8180). It
runs `setup.ts` with `setup/dev.json` and gives the portals their client ids and secrets
(`pta-auth/target/zitadel.env`).

## On the operhythm.online cluster

Zitadel runs at `auth.operhythm.online`. It is
deployed in the namespace `pta` with `chart/values-operhythm.yaml`.

1. **DNS:** `auth.operhythm.online` points to the ingress node's public IP (83.228.253.72). Let's Encrypt checks it before issuing the certificate.
2. **Database** (Jelastic PostgreSQL env-0153025, as its admin, on the primary):
   ```sql
   CREATE ROLE zitadel LOGIN PASSWORD '<password>';
   CREATE DATABASE zitadel OWNER zitadel;
   ```
   Zitadel's init job then makes its schemas. It doesn't make the role or database, because it connects with a DSN.
3. **The Secret `pta-zitadel`**, from `chart/secret.example.env`, with:
   - `masterkey` (32 characters, kept forever: it encrypts Zitadel's secrets in the database);
   - `ZITADEL_FIRSTINSTANCE_ORG_HUMAN_PASSWORD`, the first administrator's password. Without it, the account
     `zitadel-admin` (owner of the instance) gets Zitadel's public default password;
   - `ZITADEL_DATABASE_POSTGRES_DSN`, listing both servers so that the primary is picked:
     `postgresql://zitadel:<password>@<primary>:5432,<standby>:5432/zitadel?sslmode=disable&target_session_attrs=read-write`.

   Create it with `kubectl -n pta create secret generic pta-zitadel --from-env-file=<file>`.
4. **Install:**
   ```sh
   helm dependency build pta-auth/zitadel/chart
   helm upgrade --install pta-zitadel pta-auth/zitadel/chart -n pta -f pta-auth/zitadel/chart/values-operhythm.yaml
   ```
   Then sign in at once at `https://auth.operhythm.online/ui/console` as `zitadel-admin@platform.<the first host>`
   and choose a new password, which Zitadel asks for at the first sign-in.

   On the first install the setup job writes the setup account's token to the Secret `pta-setup-sa-pat`. The
   `pta-login` image is the one named in `chart/values.yaml`, published from main (CI, `.github/workflows/ci-auth.yml`).
5. **Set up:** run this from a machine that reaches `https://auth.operhythm.online`. `PTA_SMTP_PASSWORD` is the
   `no-reply@operhythm.online` mailbox's password.
   ```sh
   kubectl -n pta get secret pta-setup-sa-pat -o jsonpath='{.data.pat}' | base64 -d > setup.pat
   ZITADEL_URL=https://auth.operhythm.online ZITADEL_TOKEN_FILE=setup.pat PTA_SMTP_PASSWORD=… \
     npx tsx pta-auth/zitadel/setup/setup.ts pta-auth/zitadel/setup/operhythm.json zitadel-operhythm.env
   ```
   `zitadel-operhythm.env` gets the portals' client ids and secrets. It is private: keep it, because running the
   setup again keeps the secrets it finds there and makes new ones otherwise. Delete `setup.pat` afterwards.
6. Then deploy the portals with their client ids and secrets (`scripts/new-service-secrets.sh`,
   `deploy/README.md`), and the console's "bring up to date" creates each business's roles and adds its hosts to the apps.

Check before each upgrade: compare `helm -n pta get values pta-zitadel` with `chart/values-operhythm.yaml`.

**Changing the host** (done in December 2026, from `id.operhythm.online`):
1. DNS for the new host, then in `chart/values-operhythm.yaml` change `ExternalDomain` and both Ingresses' host and
   TLS Secret.
2. Run `helm upgrade`. The setup job reruns Zitadel's setup, which takes the new domain. Check that
   `/.well-known/openid-configuration` gives the new issuer. The old host stops answering.
3. Set `PTA_AUTH_HOST` in `.env/deploy/.jcloud.env` and deploy the portals. The client ids and secrets don't change,
   and everyone signs in again once. Nobody can sign in between steps 2 and 3.

## Local Kubernetes (Rancher Desktop)

`chart/values-local.yaml`, with PostgreSQL in the namespace (`chart/local-postgres.yaml`) and the image
`pta-login:dev` built here. Kubernetes shares Rancher's Docker, and its kubelet deletes unused images when the disk
passes 85%, so rebuild `pta-login:dev` when a pod reports `ErrImageNeverPull`.
