# pta-console
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-console.yml/badge.svg)

The platform operator's console. It hosts the operator's SPA (Angular, in `src/main/webui`, served by Quinoa) and runs
the platform's businesses: it stores no data of its own.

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

`scripts/dev-all.sh` starts it on http://localhost:8088 with the rest of the stack; sign in as `olga` (test credentials
in `pta-auth/realm/dev/pta-realm.json`). pta-tenant registers the dev businesses again from `instances/` at each start:
changes made in dev last until then.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `PTA_TENANT_URL` | `http://localhost:8086` | pta-tenant |
| `PTA_INVOICING_URL` | `http://localhost:8084` | pta-invoicing |
| `PTA_CUSTOMER_SITE` | `https://{host}` | a business's customer site from its host, for its sign-in pages (logo, colours, way back) |
| `PTA_OIDC_URL`, `PTA_OIDC_SECRET` | | the realm (e.g. `https://auth.example/realms/pta`) and the secret of client `pta-console`; the admin API is reached at the same Keycloak |
| `PTA_BEHIND_PROXY` | `false` | behind a reverse proxy (forwarded headers) |
