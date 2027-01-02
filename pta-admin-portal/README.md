# pta-admin-portal
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-admin-portal.yml/badge.svg)

The platform operator's console (replaces pta-console). A Node server (backend for frontend) serves the Angular SPA and
runs the platform's businesses: it stores no data of its own.

- **Businesses**: every business on the platform, with its status, currency, offer, the hosts of its portals and whether
  its sign-in exists. Register a new one (its slug, for good, and never another business's) or change one: name, currency, offer (appointments, group
  classes, passes), hosts per portal (customers' site, back office, coach workspace), **status** (a suspended business's
  portals answer 503: the operator confirms it). Saved in pta-tenant, keeping what the console does not edit (the brand); its sign-in follows, in
  Zitadel's project `pta`: the roles `<slug>:owner`, `<slug>:staff` and `<slug>:coach`, and its hosts among those its
  portals' apps (`pta-www`, `pta-backoffice`, `pta-workspace`) come back to (`PTA_PORTAL_ORIGIN`; a host it no longer
  has stays there). When Zitadel does not answer, the business is saved all the same, and saving it again finishes its
  sign-in. Its sign-in pages read its brand from pta-tenant. Also the **languages of its portals** and the default one (its brand's `languages` and
  `defaultLanguage`): its customer, office and coach portals offer those.
- **People**: who works for a business and as what (owner, staff, coach: their grant of its roles). The operator adds
  and removes its **owners** only, and never the last one; the owners do so for their coaches and staff, on the Team page
  of their back office. Someone the platform does not know gets an account and an invitation to confirm their address and
  choose their password ("Invited" until then; it can be sent again); someone known keeps their account and what else
  they are, here and elsewhere, and gets no e-mail. An address registered but never confirmed is refused.
  **Reset second factor**, for anyone of them who lost their phone: it is removed, their account unlocked, and they are
  told by e-mail; they set up a new one at the next sign-in.
- **Fees**: what each business took online over a period, per currency, what was refunded, and what the platform keeps
  of its fees (pta-invoicing's `/platform/fees`).

**Languages**: the console's own, switched in its header: `PTA_PORTAL_LANGUAGES` and `PTA_PORTAL_DEFAULT_LANGUAGE`
(default `fr,en,de,es,pt` and `en`). What is refused is said in it too (`src/refusals.ts`).

## Access

Every page needs a signed-in user (OpenID Connect code flow, app `pta-console`); the API needs the project role
**`operator`** (the platform's, no business's), except `/api/me`. State-changing calls need the `X-PTA-Request: 1`
header, which the SPA sends. The console calls Zitadel's API as the machine user `pta-console-sa` (ORG_OWNER of the
platform's organization), with a token of the client credentials.

## Run locally

`scripts/dev-all.sh` at the repository's root starts it on http://localhost:8088 with the rest of the stack (Zitadel on :8180, set up from
`pta-auth/zitadel/setup/dev.json`); sign in as `olga@example.ch` (test credentials in that file). Alone, with Node 24
(`.nvmrc`), once `npm install` has run at the root:

```sh
npm run dev -w pta-admin-portal     # its server (restarted on change) in front of ng serve on :4203 (live reload)
npm test -w pta-admin-portal        # type check and tests (vitest, the services stubbed)
npm run build -w pta-admin-portal   # webui/dist and dist/server.mjs, one bundle: no node_modules needed to run it
```

The services and Zitadel must run for the pages to show data. Its server is TypeScript (Express, `src/`), built on
[pta-portal-kit](../pta-portal-kit/README.md); the SPA is Angular, in `webui/`,
with [pta-webui-kit](../pta-webui-kit/README.md) for what the portals' pages share.

## Scenarios

`features/` tells what the platform's operator does (the businesses, their owners, their brand files, the fees), and
runs in a browser against this console, with pta-tenant and pta-invoicing played by Microcks
([why](../docs/architecture/0015-acceptance-tests.md)) and the sign-in service by `features/steps/accounts.ts`. With
Docker started, from the repository's root:

```
npx playwright-core install chromium-headless-shell          # once
npm run build:webui -w pta-admin-portal                      # after each change of the pages
npm run test:acceptance -w pta-admin-portal                  # reports in target/cucumber
```

## Image

`Dockerfile`, from the build (CI: `ci-admin-portal.yml`, pushed for a tag `vX.Y.Z-pta-admin-portal`): Node 24 on Alpine, the site on
:8080, its health checks (`/q/health`) on :9000. `NODE_ENV=production`: the secrets are then required.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `PTA_INVOICING_URL` | `http://localhost:8084` | pta-invoicing |
| `PTA_CUSTOMER_URL` | `http://localhost:8082` | pta-customer, for one e-mail only: that someone's second factor was removed |
| `PTA_PORTAL_ORIGIN` | `https://{host}` (dev: `http://{host}:{port}`) | the address of a business's portal from its host (`{port}`: 8081, 8085, 8087 by portal), which its app comes back to |
| `PTA_CONSOLE_SA_CLIENT_ID`, `PTA_CONSOLE_SA_CLIENT_SECRET`, `PTA_ZITADEL_PROJECT_ID` | `pta-console-sa`; the rest from `scripts/dev-all.sh` | the console's machine user at Zitadel and the platform's project (made by the Zitadel setup) |
| `PORT`, `PTA_MANAGEMENT_PORT` | `8088`, `9008` (image: 8080, 9000) | the site's port, the health checks' |
| `PTA_OIDC_URL`, `PTA_OIDC_CLIENT_ID`, `PTA_OIDC_SECRET` | dev: `http://localhost:8180`, the rest from `scripts/dev-all.sh` | the identity provider (Zitadel, its root URL) and the id and secret of the app `pta-console` (made by the Zitadel setup, see [pta-auth](../pta-auth/README.md)) |
| `PTA_SESSION_SECRET` | the app's secret | seals the session cookie; the same on every instance |
| `PTA_TENANT_URL` | `http://localhost:8086` | pta-tenant |
| `PTA_REQUIRE_MFA` | `false` (`scripts/dev-all.sh`: `true`) | whether nothing opens without a second factor at sign-in ([0022](../docs/architecture/0022-a-second-factor.md)); the sign-in pages ask for it by `PTA_MFA_PORTALS` ([pta-login](../pta-auth/login/README.md)) |
| `PTA_CALLER_KEY` | none in development | its key for the services, which refuse whoever has none ([0018](../docs/architecture/0018-known-callers.md)) |
| `PTA_BEHIND_PROXY` | `false` | behind a reverse proxy (forwarded headers; secure cookies) |
| `PTA_PORTAL_LANGUAGES`, `PTA_PORTAL_DEFAULT_LANGUAGE` | `fr,en,de,es,pt`, `en` | the languages, when the business has none of its own |
