# pt-agency
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-booking.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-shopping.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-customer.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-invoicing.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-designer.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-common.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-www.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-backoffice.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-auth.yml/badge.svg)

A system which supports the daily business of a personal training agency

## What participants can do

On **pta-www**, participants browse the training sessions of the coming weeks with their seat availability,
sign up (account, e-mail confirmation, profile) or sign in, and book a session, join its waiting list or cancel. A booking needs an active subscription giving access
to the session.

## What the agency's staff can do

On **pta-backoffice** (http://localhost:8085 in dev), staff members (realm role `staff`) manage the shop's articles,
confirm the subscription requests paid at the desk (or turn them down), look up customers with their subscriptions,
and schedule, change or cancel sessions and see who is booked. Open invoices and payments will follow with online
payment.

| Module | Role | Dev port |
|---|---|---|
| pta-www | Participant web front (Angular SPA), sign-in (OpenID Connect), relays to pta-booking | 8081 |
| pta-backoffice | Staff back office (Angular SPA), sign-in with the `staff` role: articles, desk requests, customers, sessions | 8085 |
| pta-auth | Sign-in: the Keycloak realm, the agency's sign-in pages (theme), the production Keycloak image | 8180 (dev) |
| pta-booking | Sessions and bookings, source of truth | 8080 |
| pta-customer | Participants and their subscriptions | 8082 |
| pta-shopping | Articles: sessions, passes and what they give access to | 8083 |

## Run locally

Requirements: Java 21+, Maven 3.9, Docker (each service starts its own MongoDB database, pta-www a Keycloak shared with pta-backoffice, via Quarkus Dev Services).

```sh
scripts/dev-all.sh
# with Rancher Desktop, if /var/run/docker.sock is not available:
DOCKER_HOST=unix://$HOME/.rd/docker.sock scripts/dev-all.sh
```

Then open http://localhost:8081 and sign in with one of the development users of the Keycloak realm
(`pta-auth/realm/dev/pta-realm.json`, test credentials only):

| User | Situation |
|---|---|
| alice | holds an "Unlimited pass": can book every session |
| bob | holds no subscription: bookings are refused |
| carol | account not linked to a participant |
| dana | agency staff: may use the back office (http://localhost:8085) |

Anyone can also sign up on pta-www ("Create an account" on the sign-in page): the verification e-mail lands in
GreenMail (http://localhost:8090), then the new participant completes their profile and can book.

Each service stores its data in MongoDB (one database per service, started by Dev Services in dev and test; one
document per aggregate). Collections and indexes are versioned Liquibase MongoDB changesets in each module's
`src/main/resources/db/changelog.yaml`. Seed data (sessions, articles, customers), dated from today, is written again
at each start in dev and test by each module's `infrastructure/data/DevSeed.java`.

`mvn verify` runs the unit and component tests (surefire, `*Test`), then the integration tests (failsafe, `*IT`): a
`@QuarkusIntegrationTest` runs against the packaged application with its `prod` profile and MongoDB from Dev Services.
`-DskipITs` skips them.

## Sign-in

Both apps sign in through Keycloak (OpenID Connect code flow with PKCE: passwords never reach the apps), on the
agency's own sign-in pages. **pta-auth** holds the realm (dev and production), the login theme `pta` and the
production Keycloak image; see [pta-auth/README.md](pta-auth/README.md). The theme follows the participant's
daylight/night choice, which the apps pass as `?pta_mode=light|dark` (Quarkus OIDC `forward-params`).

## Configuration in production

| Variable | Module | Purpose |
|---|---|---|
| `PTA_BOOKING_URL` | www | base URL of pta-booking |
| `PTA_REGISTRATION_CLIENT_SECRET` | www | secret of the client `pta-registration`, with which pta-www links new accounts to their participant |
| `PTA_OIDC_URL`, `PTA_OIDC_SECRET` | www, backoffice | the realm URL of pta-auth's Keycloak (`<KC_HOSTNAME>/realms/pta`) and the client secret of `pta-www`, resp. `pta-backoffice` (the `PTA_*_CLIENT_SECRET` given to pta-auth) |
| `PTA_BOOKING_URL`, `PTA_CUSTOMER_URL`, `PTA_SHOPPING_URL` | backoffice | base URLs of the services |
| `PTA_CUSTOMER_URL`, `PTA_SHOPPING_URL` | booking | base URLs of pta-customer and pta-shopping |
| `PTA_<MODULE>_MONGODB_URL` | booking, customer, shopping | MongoDB connection string (`mongodb://…` or `mongodb+srv://…`); the databases are `pta-booking`, `pta-customer` and `pta-shopping` |

The production Keycloak is pta-auth's image: its realm has the clients, the `staff` role and the `customer_id` claim
the apps rely on (see [pta-auth/README.md](pta-auth/README.md)).
