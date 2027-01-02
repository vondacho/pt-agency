# pta-customer
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-customer.yml/badge.svg)
The participants of each business, with their subscriptions, passes and requests at the desk. Every call names its
business in the `X-PTA-Tenant` header (see [pta-common](../pta-common/README.md#tenants)); a business never sees
another's participants. A `pta.booking` message is applied in the business it names (`tenant`); one sent before
messages named theirs belongs to `pta.tenant.legacy` (`PTA_TENANT_LEGACY`, by default `unnamed-business`). In dev
and test, `DevSeed` writes Fabien Gérard's participants (Alice, Bob) and Lucia Núñez's (Camille, Sofia, each
with a 10-class card).

**Passes**: pta-booking's events take a session from the pass that pays for it, and give it back. What happened last to a
session counts (`occurredAt`), however often the events come and in whatever order. A session the *business* cancelled can
be used for 14 more days at least: the pass's last day moves if it ends before. One subscription or pass per article at a
time, but a pass used up counts no more: another can be bought, or received as a gift, from today. Changes made to a customer
at the same moment are all kept (`CustomerRepository.change`). See
[the scenarios](src/test/resources/features/passes/use-a-pass.feature).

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

## Gifts

A pass or a subscription offered to an e-mail address (`POST /gifts`, with `giver`: their `kind`, like an inviter's), by a
link (`https://<site>/gift#<token>`) that works once, for one year, for whoever has it, a customer already or not.

- Subscriptions and passes on sale to customers only, no trials. Name, duration and sessions are fixed that day: later
  changes to the article do not matter. The subscription starts the day the link is used, or the day after the one held
  for the same article ends, unless that one is a pass used up.
- The owner's is free: its e-mail leaves at once, and it is not kept if the mail server refuses it. Anyone else's is
  `UNPAID` until `PUT /gifts/{id}/payment/{order}`, idempotent and to be asked again after a failure. One not paid within
  8 days is removed.
- The giver's message: 300 characters, no links; the e-mail shows it as written.
- `POST /gifts/{id}/resend` sends another link, to another address if given, 3 times at most; the former stops working,
  unless the mail server refuses the new one. `DELETE /gifts/{id}` while it is not used; with `giver`, only one
  not paid (`GiftPaid`, 409): the owner cancels and refunds a paid one.
- `POST /gifts/acceptance` takes the link for the customer, then gives the subscription: one, however often they ask.
- Invitations and gifts share the 50 e-mails a day per business, checked when offering; a gift paid is always sent.
- The address and the message are erased each day once the link is used, cancelled or expired.

## Rewards

What a client gets for a new client they brought: as the owner decides (`PUT /reward-settings`), nothing until then.
Never for the owner, the staff or a coach.

- **For an invitation** (`forInvitations`): one free session, once the invited person has a booking confirmed with their
  free pass (pta-booking's `SubscriptionCharged`). The client chooses it among the sessions offered to invited people
  (`POST /rewards/{id}/choice`), within a year: a free pass, valid one month from that day.
- **For a gift** (`forGifts`, by article): months for a subscription (12 at most), sessions for a pass (50 at most), once
  someone who never was a client uses it. What was set the day the gift was offered counts. Months start after what the
  client holds for the article; sessions are a pass of their own, usable at once, for the article's duration.
- One per invitation or gift, whose id it has, and so has the subscription it gives: however often an event comes. Kept
  when the friend cancels. A subscription earned is marked `reward`; it takes nobody's trial away.
- `GET /rewards` (`client`: only theirs) names the new client: the portals never tell a client who it is.
- The client is told by e-mail, in the business's first language, within a minute; one the mail server refuses is tried
  again each hour for a day. These e-mails do not count in the 50 a day.

## News of a session

A client is told by e-mail when the business cancels or moves a session they are to come to, when they get a seat from the
waiting list, when a session waiting for enough people is confirmed, and when someone else leads their personal training.

- pta-booking says so (`pta.booking.ClientNews`, a durable consumer of its own, `pta-customer-news`): one message per
  client and action, with all the e-mail needs, since a cancelled session no longer exists.
- In the language the client last used on the customers' portal (`PUT /customers/{id}/language`), else the business's first.
- Saved first, its id the message's: told once, however often the message comes. Sent within a minute; one the mail
  server refuses is tried again every 5 minutes for an hour, then each hour, for 3 days at most and never once the
  session has started.
- Its content is erased once sent, or too late; the id stays 20 days, longer than NATS keeps the message.
- A demonstration business sends none. These e-mails do not count in the 50 a day.

## The team

`POST /team-welcomes` with `{"address", "roles": ["COACH", "STAFF"]}` tells someone who has an account already that they
now work for the business too, with the way to its coach workspace and its back office (`PTA_TEAM_WORKSPACE`,
`PTA_TEAM_BACK_OFFICE`, `{host}` their host in pta-tenant); 502 `EmailNotSent` when it did not leave. New people are
invited by Zitadel instead. Nothing is stored.

`POST /second-factor-removals` with `{"address", "language"?}` tells someone, of the team or a client, that the second
factor of their account was removed, and what to do if they did not ask for it; 502 `EmailNotSent` likewise.

## E-mails

E-mails go from the platform's mailbox (`PTA_SMTP_HOST`, `_PORT` (587, STARTTLS), `_USER`, `_PASSWORD`, `_FROM`) in the
business's name, answers to its contact address, in the language chosen among its own (pta-tenant, `PTA_TENANT_URL`). In
development they go to GreenMail: http://localhost:8090. See
[0011](../docs/architecture/0011-invitations-and-emails.md).

## Closing an account

`GET /customers/{id}/closure` says what closing the account changes, `POST` closes it (`{"by": "CLIENT"}` or `OWNER`),
`DELETE …?by=` opens it again; what the owner closed, only the owner opens (`ClosedByBusiness`). A closed account buys,
asks, invites and offers nothing (409 `AccountClosed`), and is told by `closing` in `GET /customers/{id}`.

- Closing cancels the requests waiting and the invitations sent whose link works, then asks pta-booking to cancel the
  sessions to come (`PTA_BOOKING_URL`) and pta-training to erase the training profile (`PTA_TRAINING_URL`): at once, 4
  seconds at most, then each minute (`settle-closures`) until both answered (`settled`).
- Once pta-booking answered, one e-mail tells the client what was cancelled, what is kept and until when, and how to come
  back.
- `POST /customers/{id}/erasure`, the back office's only, does the same at once for who asks for it, once the account is closed
  (`AccountNotClosed`) and its closing settled (`ClosingUnderWay`). Who does not answer is asked again each day.
- The name and contact details are kept two years (`pta.closure.kept`), then erased each day (`forget-former-clients`), here,
  on what the client offered, in pta-booking and in pta-training. `closing` then says `erased`, there is no name any more, and
  the account neither changes nor opens again (409 `AccountErased`); the passes stay. See
  [0019](../docs/architecture/0019-closed-accounts.md) and
  [the scenarios](src/test/resources/features/accounts).

## Tests

`AcceptanceTest` runs the scenarios of `src/test/resources/features` through the API and pta-booking's events, and writes
`target/cucumber/pta-customer.html`. pta-shopping, pta-tenant, pta-booking and pta-training are played by Microcks, from their `doc`
([why](../docs/architecture/0015-acceptance-tests.md)). Passes and trials, free passes, gifts, invitations and what they
bring, and news of sessions are told there. One scenario only:
`mvn test -Dtest=AcceptanceTest -Dcucumber.filter.name='.*used them all'`.

`CustomerIT` tells a short story from outside, on what is deployed: with `mvn verify` the Java package, with
`mvn verify -Dnative -Dquarkus.native.container-build=true` the native executable ([when](../README.md#run-locally)). A new
table needs its line there.

## Storage

PostgreSQL, schema `customer` (see [pta-storage](../pta-storage/README.md)): `customer`, a customer with their
subscriptions and requests as one JSONB document; `invitation` and `invitation_settings`; `gift`; `reward` and `reward_settings`;
`news`, what clients are still to be told. In production: `PTA_POSTGRESQL_HOST` (`_PORT`, `_DATABASE`),
`PTA_CUSTOMER_DB_USER`, `PTA_CUSTOMER_DB_PASSWORD`. `mvn verify -Pmongodb` builds and tests the MongoDB adapter
instead.
