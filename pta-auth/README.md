# pta-auth
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-auth.yml/badge.svg)

Sign-in of the agency's apps: the Keycloak realm **`pta`**, the agency's sign-in pages (login theme **`pta`**), and
the Keycloak image that runs them in production. pta-customers-portal (participants), pta-backoffice-portal (staff) and pta-coaches-portal
(coaches) sign in through
it with the OpenID Connect code flow and PKCE: passwords never reach the apps.

| Path | What |
|---|---|
| `themes/pta/login` | The sign-in pages: Keycloak's base pages in the apps' frame and colours, the agency's own sign-in and sign-up forms and wording, daylight or night (`?pta_mode=light\|dark`, passed by the apps) |
| `realm/dev/pta-realm.json` | The development realm, **test credentials only**: clients `pta-www` (:8081), `pta-backoffice` (:8085), `pta-workspace` (:8087) and `pta-registration`; the organizations `francois-marques` and `luisa-castaneda`; users alice, bob (participants of François), carol (no participant yet), francois (owner of his), dana (staff of both), lea (coach of both), marco (coach of François), luisa (owner, staff and coach of her own), olga (the platform's operator: pta-admin-portal, :8088); the businesses' dev hosts (`<slug>.localhost`) allowed; e-mails to GreenMail |
| `realm/prod/pta-realm.json` | The production realm: the same clients, mappers and sign-in flow, organizations on, no organization and no people; client URLs, secrets and SMTP server from the environment |
| `Dockerfile` | Keycloak (same version as the Dev Services) with the theme, built for PostgreSQL, importing the production realm |

## Sign-up

Participants create their account themselves (the realm allows registration, the e-mail is the user name): on the
sign-up page they give their names and e-mail; Keycloak sends a verification e-mail whose link lets them choose their
password (with e-mail verification on, Keycloak asks for the password only then, so nobody sets a password on an
address they do not own). Back on pta-customers-portal, they complete their profile (birth date, gender, address): pta-customers-portal finds the
participant pta-customer already knows by this verified e-mail **in the site's business**, or creates it, and adds
`<business>/<customer id>` to the account's `customers` through Keycloak's admin API as the client
**`pta-registration`** (a service account with the realm-management roles `view-users` and `manage-users`; `customers`
stays editable by administrators only, so a participant cannot set it). One account is a participant of each business
on its own: signing up at another business's site adds that business's participant. Password reset works the same way,
by e-mail.

## One sign-in, several businesses

The realm serves the whole platform. Each business is a Keycloak **organization** whose alias is the business's slug
(as pta-tenant registers it), with three groups: **`owner`** (its money and settings, e.g. its payments; an owner is
staff too), **`staff`** (its back office) and **`coach`** (its coach workspace). A
person who works for a business is a member of its organization, in the groups of their roles there: Léa can be a
coach of two businesses, Luisa staff and coach of her own. pta-backoffice-portal and pta-coaches-portal ask for the scope
`organization:*` and get the claim `organization`, e.g.
`{"francois-marques": {"groups": ["/coach"]}, "luisa-castaneda": {"groups": ["/staff", "/coach"]}}`; they grant the
roles of the business they serve the request for, and only those (pta-common's `BusinessRoles`).

With organizations on, Keycloak's browser flow would ask for the user name first and the password on a second page
(to send members to their organization's own identity provider, which the platform does not use): the realm binds its
own flow, **`pta browser`**, the usual single form with a second factor for who has configured one.

What the apps rely on, kept here: the organizations and their groups `staff` and `coach` with the `organization` claim
(pta-backoffice-portal, pta-coaches-portal), a coach's account id (`sub`) which pta-booking's instructors name in each business
they work for, the user attribute and claim `customers` (`<business>/<customer id>`) linking an account to its
participants (pta-customers-portal), the clients' redirect and logout URLs. The attribute and claim `customer_id` remain for accounts
linked before the platform: pta-customers-portal reads them for the business `PTA_TENANT_LEGACY` only.

## Development

Keycloak runs on :8180 in a container of the development Compose project (`compose-devservices.yml` at the
repository's root, started by the services' Compose Dev Services, see `scripts/dev-all.sh`; alone:
`docker compose -f compose-devservices.yml up keycloak`). It imports `realm/dev/pta-realm.json` at each start and
mounts `themes/pta` (after a theme edit, see below).

Keycloak's e-mails go to **GreenMail**, which `scripts/dev-all.sh` starts on the host (SMTP :3025, reached from the
container as `host.docker.internal`; its jar is fetched into `pta-auth/target`). Read them at http://localhost:8090,
or with its API: `GET http://localhost:8090/api/user/<e-mail>/messages/INBOX/`.

## Production

The image `ghcr.io/vondacho/pt-agency/pta-auth` is published by `ci-auth` from `main` (`main`, `sha-<commit>`) and on
`v*.*.*-pta-auth` tags (`x.y.z`, `latest`). It needs a
PostgreSQL database for Keycloak (the agency's services use MongoDB, which Keycloak does not support) and TLS, either
its own (`KC_HTTPS_CERTIFICATE_FILE`, `KC_HTTPS_CERTIFICATE_KEY_FILE`) or a reverse proxy (`KC_PROXY_HEADERS=xforwarded`,
`KC_HTTP_ENABLED=true`).

| Variable | Purpose |
|---|---|
| `KC_DB_URL`, `KC_DB_USERNAME`, `KC_DB_PASSWORD` | Keycloak's database, e.g. `jdbc:postgresql://db:5432/keycloak` |
| `KC_HOSTNAME` | Keycloak's public URL, e.g. `https://auth.ptagency.ch` |
| `KC_BOOTSTRAP_ADMIN_USERNAME`, `KC_BOOTSTRAP_ADMIN_PASSWORD` | the first administrator (first start only) |
| `PTA_WWW_URL`, `PTA_WWW_CLIENT_SECRET` | pta-customers-portal's public URL (no trailing slash) and the secret of client `pta-www` |
| `PTA_BACKOFFICE_URL`, `PTA_BACKOFFICE_CLIENT_SECRET` | the same for `pta-backoffice` |
| `PTA_WORKSPACE_URL`, `PTA_WORKSPACE_CLIENT_SECRET` | the same for `pta-workspace` |
| `PTA_CONSOLE_URL`, `PTA_CONSOLE_CLIENT_SECRET` | the same for `pta-console` (the platform operator's) |
| `PTA_REGISTRATION_CLIENT_SECRET` | the secret of client `pta-registration` (pta-customers-portal's `PTA_REGISTRATION_CLIENT_SECRET` too) |
| `PTA_SMTP_HOST`, `PTA_SMTP_PORT`, `PTA_SMTP_FROM`, `PTA_SMTP_USERNAME`, `PTA_SMTP_PASSWORD` | the SMTP server of the sign-up and password e-mails (STARTTLS, authenticated) |
| `PTA_BRAND_NAME` | the instance's name on the sign-in pages and in the e-mails' sender, e.g. `François Marques` (realm display name) |
| `PTA_DEFAULT_LOCALE` | the sign-in pages' language when neither the site nor the browser tells one: `en`, `fr`, `de`, `es` or `pt` |
| `PTA_BRAND_LOGO_URL`, `PTA_BRAND_CSS_URL` | optional: the instance's logo and colours, as its site serves them, e.g. `https://<site>/brand/logo.svg` and `https://<site>/brand/theme.css`; without them, the brand's initials and the built-in colours |

### On Kubernetes (Helm)

The chart `chart/` runs the image behind **ingress-nginx**, which ends TLS: Keycloak serves HTTP inside and reads the
public host and scheme from `X-Forwarded-*` (`KC_HTTP_ENABLED`, `KC_PROXY_HEADERS=xforwarded`, set by the chart).
`scripts/deploy-auth.sh` deploys it from this machine with `helm upgrade --install`.

Prerequisites:

- **The cluster**: its own kubeconfig, `~/.kube/pta-remote.yaml` (never merged into `~/.kube/config`), for the
  remote API endpoint and its access token. The token is set without being shown or kept in the shell's history:

  ```sh
  export KUBECONFIG=~/.kube/pta-remote.yaml
  kubectl config set-cluster pta-remote --server=https://<api endpoint> --certificate-authority=<ca.crt> --embed-certs
  read -s T && kubectl config set-credentials pta-remote --token="$T"; unset T
  kubectl config set-context pta-remote --cluster=pta-remote --user=pta-remote --namespace=pta
  kubectl config use-context pta-remote && chmod 600 ~/.kube/pta-remote.yaml
  ```

- **A PostgreSQL database** and user for Keycloak (an existing or managed server); its JDBC URL goes in the values.
- **The image pull**: the package `pta-auth` on ghcr.io is private unless made public (the package's settings on
  GitHub); otherwise a `docker-registry` Secret with a token allowed `read:packages`, named in `imagePullSecrets`.
- **The Secret `pta-auth`** in the namespace, with the keys of `chart/secret.example.env` (the database user, the
  first administrator, the clients' secrets, the SMTP user), from a file kept **outside** the repository:
  `kubectl -n pta create secret generic pta-auth --from-env-file=<file>`.
- **The values**: a copy of `chart/values-example.yaml` with the instance's public URL (`hostname`), database URL,
  portals' URLs, brand, SMTP server and Ingress TLS (a cert-manager issuer annotation, or the certificate's Secret).
- **DNS**: the hostname to ingress-nginx's external address.

The `hostname` may carry a path, e.g. `https://example.ch/pta-auth`, to share a host with other services: the Ingress
then serves that path and strips it, Keycloak runs at `/` and builds its links, cookies and issuer from the hostname
(`chart/values-jcloud.yaml`: under the Jelastic environment's own name, behind its shared TLS load balancer).

Then `scripts/deploy-auth.sh <values file> [image tag]` (default: the image of the last `ci-auth` run on `main`). It
refuses a kubeconfig that points to a local cluster, checks the Secret's keys (not their values), and waits for
Keycloak to be ready (`/health/ready` on the management port 9000, inside the cluster only). Upgrading is the same
command with a new tag. The realm is imported at the first start only: later changes to `realm/prod` are made in the
admin console (`<hostname>/admin/`, as the first administrator).

## The business's sign-in pages

Whoever signs in on a business's portal sees **the business's** sign-in pages: its name, logo, colours and header
picture, and its site's languages; a customer also gets a way back to its site and the sign-up. The office and coach
portals name themselves under the brand, without links (their pages need signing in). The platform's brand otherwise
(the console, a host of no business).

- **Which business**: the portal asks Keycloak for the scope `organization:<slug>` (pta-common's `BusinessSignIn`, from
  the host it is reached at; one organization scope only, Keycloak refuses two). Keycloak resolves that organization for the sign-in and gives it to the theme as `org`, even to
  someone who is not its member (a customer): it only names the business, the token is the same.
- **Its brand**: the organization's name, and its attributes, which pta-admin-portal keeps up to date when it saves the
  business: `ptaSite`, the address of its customer site (`PTA_CUSTOMER_SITE` with its host), from which the pages take
  `/brand/theme.css` (its colours and header), `/brand/logo` (its logo, else its initials) and `/brand/banner` (its header
  picture), and link back; `ptaLanguages`, its
  site's languages, the only ones the language switch offers.
- **Without an organization**: the realm's display name, and the logo and colours of `PTA_BRAND_LOGO_URL` and
  `PTA_BRAND_CSS_URL` if set.

Keycloak caches the theme's templates and resources: after an edit, restart its container
(`docker compose -p pta-dev restart keycloak`, or the stack), and reload the page without the browser's cache.

## Languages of the sign-in pages

The sign-in pages are Keycloak's, drawn by the theme `pta` (`themes/pta/login`), and speak English, French, German,
Spanish and Portuguese:

- **Their words**: `themes/pta/login/messages/messages_<lang>.properties`: Keycloak's own messages that the agency words
  otherwise, and its own (`pta…`), such as each portal's name under the brand (`ptaPortalOffice`, `ptaPortalCoach`,
  `ptaPortalAdmin`) and its sign-in title and link back (`ptaSignInOffice`, `ptaBackToOffice`…). A message without an
  `{0}` is written as is; apostrophes are typographic (’), as MessageFormat would eat a plain one.
- **The languages offered**: the realm's `supportedLocales` (`en, fr, de, es, pt`), which the theme declares too
  (`theme.properties`, `locales=`); the realm's `defaultLocale` when nothing else tells one.
- **The language shown**: the one the portal asks for (`ui_locales`: every portal forwards it from `/login?ui_locales=…`;
  pta-customers-portal passes its current language), else the one picked in the pages' footer (Keycloak keeps it in a cookie), else
  the browser's.
- **Adding a language**: a `messages_<lang>.properties` (Keycloak's own messages for it come with Keycloak), the
  language in `theme.properties` `locales` and in the realm's `supportedLocales`; the portals' dictionaries too.

Staff portals (office, coaches, operator) offer no sign-up: only customers create their account.

The realm is imported at the first start only (`--import-realm` leaves an existing realm unchanged): later changes to
`realm/prod` are applied in the admin console or with a new import. A theme change only needs the new image.
The apps then use `PTA_OIDC_URL=<KC_HOSTNAME>/realms/pta` and their client's secret as `PTA_OIDC_SECRET`.

A new business gets its organization from **pta-admin-portal** (the platform operator's, realm role **`operator`**):
registering the business creates it, with its hosts as domains and the groups `owner`, `staff` and `coach`, and the
console adds its people in their roles (inviting by e-mail who has no account yet). It acts as the client
**`pta-console`**, whose service account has the realm-management roles view-users, manage-users and manage-realm.
pta-booking's instructor of a coach names their account id. A participant's account gets a `customers` value `<business>/<customer id>`;
participants sign up themselves anyway.

**Upgrading a realm from before the platform** (realm roles `staff` and `coach`, attribute `customer_id`): the import
does not change an existing realm, so in the admin console turn Organizations on (Realm settings), add the clients'
mappers (`organization`, `organization groups` on `pta-backoffice` and `pta-workspace`; `customers` on `pta-www`), the
user profile attribute `customers`, and the flow `pta browser` bound as browser flow, as `realm/prod` has them; create
the existing business's organization and put its staff in its group `staff`. The realm roles `staff` and `coach` then
count for nothing and can be removed; `customer_id` keeps working for that business with `PTA_TENANT_LEGACY` set to
its slug on pta-customers-portal.
