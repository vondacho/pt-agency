# 0002 A registry of businesses; portals find their business by host

**Status:** Accepted, 2026-12-03; amended by [0008](0008-node-portals.md): the portals' names, and finding the business is
pta-portal-kit's, no longer pta-common's

## Context

A business's identity (name, currency, languages, brand, what it offers, its domain names) lived in per-instance
configuration files read at start.

## Decision

**pta-tenant** registers the businesses: name, status, currency, offer (appointments, group classes, passes), brand and
brand files, and the hosts its portals answer at (one host may serve several portals). The portals (pta-www,
pta-backoffice, pta-workspace) find the business of each request by its host (`GET /tenants/by-host/{host}?portal=`),
cached a minute (pta-common `tenant.edge`, build property `pta.tenant.edge=true`); a host nobody registered answers 404,
a suspended business's portals 503. A portal may still serve one fixed business (`pta.tenant`).

## Consequences

- No code names a brand; a new business needs no deployment, only its registration and its DNS.
- In development, businesses come from instance folders, imported at pta-tenant's start: the made-up ones of the seeds
  (`pta-tenant/dev-instances/`) and, if any, those of `.instances/`.
- pta-invoicing asks pta-tenant a business's currency.
