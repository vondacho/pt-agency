# pta-common
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-common.yml/badge.svg)

Domain building blocks shared by the services (entities, value objects, problems, attribute filters), and what
makes a service serve several businesses at once.

## Callers

A service answers only the callers it knows ([0018](../docs/architecture/0018-known-callers.md)): `X-PTA-Caller` says who
calls, `X-PTA-Caller-Key` proves it.

| Piece | What it does |
|---|---|
| `CallerRequestFilter` | 401 to whoever has no key or another's, 403 to whom it is not for; `/webhooks/…` excepted |
| `CallerSignature` | signs the calls to another service: `@RegisterProvider(CallerSignature.class)` on each REST client between services, never on Stripe's |
| `CallerKeys` | a caller's key: HMAC-SHA256 of its name with the main key, as `scripts/caller-key.sh` |

In the service's `application.properties`: `pta.callers.allowed`, who may call; `pta.callers.only.<name>.path` (`*` for any
one part), `.methods` and `.callers`, what only some may. `PTA_CALLERS_KEY` is the main key; `PTA_CALLERS` is `refuse`
(the default), `tell` (answers, and warns) or `off` (one service in development, and the tests of what it does). Without the main key, a service that asks does not start.

## Tenants

Several businesses (coaches, studios) share one deployment of each service. A business is a **tenant**, named by an
immutable slug (`TenantId`, e.g. `fabien-gerard`). Every document, call and message belongs to one tenant.

| Piece | What it does |
|---|---|
| `TenantRequestFilter` | reads the tenant of each call from the `X-PTA-Tenant` header; a call without it is refused (400), except `/webhooks/…` and `/platform/…`; not for pta-tenant (`pta.tenant.named=false`) |
| `TenantContext` | the tenant of the current request (request scoped); `current()` fails when there is none, so no query runs without tenant |
| `TenantHeadersFactory` | passes the tenant on: `@RegisterClientHeaders(TenantHeadersFactory.class)` on each REST client to another service |
| `Tenants.run(tenant, work)` | work outside a call (a message, a scheduled job) for the tenant named by the message or the document |
| `TenantOpenApiFilter` | documents the header: `mp.openapi.filter=ch.obya.pta.common.tenant.TenantOpenApiFilter` |

A service becomes tenant-aware this way (pta-shopping is the reference):

1. it stores its documents with [pta-storage](../pta-storage/README.md), each table with a `tenant_id`: every statement
   names the business, including the lookups by id, and an id taken by another tenant fails instead of being overwritten;
   its indexes start with `tenant_id`;
2. in the MongoDB adapters kept for later, the same with `Filters.eq("tenantId", …)`; there, a changeset `2.0.0-tenant`
   gives the documents stored before to `pta.tenant.legacy` (`PTA_TENANT_LEGACY`, by default `unnamed-business`);
3. `DevSeed` seeds both businesses, and a `TenantIsolationTest` shows that neither sees nor changes the other's data.

