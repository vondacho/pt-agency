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

**Invitations**: a link sent by e-mail (`POST /invitations`) lets one person register as a new client and get a free pass
for one session of their choice. Internal API: the portals check who invites, and say so (`inviter`: `OWNER`, `STAFF`,
`COACH` or `CUSTOMER`).

- The owner lists the session articles offered (`PUT /invitation-settings`); without any, nobody invites. Clients invite
  only if the owner lets them. A client, a coach and a member of the staff each invite a few people a calendar year, 5
  unless the owner decides otherwise (`GET /invitations/left`); the owner as many as they like. Another link to someone
  they invited that year does not count again. A demonstration business sends none.
- The link (`https://<site>/invitation#<token>`) works once, for 30 days. Only the token's SHA-256 is stored; it comes in
  bodies, never in addresses, which are logged.
- Who works for the business may send another link to an address, which cancels the former. A client is refused an address
  invited before (unless cancelled since; their own even so), or a client's, by the same answer (`AddressNotInvitable`). At most 50 a day per business.
- `POST /invitations/acceptance` takes the link for the customer registering, then gives the pass; when that fails
  (pta-shopping down), the link stays theirs and the same customer asks again: one pass, however often.
- An invitation the mail server refuses is not kept. Accepted is not delivered: a mistyped address shows nowhere but in
  the platform's mailbox, where the refusal comes back.
- Each day, the addresses of links used, cancelled or expired are erased; a keyed hash of each stays, enough to know it
  was invited (`PTA_INVITATION_HASH_KEY`: with another key, that is forgotten).

E-mails go from the platform's mailbox (`PTA_SMTP_HOST`, `_PORT` (587, STARTTLS), `_USER`, `_PASSWORD`, `_FROM`) in the
business's name, answers to its contact address, in the language chosen among its own (pta-tenant, `PTA_TENANT_URL`). In
development they go to GreenMail: http://localhost:8090. See
[0011](../docs/architecture/0011-invitations-and-emails.md).

## Storage

PostgreSQL, schema `customer` (see [pta-storage](../pta-storage/README.md)): `customer`, a customer with their
subscriptions and requests as one JSONB document; `invitation` and `invitation_settings`. In production: `PTA_POSTGRESQL_HOST` (`_PORT`, `_DATABASE`),
`PTA_CUSTOMER_DB_USER`, `PTA_CUSTOMER_DB_PASSWORD`. `mvn verify -Pmongodb` builds and tests the MongoDB adapter
instead.
