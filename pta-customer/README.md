# pta-customer
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/customer.yml/badge.svg)
The participants of each business, with their subscriptions, passes and requests at the desk. Every call names its
business in the `X-PTA-Tenant` header (see [pta-common](../pta-common/README.md#tenants)); a business never sees
another's participants. A `pta.booking` message is applied in the business it names (`tenant`); one sent before
messages named theirs belongs to `pta.tenant.legacy` (`PTA_TENANT_LEGACY`, by default `francois-marques`). In dev
and test, `DevSeed` writes François Marques' participants (Alice, Bob) and Luisa Castañeda's (Camille, Sofia, each
with a 10-class card).

**Trying the business**: an article tagged `TRIAL` in pta-shopping is for newcomers, who have never been a customer
of the business: no subscription ever, whatever its state, and no request waiting for another article. Asking for it
at the desk is refused otherwise (409 `TrialForNewcomers`), and `GET /customers/{id}/purchases/eligibility` answers
`possible: false, reason: TRIAL_TAKEN` (pta-invoicing asks it before a payment; `OVERLAP` for an overlapping
subscription). A trial already paid for is recorded anyway. `GET /customers/{id}/purchases/newcomer` tells whether the
customer may still take it.

**Free passes**: the business may give a customer one session of an article tagged `SESSION`, within a month from today
(`POST /customers/{id}/free-passes`, the owner's in the back office). It is a subscription to the session's own article,
marked `offered`, with one credit: pta-booking spends it before anything sold, once the
session is confirmed; until then the booking reserves it (another one is refused, `FreePassReserved`). One unused pass per session article at a
time (409 `FreePassAlreadyHeld`); a newcomer given one may still take the trial.

## Storage

PostgreSQL, schema `customer` (see [pta-storage](../pta-storage/README.md)): `customer`, a customer with their
subscriptions and requests as one JSONB document. In production: `PTA_POSTGRESQL_HOST` (`_PORT`, `_DATABASE`),
`PTA_CUSTOMER_DB_USER`, `PTA_CUSTOMER_DB_PASSWORD`. `mvn verify -Pmongodb` builds and tests the MongoDB adapter
instead.
