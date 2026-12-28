# pta-tenant
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-tenant.yml/badge.svg)

The registry of the businesses on the platform (coaches, studios): for each, its slug (the `X-PTA-Tenant` the other
services know it by), name, status, currency, offer (`APPOINTMENTS`, `GROUP_CLASSES`, `PASSES`), brand (what an
instance's `pta.brand.*` held) and the hosts of its three portals: `WWW` (customers), `BACKOFFICE` (the owner),
`WORKSPACE` (the coaches). Its brand files (logo, banners with their size, favicon, `theme.css`, `messages.json`) are
stored with it. An internal API, as the other services'; dev port 8086.

| Call | What |
|---|---|
| `GET /tenants/by-host/{host}?portal=WWW` | the business a portal serves at a host (a port is ignored): how the portals find theirs |
| `GET /tenants`, `GET /tenants/{id}` | the businesses |
| `PUT /tenants/{id}` | registers (201) or changes (200) one; 409 when another's portal already answers at one of its hosts |
| `GET /tenants/{id}/assets`, `GET`/`PUT`/`DELETE /tenants/{id}/assets/{file}` | its brand files |

## From the instance folders

At start, pta-tenant registers the businesses of the instance folders under `PTA_TENANT_IMPORT_DIR`
(`.instances/<slug>/`: `application.properties` and `brand/`, see the [root README](../README.md)), besides
`pta.brand.*`:

| Setting | Purpose |
|---|---|
| `pta.tenant` | the slug (default: the folder's name) |
| `pta.tenant.offerings` | e.g. `APPOINTMENTS,GROUP_CLASSES,PASSES` |
| `pta.tenant.hosts` | the portals' hosts in production, `portal:host` comma separated, e.g. `www:fabien.example,backoffice:office.fabien.example` |

In production a business already registered is left as it is (the registry is then the source); in development and
test they are registered again at each start: the two made-up businesses of the services' seeds
([dev-instances](dev-instances)), then those of the repository's `.instances/`, if any (real ones, ignored by git). Each business's portals also answer at
`<slug>.localhost` (browsers resolve `*.localhost` to this machine), and the first one's at `localhost`.

| Variable | Purpose |
|---|---|
| `PTA_POSTGRESQL_HOST` (`_PORT`, `_DATABASE`), `PTA_TENANT_DB_USER`, `PTA_TENANT_DB_PASSWORD` | the platform's PostgreSQL database and this service's user; its schema is `tenant`: `tenant` (a row per business, its settings a JSONB document), `tenant_host` (a host of a portal per row: one business each), `asset` (the files, as `bytea`). See [pta-storage](../pta-storage/README.md) |
| `PTA_TENANT_IMPORT_DIR` | folders of instance folders to register at start, comma separated (optional) |
