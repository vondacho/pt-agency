# pta-www
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-www.yml/badge.svg)

Public web front of the agency. It hosts the participant SPA (Angular, in `src/main/webui`, served by Quinoa)
and relays its API calls (`/api/**`) to the backing services. It stores no data: **pta-booking is the source of truth**
for training sessions and their seats.

**Trying a class**: a business's trial (a pass tagged `TRIAL`) comes first in the shop, "Try it first", for newcomers
only (`/api/me` tells `newcomer`: anonymous, not yet a participant, or never a customer of the business); a session
that a trial opens offers it to them ("New here? Try it with … for CHF 10"), and so does the booking page of an
appointment service it opens (`/api/appointments/services` gives each service its `trial`). Someone who has already
been a customer does not see it, and asking for it is refused.

**Signing in**: the platform's one sign-in, in the colours of the business: the site asks for its organization
(`organization:<slug>`, one OIDC tenant per business, pta-common's `BusinessSignIn`), whose name, logo, colours, site
and languages the sign-in pages show (see [pta-auth](../pta-auth/README.md#the-businesss-sign-in-pages));
`/brand/logo` and `/brand/banner` serve its logo and first header picture whatever their kind.

## Run locally

```sh
# 1. pta-booking on :8080 (starts a MongoDB container with seeded sessions)
mvn -f pta-booking quarkus:dev

# 2. pta-www on :8081 (starts ng serve behind Quarkus, with live reload)
mvn -f pta-www quarkus:dev
```

Then open http://localhost:8081.

To work on the SPA alone, `npm start` in `src/main/webui` serves it on :4200 and proxies `/api` to :8081.

**My training profile** (`/me/training`, `/api/me/training-profile`): the participant's anamnesis in this business,
pta-training's — their goals, habits, equipment, what to take care of and a health screening (a yes: see a doctor
first). Sent with their consent to the processing of these health data (asked the first time), for their coach to
review; they change it, or erase it (every version). Their own only; the coaches' notes are not shown. See
[ADR 0006](../docs/architecture/0006-health-data-anamnesis.md).

**Programmes in the shop**: articles tagged `PROGRAM` show in their own group, bought online only (no start date, no
desk request: 422); once paid, the payment page leads to "My programme", where the participant's own copy is.

**My programme** (`/me/programs`, `/api/me/programs`): the programmes their coach assigned them in this business, each
session with its exercises — what to do (sets, reps or seconds, load, tempo, rest, the coach's notes), the description,
steps, pictures (`/api/me/programs/exercises/{id}/pictures/{name}`, only of their programmes' exercises) and a link to
the video — printable. Not how the library classifies the exercises, nor who wrote them.

## Configuration

| Property / variable | Default | Purpose |
|---|---|---|
| `PTA_BOOKING_URL` | `http://localhost:8080` | Base URL of pta-booking |
| `PTA_TRAINING_URL` | `http://localhost:8089` | Base URL of pta-training (training profiles) |
| `PTA_TENANT_LEGACY` | (none) | the business whose participants' accounts were linked before the platform (claim `customer_id`); elsewhere an account's participant is its `customers` value of the site's business (see [pta-auth](../pta-auth/README.md#sign-up)) |

## API

`GET /api/sessions?from=YYYY-MM-DD&to=YYYY-MM-DD`: sessions taking place in the period, in chronological order,
with their seat availability. Answers `502` with a problem document when pta-booking is unavailable.
