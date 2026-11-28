# pta-auth
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-auth.yml/badge.svg)

Sign-in of the agency's apps: the Keycloak realm **`pta`**, the agency's sign-in pages (login theme **`pta`**), and
the Keycloak image that runs them in production. pta-www (participants) and pta-backoffice (staff) sign in through
it with the OpenID Connect code flow and PKCE: passwords never reach the apps.

| Path | What |
|---|---|
| `themes/pta/login` | The sign-in pages: Keycloak's base pages in the apps' frame and colours, the agency's own sign-in form, daylight or night (`?pta_mode=light\|dark`, passed by the apps) |
| `realm/dev/pta-realm.json` | The development realm, **test credentials only**: clients `pta-www` (:8081) and `pta-backoffice` (:8085), role `staff`, users alice, bob, carol (participants) and dana (staff) |
| `realm/prod/pta-realm.json` | The production realm: the same clients, role and `customer_id` claim, no users; client URLs and secrets from the environment |
| `Dockerfile` | Keycloak (same version as the Dev Services) with the theme, built for PostgreSQL, importing the production realm |

What the apps rely on, kept here: the realm role `staff` in the access token (pta-backoffice), the user attribute
and claim `customer_id` linking an account to a participant (pta-www), the clients' redirect and logout URLs.

## Development

Nothing to run: the Keycloak Dev Service of pta-www (and of pta-backoffice when it starts first) imports
`realm/dev/pta-realm.json` and copies `themes/pta` into the container (`scripts/dev-all.sh` at the repository's root).
Dev Keycloak does not cache themes, but the files are copied at start: restart the stack to see an edit.

## Production

The image `ghcr.io/vondacho/pt-agency/pta-auth` is published on `v*.*.*-pta-auth` tags (CI: `ci-auth`). It needs a
PostgreSQL database for Keycloak (the agency's services use MongoDB, which Keycloak does not support) and TLS, either
its own (`KC_HTTPS_CERTIFICATE_FILE`, `KC_HTTPS_CERTIFICATE_KEY_FILE`) or a reverse proxy (`KC_PROXY_HEADERS=xforwarded`,
`KC_HTTP_ENABLED=true`).

| Variable | Purpose |
|---|---|
| `KC_DB_URL`, `KC_DB_USERNAME`, `KC_DB_PASSWORD` | Keycloak's database, e.g. `jdbc:postgresql://db:5432/keycloak` |
| `KC_HOSTNAME` | Keycloak's public URL, e.g. `https://auth.ptagency.ch` |
| `KC_BOOTSTRAP_ADMIN_USERNAME`, `KC_BOOTSTRAP_ADMIN_PASSWORD` | the first administrator (first start only) |
| `PTA_WWW_URL`, `PTA_WWW_CLIENT_SECRET` | pta-www's public URL (no trailing slash) and the secret of client `pta-www` |
| `PTA_BACKOFFICE_URL`, `PTA_BACKOFFICE_CLIENT_SECRET` | the same for `pta-backoffice` |

The realm is imported at the first start only (`--import-realm` leaves an existing realm unchanged): later changes to
`realm/prod` are applied in the admin console or with a new import. A theme change only needs the new image.
The apps then use `PTA_OIDC_URL=<KC_HOSTNAME>/realms/pta` and their client's secret as `PTA_OIDC_SECRET`.

Staff and participants are created in the admin console: a staff member gets the realm role `staff`; a participant's
account gets the attribute `customer_id` = their customer id in pta-customer.
