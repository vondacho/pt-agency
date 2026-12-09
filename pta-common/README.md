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

### In a portal

**No module uses this part any longer**: the portals are Node servers since [ADR 0008](../docs/architecture/0008-node-portals.md),
and [pta-portal-kit](../pta-portal-kit/README.md) does the same for them. The `edge` package is kept until it is
removed; what follows describes it.

The Quarkus portals were not called with a tenant: they found it by the host they were reached at. With the build property `pta.tenant.edge=true`, `TenantRequestFilter` is off and
`edge.EdgeTenantFilter` sets the tenant of each API call instead:

| Setting | Purpose |
|---|---|
| `pta.portal` | `WWW`, `BACKOFFICE` or `WORKSPACE`: which of the business's portals this is |
| `pta.tenant` | when set, always this business (one portal per business); empty: the business whose portal answers at the host |
| `quarkus.rest-client.tenant.url` | pta-tenant, which registers the businesses and their hosts (`edge.TenantRegistry`) |
| `pta.tenant.cache` | how long a host's business is kept (default 60s) |
| `pta.portal.languages`, `pta.portal.default-language` | the portal's languages (default `fr,en,de,es,pt`, `en`) when its business has none in pta-tenant: `CurrentBusiness.languages()` |
| `pta.portal.public-url` | the portal's address when it serves a fixed business (else the address it was reached at, `CurrentBusiness.publicUrl()`) |

A host no business's portal answers at gets 404. `edge.CurrentBusiness` holds the business as registered (name,
currency, offer, brand, brand files); `TenantHeadersFactory` names it to the services as for a service.

#### Who may do what, per business

People sign in once for the whole platform (one Keycloak realm). Each business is a Keycloak **organization** (alias
= the business's slug) whose groups are the roles it gives: `owner` (its money and settings, e.g. its payments; an
owner is staff too), `staff` (its back office) and `coach` (its coach workspace). A suspended business's portals
answer 503. The portals ask for the scope `organization:*`; the `organization` claim then reads
`{"francois-marques": {"groups": ["/coach"]}, "luisa-castaneda": {"groups": ["/staff", "/coach"]}}`.

`edge.BusinessRoles` (a security identity augmentor) gives a signed-in person the roles they have in **the business
of the request** only, before the HTTP permissions are checked: `roles-allowed=staff` on a back office means staff of
that business. `staff` or `coach` granted any other way (realm roles of an older realm) are dropped.
`edge.BusinessSignIn` (an OIDC tenant resolver) signs in for the business of the host: it asks for that business's
organization only (`organization:<slug>`), so that the sign-in pages are the business's and the claim holds the
person's roles there. `edge.Memberships` reads the claim, e.g. every business a coach works for. A REST client method may name the business
itself (`@HeaderParam(TenantContext.HEADER)`); `TenantHeadersFactory` then keeps it.

Paths under `/webhooks/` (they find their tenant in what they receive) and `/platform/` (the operator's queries across
businesses, e.g. pta-invoicing's fees) need no tenant.

pta-common is a bean archive (`META-INF/beans.xml`): the services discover its beans and providers.
