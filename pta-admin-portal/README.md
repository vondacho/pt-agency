# pta-admin-portal
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-admin-portal.yml/badge.svg)

The platform operator's console (replaces pta-console). A Node server (backend for frontend) serves the Angular SPA and
runs the platform's businesses: it stores no data of its own.

- **Businesses**: every business on the platform, with its status, currency, offer, the hosts of its portals and whether
  its sign-in exists. Register a new one (its slug, for good) or change one: name, currency, offer (appointments, group
  classes, passes), hosts per portal (customers' site, back office, coach workspace), **status** (a suspended business's
  portals answer 503). Saved in pta-tenant, keeping what the console does not edit (the brand); its sign-in follows: a
  Keycloak organization whose alias is the slug, named like it, with its hosts as domains and the groups `owner`,
  `staff` and `coach`, and with what its sign-in pages show it: its customer site's address (`ptaSite`, from
  `PTA_CUSTOMER_SITE`) and its languages (`ptaLanguages`). Also the **languages of its portals** and the default one (its brand's `languages` and
  `defaultLanguage`): its customer, office and coach portals offer those.
- **People**: who works for a business and as what (owner, staff, coach: the organization's groups). Someone the
  platform does not know gets an account and an e-mail to confirm their address and choose their password ("Invited"
  until then); someone known keeps their account. Without any role left, they no longer work for the business.
- **Fees**: what each business took online over a period, per currency, what was refunded, and what the platform keeps
  of its fees (pta-invoicing's `/platform/fees`).

**Languages**: the console's own, switched in its header: `PTA_PORTAL_LANGUAGES` and `PTA_PORTAL_DEFAULT_LANGUAGE`
(default `fr,en,de,es,pt` and `en`).

## Access

Every page needs a signed-in user (OpenID Connect code flow, client `pta-console`); the API needs the realm role
**`operator`** (the platform's, no business's), except `/api/me`. State-changing calls need the `X-PTA-Request: 1`
header, which the SPA sends. The console calls Keycloak's admin API as its own client's service account
(realm-management: view-users, manage-users, manage-realm), with a token of the client credentials.

## Run locally

`scripts/dev-all.sh` at the repository's root starts it on http://localhost:8088 with the rest of the stack (Keycloak on :8180, the
realm and theme of pta-auth); sign in as `olga` (test credentials in `pta-auth/realm/dev/pta-realm.json`). Alone, with Node 24
(`.nvmrc`), once `npm install` has run at the root:

```sh
npm run dev -w pta-admin-portal     # its server (restarted on change) in front of ng serve on :4203 (live reload)
npm test -w pta-admin-portal        # type check and tests (vitest, the services stubbed)
npm run build -w pta-admin-portal   # webui/dist and dist/server.mjs, one bundle: no node_modules needed to run it
```

The services and Keycloak must run for the pages to show data. Its server is TypeScript (Express, `src/`), built on
[pta-portal-kit](../pta-portal-kit/README.md); the SPA is Angular, its own package in `webui/`.

## Image

`Dockerfile`, from the build (CI: `ci-admin-portal.yml`, pushed for a tag `vX.Y.Z-pta-admin-portal`): Node 24 on Alpine, the site on
:8080, its health checks (`/q/health`) on :9000. `NODE_ENV=production`: the secrets are then required.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `PTA_INVOICING_URL` | `http://localhost:8084` | pta-invoicing |
| `PTA_CUSTOMER_SITE` | `https://{host}` | a business's customer site from its host, for its sign-in pages (logo, colours, way back) |
| `PORT`, `PTA_MANAGEMENT_PORT` | `8088`, `9008` (image: 8080, 9000) | the site's port, the health checks' |
| `PTA_OIDC_URL`, `PTA_OIDC_SECRET` | dev: `http://localhost:8180/realms/pta`, its dev secret | the realm and the secret of the client `pta-console` (`PTA_OIDC_CLIENT_ID`) |
| `PTA_SESSION_SECRET` | the client secret | seals the session cookie; the same on every instance |
| `PTA_TENANT`, `PTA_TENANT_URL` | (by host), `http://localhost:8086` | the business served (else the host's, as pta-tenant registers it), pta-tenant |
| `PTA_BEHIND_PROXY` | `false` | behind a reverse proxy (forwarded headers; secure cookies) |
| `PTA_PORTAL_LANGUAGES`, `PTA_PORTAL_DEFAULT_LANGUAGE` | `fr,en,de,es,pt`, `en` | the languages, when the business has none of its own |
