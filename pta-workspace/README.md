# pta-workspace
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-workspace.yml/badge.svg)

The coaches' workspace. It hosts the coaches' SPA (Angular, in `src/main/webui`, served by Quinoa) and relays its API
calls (`/api/**`) to pta-booking and pta-customer. It stores no data.

- **Agenda**: the coach's day in the business, the days before and after: the classes and appointments they lead, in
  their order, with their seats (or an appointment's format and video room), and who comes (booked, paid with a pass
  and to confirm, or waiting), with their phone, e-mail and the business's notes about them.

- **Attendance**: once a session has started, the coach tells who came (Came / No-show; again to clear it) for each
  participant who had a seat, the roll call in alphabetical order; the session shows how many came, did not, or are
  still to tell. Recorded in pta-booking, on the coach's own sessions only.

- **Availability** (where the business takes appointments): the coach's opening hours per day of the week, with the
  formats taken then (at home, in the gym, online), days off, the free time kept between two sessions, how long ahead
  clients must book, how often appointments start and the postcodes of home visits. Saved as a whole in pta-booking;
  clients' free slots follow at once.

Coming next: a participant's history.

## Who is a coach

Signing in needs the realm role `coach`. A coach is the same account in every business they work for: in each, an
instructor of pta-booking names that account (`GET /instructors?account=<sub>`, the token's subject). A coach sees
their own sessions and the participants booked in them only; one who does not coach for the business of the host is
told so.

## Business

Like the other portals, the workspace serves the business whose workspace answers at the host it is reached at, as
pta-tenant registers it (portal `WORKSPACE`), or the one of `PTA_TENANT` (see
[pta-common](../pta-common/README.md#in-a-portal)). In development: http://francois-marques.localhost:8087 and
http://luisa-castaneda.localhost:8087; Léa (`lea`) coaches for both, Marco (`marco`) for François, Luisa (`luisa`) for
herself (test credentials in `pta-auth/realm/dev/pta-realm.json`).

| Variable | Purpose |
|---|---|
| `PTA_BOOKING_URL`, `PTA_CUSTOMER_URL` | base URLs of the services |
| `PTA_TENANT`, `PTA_TENANT_URL`, `PTA_BEHIND_PROXY` | the business served, see the [root README](../README.md) |
| `PTA_OIDC_URL`, `PTA_OIDC_SECRET` | the realm URL of pta-auth's Keycloak and the secret of the client `pta-workspace` |
