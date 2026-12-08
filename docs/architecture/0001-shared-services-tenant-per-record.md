# 0001 Shared services, every record names its business

**Status:** Accepted, 2026-12-03; storage amended by [0007](0007-postgresql-documents.md)

## Context

Each coach ran a whole deployment of their own: databases, Keycloak realm, brand, Stripe keys. A second coach (Luisa:
group classes, CHF, another language and brand) meant a second copy of everything, and each new feature deployed
twice.

## Decision

One deployment of each service (pta-booking, pta-customer, pta-shopping, pta-invoicing) serves every business. A
business is a **tenant**, named by an immutable slug (`francois-marques`). Every document carries `tenantId`; every
call between services names its business in the `X-PTA-Tenant` header (400 without it); every message carries it.
Repository adapters add the tenant to every query, so that no query can forget it, and each module has isolation tests
(another business's records are not found, not changed). Participants are **not** shared between businesses.
Work outside a request (consumers, schedulers) runs with `Tenants.run` in a request context of its own.

## Consequences

- One database per service, as before; indexes start with `tenantId`; data from before belongs to
  `pta.tenant.legacy` (François).
- A service never decides which business it serves: the edge (portals, webhooks) does.
- Paths that act for no business are explicit: `/webhooks/` (the business is found in what is received) and
  `/platform/` (the operator's queries across businesses).
