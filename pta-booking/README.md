# pta-booking
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/booking.yml/badge.svg)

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
(`c000…0002`) for François, Luisa (`c000…0003`) for herself.

## Attendance

Once a session has started, the coach tells who came: `PUT /sessions/{id}/bookings/{participant}/attendance` with
`{"attendance": "ATTENDED"}`, `"NO_SHOW"`, or `null` to clear it; only for a participant who had a seat (422 before
the start or for the waiting list). The bookings (`GET /sessions/{id}/bookings`) carry it. Seeded: yesterday's small
group (`…0011`, one came, one did not) and this morning's mobility (`…0012`).

## Where a coach coaches

`GET /platform/instructors?account=<sub>` (no `X-PTA-Tenant`: the platform's own query, across businesses): every
business whose instructor names the platform account, with that instructor (`business`, `id`, `name`). The coach
workspace builds a coach's agenda across businesses from it.

