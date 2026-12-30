# 0018 The services answer the callers they know

**Status:** Accepted, 2026-12-30.

## Context

The services are reached inside the cluster only, and took that for enough: whoever was inside could read and change any
business's data, clients' health answers included, by naming the business in a header. The portals check the people; the
services checked nobody.

## Decision

- **Every call says who makes it, and proves it**: `X-PTA-Caller` and `X-PTA-Caller-Key`, checked before anything else
  (pta-common, `caller`). 401 without the right key, 403 for what is not for this caller.
- **One main key, a key for each caller**: HMAC-SHA256 of the caller's name with the main key. The services hold the main
  key; the portals and the sign-in pages, which face the Internet, hold their own only, and can pass for nobody else.
  Adding a caller needs no new Secret for the services.
- **Each caller, what it needs**: who may call is written in each service's settings. Only the console and the back office
  change a business; only the console reads every business's fees; the back office does not get the health answers
  ([0006](0006-health-data-anamnesis.md)).
- **Refusing is the default**: a service without the main key does not start. `PTA_CALLERS=tell` answers and warns, to
  bring keys into service without stopping anything; `off` is for the tests of what a service does, and for one service
  in development.
- **Stripe has no key**: it signs what it sends. The health checks are on a port of their own, without one.
- **Nothing more to forget**: `scripts/dev-all.sh` starts everything asking, so each night's journeys fail when a call
  is not signed.

## Consequences

- A key says which part of the platform calls, not which person: the portals still check who is signed in, and what they may.
- The keys travel unencrypted inside the cluster, as everything there does: whoever can listen to its network can read them.
- One service taken over holds the main key, and can pass for anybody. Certificates for each pair (mTLS, a service mesh)
  would answer both; too much to run for a platform of this size.
- Zitadel could have given tokens to the services as it does to people: every call would then depend on it.
