# pta-booking
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-booking.yml/badge.svg)

## Several businesses

Every call names its business in the `X-PTA-Tenant` header (see [pta-common](../pta-common/README.md#tenants)):
sessions, instructors, venues, availabilities and agenda locks are each business's own, and pta-booking passes the
header on when it asks pta-customer and pta-shopping. Each message on `pta.booking` carries the business in its
`tenant` field (kept in the outbox too), for the consumers to act in it. The expired holds are removed every few
minutes for each business having some (`HoldCleanup`).

## Coaches

An instructor may name the coach's account on the platform (`account`, the identity provider's subject): the same
account in every business the coach works for, each with an instructor of its own. The coach workspace finds the coach
with `GET /instructors?account=<sub>` (none or one) and their sessions with `GET /sessions?instructor=<id>`
(appointments included with `appointments=true`). In development Léa (`c000…0001`) coaches for both businesses, Marco
(`c000…0002`) for Fabien, Lucia (`c000…0003`) for herself.

Who coaches is the owner's to say (the back office's Team page): `GET /instructors/accounts` lists the instructors with
their account; `POST /instructors` with `{"name", "account"}` makes one (201), or finds who they are here already (200),
including someone who left and comes back; with `instructor`, an instructor who had no account gets it and keeps their
sessions and ratings. `POST /instructors/{id}/departure`: their sessions to come stay planned without an instructor, and
their account opens nothing here any more; past sessions keep their name (`GET` counts first, changing nothing).

## Series

`POST /sessions/series` with `{"session": {…}, "days": ["2027-01-06", …]}` schedules the session on each day (at most
104), all of them or none; they share a `series`. `GET /sessions/{id}/following` lists a session and the later ones of
its series. `PUT` and `DELETE /sessions/{id}?following=true` change or remove them together: only what changes in the
session changes in the later ones (a change of day moves each by as many days), so what was arranged for one date stays,
and if one of them refuses, e.g. more seats booked than the new maximum, none changes. The MongoDB adapter has no
transaction: there, those saved before a failure stay. A session without a `location` takes its venue's name; sessions tell their `venue`'s id.

## Cancelling a session

`DELETE /sessions/{id}` cancels what the business had planned, whatever the clients' own deadline. Each booking is
cancelled and what paid for it given back (`SubscriptionCredited`, or `PaidBookingCancelled` for pta-invoicing to
refund), except for who was marked `ATTENDED`; `SubscriptionCredited` says `byBusiness` for who loses a seat, which
pta-customer lets use their pass a little longer. Nobody moves up from the waiting list. Mark who came before removing a
session that took place: the others are given theirs back. See
[the scenarios](src/test/resources/features/planning/cancel-a-session.feature).
`POST /sessions/{id}/cancellation` does the same with `{"word": "…"}`, a word to the clients: 300 characters, no links
(`WordInvalid`).

## Closing an account

`GET /participants/{id}/closure`: the sessions to come a client has booked, and what cancelling each gives back (`given`:
`PASS`, `PAYMENT`, `NOT_CHARGED`, `TOO_LATE`). `POST` with `{"before": "…"}`, the time the account was closed, cancels those
booked until then, and the slots held but not paid. In time, the first in line gets the seat; too late, the seat is free and
nothing is given back. pta-customer's to call only. Who closed their account books nothing (409 `AccountClosed`). See
[the scenarios](src/test/resources/features/booking/close-an-account.feature).

Two years later, `POST /participants/{id}/erasure` erases where the client lives and the notes of their personal trainings; the
sessions stay ([the scenarios](src/test/resources/features/booking/erase-a-former-client.feature)).

## Telling the clients

`ClientNews` says what a client is to be told by e-mail, which pta-customer writes: a session **cancelled**, **moved** (its
day, time, venue or room; `word` in `PUT /sessions/{id}`), a **seat** from the waiting list, or a session **confirmed** once
enough people booked. One message per client, action and kind, whatever the number of sessions, saved with the change; it
holds all there is to say, a cancelled session being no more. The client of a personal training is also told when **someone
else leads it** (`COACH`, or with `MOVED` when both change), not when its coach leaves and nobody has it yet. Not told: who did it themselves, who came already, anyone of
a session which has started, and other changes (title, note, instructor, seats). See
[the scenarios](src/test/resources/features/booking/clients-are-told.feature).

## Tests

`AcceptanceTest` runs the scenarios of `src/test/resources/features` through the API and writes
`target/cucumber/pta-booking.html`. pta-customer and pta-shopping are played by Microcks, from their `doc`
([why](../docs/architecture/0015-acceptance-tests.md)). One scenario only:
`mvn test -Dtest=AcceptanceTest -Dcucumber.filter.name='.*waiting list'`.

`BookingIT` tells a short story from outside, on what is deployed: with `mvn verify` the Java package, with
`mvn verify -Dnative -Dquarkus.native.container-build=true` the native executable ([when](../README.md#run-locally)). A new
table needs its line there.

## Venues

`PUT /venues/{id}` registers or changes a venue: `name`, `address`, `accessNotes`, `mapUrl`, `position`
(`{"latitude": 46.5147, "longitude": 6.6219}`, in degrees; both or none) and `country` (two letters, `CH`). It replaces the whole venue: a field left out is
removed.

## Equipment

What the business owns, by kind (`equipment`): how many are at each venue, or without a fixed place, in each health
(`GOOD`, `WORN`: still used, `TO_REPAIR`: not used).

| | |
|---|---|
| `GET /equipment`, `GET /equipment/{id}` | the kinds by name, the archived ones too, with their `stock` |
| `PUT /equipment/{id}` (`name`, `note`, `archived`) | registers or changes a kind; never its counts |
| `POST /equipment/{id}/entries` | changes the counts: `ADDED`, `REMOVED` (with a `reason`), `MOVED`, `HEALTH`, `COUNTED` (the `quantity` replaces the one known), or notes that some were `USED` (on a `day`; no count changes) |
| `GET /equipment/{id}/entries?limit=` | its history, the latest first (100, at most 500) |
| `DELETE /equipment/{id}` | one nothing happened to (409 `EquipmentHasHistory`: archive it) |

Each change is a line of the history, saved with it or not at all (the MongoDB adapter has no transaction: a failure in
between leaves the change without its line), and never changed afterwards. A line says who (`by`, told by the portal) and
keeps the venue's name of that day. More than there are is refused (409 `NotEnoughEquipment`). When a venue is removed, what
was there has no fixed place any more. See [0014](../docs/architecture/0014-equipment.md).

**Labels, prices and maintenance**, all optional, said of a kind with `PUT /equipment/{id}` (left out: as it is):

| | |
|---|---|
| `labelled` | each piece has a number, never used again, and its place, health and history (`GET /equipment/{id}/entries?piece=3`). A change then names its pieces (`pieces`), and there is no `COUNTED`; the counts are the pieces'. 500 pieces at most |
| `lifeYears` (0: none) | the value goes evenly to nothing over it, from the day bought |
| `maintenanceMonths` (0: none) | `maintenanceDue`: so many months after it was last done, else after the oldest purchase, else after it was said |
| `POST /equipment/{id}/maintenance` (`day`, `note`, `cost`, `by`) | it was done: a line of the history |
| `POST /equipment/{id}/entries` with `bought`, `price` (`ADDED`) | when those added were bought (default: today), and what one cost |
| `POST /equipment/{id}/purchases`, `PUT /equipment/{id}/purchases/{purchase}` (`bought`, `price`) | the same, told or corrected later |
| `GET /equipment-value?on=` | what each kind cost and is worth on the day, and how many are without a price |

Pieces leave with their own purchase when numbered; else those of no known purchase first, then the oldest. Who may see
the money is the portal's to check: every answer has it. Kinds stored before this read as having none of it.

What the classes need of it, and what comes from that:

| | |
|---|---|
| `GET /equipment-needs`, `PUT /equipment-needs/{article}` (`needs`: `equipment`, `quantity`, `per`: `PARTICIPANT` or `SESSION`) | what each session of a class needs |
| `GET /equipment-needs/sessions/{id}` | what a session needs for those who booked |
| `GET /equipment-shortages?from=&to=` | what the sessions to come will lack if they are full (without a maximum: for those who booked), over 43 days at most |
| `GET /equipment/{id}/usage?from=&to=` | how often it was used, by venue and by class |
| `GET /equipment-reports`, `POST /equipment-reports` | what coaches found damaged or missing in a session: no count changes |
| `POST /equipment-reports/{id}/settlement` (`change`, as for an entry: `HEALTH` or `REMOVED`; none: nothing was wrong) | settles one, once |

- **Usage**: every hour (`pta.equipment.usage-every`), the sessions up to yesterday write a `USED` line each, once: for the
  participants with a seat, less the no-shows. Nothing for a session under its minimum, where nobody came, held before its
  class's need was told, or remote. It looks 7 days back, so that a stop loses nothing.
- **Shortages**: sessions at the same time share what is good or worn at their venue, then, between venues, what has no
  fixed place. A shortage blocks nothing.

## Personal trainings, for the business

`GET /sessions?appointments=true` and `GET /sessions/{id}/details?appointments=true` also give the personal trainings, each
with its `client`; `heldUntil` tells one its client is still paying for. The business may change the day, the times, the
instructor and the note: `PUT /sessions/{id}` leaves the title, the place and the seat as the client booked them. While it is
being paid, nothing changes and it cannot be cancelled (409 `BeingPaid`); not paid in time, it is no longer listed. See
[the scenarios](src/test/resources/features/planning/personal-trainings.feature).

## Assigning an instructor

`PUT /sessions/{id}/instructor` with `{"instructorId": "…"}` (null: nobody), and `?following=true` for the later sessions
of the series which had the same instructor, or none as well; `word`: to the client of a personal training, who is told. With `refuseBusy=true` (also on `POST /sessions`,
`POST /sessions/series` and `PUT /sessions/{id}`), an instructor who already leads another session at that time gets a
409 `InstructorBusy` with those sessions (`clashes`) and nothing is saved; without it, the check is not made. Only the
business's own sessions are looked at, not those the coach leads elsewhere. A session without an instructor takes nobody's
time: appointments can be booked then.

## Ratings and proposals

The business's staff rate how well an instructor leads each class (article), from 1 to 5: `GET /ratings`,
`PUT /instructors/{id}/ratings` with `{"scores": {"<article>": 4}}` (replaces them all). Only the current rating is kept,
and it goes with the instructor. For the back office only.

`GET /sessions/proposals?from&to` gives, for each session without an instructor, those free then (leading no other
session of the business, not on a day off and, for a personal training at home, visiting there), the best one first. The priority is the rating, 3 when not rated, less half a
point per session (appointments included) they already lead that week: one point of rating is worth two sessions
(`Candidate`). Nobody is assigned by it.

## Attendance

Once a session has started, the coach tells who came: `PUT /sessions/{id}/bookings/{participant}/attendance` with
`{"attendance": "ATTENDED"}`, `"NO_SHOW"`, or `null` to clear it; only for a participant who had a seat (422 before
the start or for the waiting list). The bookings (`GET /sessions/{id}/bookings`) carry it. Seeded: yesterday's small
group (`…0011`, one came, one did not) and this morning's mobility (`…0012`).

## Where a coach coaches

`GET /platform/instructors?account=<sub>` (no `X-PTA-Tenant`: the platform's own query, across businesses): every
business whose instructor names the platform account, with that instructor (`business`, `id`, `name`). The coach
workspace builds a coach's agenda across businesses from it.


## Events

pta-booking's domain events go to the other services on NATS JetStream
([ADR 0009](../docs/architecture/0009-nats-jetstream-events.md)): stream `PTA_BOOKING`, subject
`pta.booking.<the event's type>`, `Nats-Msg-Id` the event's id (a resend within 2 minutes is stored once). In
production: `PTA_NATS_URL`, `PTA_NATS_USERNAME`, `PTA_NATS_PASSWORD`.

## Storage

PostgreSQL, schema `booking` (see [pta-storage](../pta-storage/README.md)): `session` (a session and its bookings, a
JSONB document saved only if unchanged since read), `instructor`, `rating`, `venue`, `availability`,
`equipment` with its history (`equipment_entry`), the classes' needs (`equipment_need`) and the coaches' reports
(`equipment_report`), `agenda` (an instructor's
day, claimed by raising its version) and `outbox` (what happened to a session,
saved in the same transaction as the session and removed once JetStream stored it: sent at once, and what is left every
30 seconds; [the scenarios](src/test/resources/features/booking/nothing-is-forgotten.feature)). In production:
`PTA_POSTGRESQL_HOST` (`_PORT`, `_DATABASE`), `PTA_BOOKING_DB_USER`, `PTA_BOOKING_DB_PASSWORD`. The seeds (`DevSeed`,
and the tests' `TestSeed`) go through `SeedWriter`, the same with either storage; `mvn verify -Pmongodb` builds and
tests the MongoDB adapters instead.
