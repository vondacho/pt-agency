# 0008 The portals are Node servers in front of their Angular apps

**Status:** Accepted, 2026-12-09. Amends [0003](0003-three-portals-per-business.md) (the portals' names and technology).
Keycloak was since replaced by Zitadel ([0010](0010-zitadel-project-roles.md)).

## Context

Each portal (the customers' site, the back office, the coaches' workspace, the operator's console) was a Quarkus
application serving its Angular app through Quinoa, with Quarkus OIDC for the sign-in and REST clients to relay the
SPA's calls to the services. The portals hold no data and no business rules: they sign people in, find the business of
the request and relay. A JVM and a Maven build per portal, and Quinoa between Angular and its tools, cost more than
that work needs; the portals' code and their SPA are better in one language, with the Angular tools used as they are.

## Decision

- Each portal is a **Node server in TypeScript** (Express) serving its Angular app as a **backend for frontend**, no
  server-side rendering: `pta-customers-portal` (was pta-www), `pta-backoffice-portal` (pta-backoffice),
  `pta-coaches-portal` (pta-workspace) and `pta-admin-portal` (pta-console).
- What they share is **pta-portal-kit**: the OpenID Connect sign-in as a confidential client with PKCE (openid-client),
  the session in a sealed HttpOnly cookie (no token in the browser), the business of the request (fixed, or by host from
  pta-tenant, with the Keycloak organization asked at sign-in), the roles in it, the relays with `X-PTA-Tenant`, problem
  documents, the SPA, health checks.
- The portals keep their API as it was (paths, answers, messages, the `X-PTA-Request` header): the Angular apps move
  unchanged. Their clients in Keycloak keep their ids (`pta-www`, `pta-backoffice`, `pta-workspace`, `pta-console`).
- One npm workspace at the repository's root (Node 24, `.nvmrc`); each SPA was its own package (`<portal>/webui`),
  part of its portal's since [0020](0020-shared-webui-kit.md). A
  portal builds into one file (`dist/server.mjs`, esbuild) and its SPA; the image is Node on Alpine, the site on :8080,
  health on :9000, as before.
- In development, Keycloak is a container of its own (since then a service of `compose-devservices.yml`), no longer a
  Dev Service of pta-www.

## Consequences

- The services stay Quarkus; the portals no longer depend on pta-common's portal code (its `edge` package, now unused
  by them).
- Tests stub the services over HTTP (the kit's `Stub`, as WireMock did) and make sessions from claims.
- `PTA_SESSION_SECRET` is new: the same on every instance of a portal (else its client secret seals the sessions).
- The old modules and their CI workflows are removed once the new ones are in place.
