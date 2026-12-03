# pta-auth
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-auth.yml/badge.svg)

Sign-in of the agency's apps: the Keycloak realm **`pta`**, the agency's sign-in pages (login theme **`pta`**), and
the Keycloak image that runs them in production. pta-www (participants), pta-backoffice (staff) and pta-workspace
(coaches) sign in through
it with the OpenID Connect code flow and PKCE: passwords never reach the apps.

| Path | What |
|---|---|
| `themes/pta/login` | The sign-in pages: Keycloak's base pages in the apps' frame and colours, the agency's own sign-in and sign-up forms and wording, daylight or night (`?pta_mode=light\|dark`, passed by the apps) |
| `realm/dev/pta-realm.json` | The development realm, **test credentials only**: clients `pta-www` (:8081), `pta-backoffice` (:8085), `pta-workspace` (:8087) and `pta-registration`, roles `staff` and `coach`, users alice, bob, carol (participants), dana (staff), lea and marco (coaches) and luisa (coach and staff); the businesses' dev hosts (`<slug>.localhost`) allowed; e-mails to GreenMail |
| `realm/prod/pta-realm.json` | The production realm: the same clients, role and `customer_id` claim, no people; client URLs, secrets and SMTP server from the environment |
| `Dockerfile` | Keycloak (same version as the Dev Services) with the theme, built for PostgreSQL, importing the production realm |

## Sign-up

Participants create their account themselves (the realm allows registration, the e-mail is the user name): on the
sign-up page they give their names and e-mail; Keycloak sends a verification e-mail whose link lets them choose their
password (with e-mail verification on, Keycloak asks for the password only then, so nobody sets a password on an
address they do not own). Back on pta-www, they complete their profile (birth date, gender, address): pta-www finds the
participant pta-customer already knows by this verified e-mail, or creates it, and sets the account's `customer_id`
through Keycloak's admin API as the client **`pta-registration`** (a service account with the realm-management roles
`view-users` and `manage-users`; `customer_id` stays editable by administrators only, so a participant cannot set it).
Password reset works the same way, by e-mail.

What the apps rely on, kept here: the realm roles `staff` (pta-backoffice) and `coach` (pta-workspace) in the access
token, a coach's account id (`sub`) which pta-booking's instructors name in each business they work for, the user attribute
and claim `customer_id` linking an account to a participant (pta-www), the clients' redirect and logout URLs.

## Development

Nothing to run: the Keycloak Dev Service of pta-www (and of pta-backoffice when it starts first) imports
`realm/dev/pta-realm.json` and copies `themes/pta` into the container (`scripts/dev-all.sh` at the repository's root).
Dev Keycloak does not cache themes, but the files are copied at start: restart the stack to see an edit.

Keycloak's e-mails go to **GreenMail**, which `scripts/dev-all.sh` starts on the host (SMTP :3025, reached from the
container as `host.docker.internal`; its jar is fetched into `pta-auth/target`). Read them at http://localhost:8090,
or with its API: `GET http://localhost:8090/api/user/<e-mail>/messages/INBOX/`.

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
| `PTA_WORKSPACE_URL`, `PTA_WORKSPACE_CLIENT_SECRET` | the same for `pta-workspace` |
| `PTA_REGISTRATION_CLIENT_SECRET` | the secret of client `pta-registration` (pta-www's `PTA_REGISTRATION_CLIENT_SECRET` too) |
| `PTA_SMTP_HOST`, `PTA_SMTP_PORT`, `PTA_SMTP_FROM`, `PTA_SMTP_USERNAME`, `PTA_SMTP_PASSWORD` | the SMTP server of the sign-up and password e-mails (STARTTLS, authenticated) |
| `PTA_BRAND_NAME` | the instance's name on the sign-in pages and in the e-mails' sender, e.g. `François Marques` (realm display name) |
| `PTA_DEFAULT_LOCALE` | the sign-in pages' language when neither the site nor the browser tells one: `en`, `fr`, `de`, `es` or `pt` |
| `PTA_BRAND_LOGO_URL`, `PTA_BRAND_CSS_URL` | optional: the instance's logo and colours, as its site serves them, e.g. `https://<site>/brand/logo.svg` and `https://<site>/brand/theme.css`; without them, the brand's initials and the built-in colours |

The sign-in pages speak English, French, German, Spanish and Portuguese: pta-www passes its current language
(`ui_locales`), pta-backoffice always English; a visitor can also switch in the pages' footer.

The realm is imported at the first start only (`--import-realm` leaves an existing realm unchanged): later changes to
`realm/prod` are applied in the admin console or with a new import. A theme change only needs the new image.
The apps then use `PTA_OIDC_URL=<KC_HOSTNAME>/realms/pta` and their client's secret as `PTA_OIDC_SECRET`.

Staff and participants are created in the admin console: a staff member gets the realm role `staff`; a participant's
account gets the attribute `customer_id` = their customer id in pta-customer.
