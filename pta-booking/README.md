# pta-booking
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/booking.yml/badge.svg)

## Several businesses

Every call names its business in the `X-PTA-Tenant` header (see [pta-common](../pta-common/README.md#tenants)):
sessions, instructors, venues, availabilities and agenda locks are each business's own, and pta-booking passes the
header on when it asks pta-customer and pta-shopping. Each message on `pta.booking` carries the business in its
`tenant` field (kept in the outbox too), for the consumers to act in it. The expired holds are removed every few
minutes for each business having some (`HoldCleanup`).
