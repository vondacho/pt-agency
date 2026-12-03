# pta-common
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/common.yml/badge.svg)

Domain building blocks shared by the services (entities, value objects, problems, attribute filters), and what
makes a service serve several businesses at once.

## Tenants

Several businesses (coaches, studios) share one deployment of each service. A business is a **tenant**, named by an
immutable slug (`TenantId`, e.g. `francois-marques`). Every document, call and message belongs to one tenant.

| Piece | What it does |
|---|---|
| `TenantRequestFilter` | reads the tenant of each call from the `X-PTA-Tenant` header; a call without it is refused (400), except `/webhooks/…` |
| `TenantContext` | the tenant of the current request (request scoped); `current()` fails when there is none, so no query runs without tenant |
| `TenantHeadersFactory` | passes the tenant on: `@RegisterClientHeaders(TenantHeadersFactory.class)` on each REST client to another service |
| `Tenants.run(tenant, work)` | work outside a call (a message, a scheduled job) for the tenant named by the message or the document |
| `TenantOpenApiFilter` | documents the header: `mp.openapi.filter=ch.obya.pta.common.tenant.TenantOpenApiFilter` |

A service becomes tenant-aware this way (pta-shopping is the reference):

1. each document gets a `tenantId`; the repository adapter puts `Filters.eq("tenantId", …)` in **every** query,
   including the lookups by id, and saves with a `replaceOne` filtered on `_id` and `tenantId` (upsert): an id taken
   by another tenant then fails on the key instead of being overwritten;
2. a changeset `2.0.0-tenant` backfills the documents stored before with the change-log parameter
   `pta.tenant.legacy` (`PTA_TENANT_LEGACY`, by default `francois-marques`) and starts every index with `tenantId`;
3. `DevSeed` seeds both businesses, and a `TenantIsolationTest` shows that neither sees nor changes the other's data.

pta-common is a bean archive (`META-INF/beans.xml`): the services discover its beans and providers.
