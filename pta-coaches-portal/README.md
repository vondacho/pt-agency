# pta-coaches-portal
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-coaches-portal.yml/badge.svg)

The coaches' workspace (replaces pta-workspace). A Node server (backend for frontend) serves the Angular SPA and
relays its API calls (`/api/**`) to pta-booking, pta-customer and pta-training. It stores no data.

- **Agenda**: the coach's day, the days before and after, **across every business they coach for**: the classes and
  appointments they lead, in their order (each with its business when the day spans several), with their seats (or an appointment's format and video room), and who comes (booked, paid with a pass
  and to confirm, or waiting), with their phone, e-mail and the business's notes about them. A session at a venue tells its address, how to get in, and
  shows it on a [map](../README.md#maps) when asked for, with the venue's own link to a map if it has one.

- **Equipment**: a session's page says what its class needs for those who booked; the coach reports what was damaged or
  missing, for the business's staff to settle.
- **Attendance**: once a session has started, the coach tells who came (Came / No-show; again to clear it) for each
  participant who had a seat, the roll call in alphabetical order; the session shows how many came, did not, or are
  still to tell. Recorded in pta-booking, on the coach's own sessions only.

- **Availability** (where the business takes appointments): the coach's opening hours per day of the week, with the
  formats taken then (at home, in the gym, online), days off, the free time kept between two sessions, how long ahead
  clients must book, how often appointments start and the postcodes of home visits. Saved as a whole in pta-booking;
  clients' free slots follow at once.

Coming next: a participant's history.

**Former clients**: who closed their account has no name nor contact details any more here, only "Former client".

**Invitations** (`/invitations`): a coach invites someone by e-mail to become a client of the host's business, with a
free session; they see, send again and cancel their own only. Once the owner chose the sessions offered (back office), as many people a year
as the owner decided.

**Gifts** (`/gifts`): a coach offers a subscription or a pass of the host's business to an e-mail address and pays the
shop's price online; the e-mail leaves once paid. They follow, pay, send again and cancel (while not paid) their own only,
and are not told who used one. For that the portal also calls pta-shopping (`PTA_SHOPPING_URL`) and pta-invoicing
(`PTA_INVOICING_URL`); `PTA_COACHES_PUBLIC_URL` is where Stripe sends them back when the business is fixed (`PTA_TENANT`).

**Header**: the business's, as on its sign-in pages: its picture under its shade and colours, its logo (else its
initials), the portal's name; the menu under them. Drawn with the business's brand files in pta-tenant, served at
`/brand/logo`, `/brand/banner` and `/brand/theme.css` (its colours, for the whole portal).

**Languages**: French, English, Spanish, Portuguese and German, switched in the header (kept in the browser); the
business's own (`brand.languages` and `brand.defaultLanguage` in pta-tenant, set in pta-admin-portal), else
`PTA_PORTAL_LANGUAGES` and `PTA_PORTAL_DEFAULT_LANGUAGE` (default `fr,en,de,es,pt` and `en`). Its sign-in pages follow
(see [pta-auth](../pta-auth/README.md#languages-of-the-sign-in-pages)).

## Who is a coach

One account signs in to the whole platform, on the business's sign-in pages; a coach of a business has its role `<slug>:coach` (see
[pta-auth](../pta-auth/README.md)), and the workspace of a business lets in its coaches
only. In each business, an instructor of pta-booking names the coach's account (`GET /instructors?account=<sub>`, the
token's subject). The agenda asks each business the coach coaches for (pta-booking's `/platform/instructors?account=`: every business whose instructor names their account, and which gives them the role: either may end) about their sessions
and their participants, naming the business on each call; telling who came names the session's business
(`PUT /api/agenda/sessions/{id}/participants/{participant}/attendance?business=<slug>`), which must be one of theirs.
The agenda shows a day or a week as the back office's sessions, a table grouped by day, or a month as a calendar
(`GET /api/agenda/calendar?from=&to=`, at most 42 days: the sessions without their participants; a day of the month
opens its view); the browser keeps the view the coach chose last. A session opens its page (`/agenda/<day>/<id>`):
who comes, how to reach them and, once it has started, who came (read from `GET /api/agenda?day=`).
A coach sees their own sessions and the participants booked in them only; one who does not coach for the business of
the host is told so, and so is everyone when it cannot be read (never taken for a refusal). The availability is the host's business's.

## Business

Like the other portals, the workspace serves the business whose workspace answers at the host it is reached at, as
pta-tenant registers it (portal `WORKSPACE`), or the one of `PTA_TENANT` (see
[pta-portal-kit](../pta-portal-kit/README.md)). In development: http://fabien-gerard.localhost:8087 and
http://lucia-nunez.localhost:8087; Léa (`lea@example.ch`) coaches for both, Marco (`marco@…`) for Fabien, Lucia (`lucia@…`) for
herself (test credentials in `pta-auth/zitadel/setup/dev.json`).

## Library

**Library** (`/library`): the business's exercises, from [pta-training](../pta-training/README.md) (`/api/library/…`
relays it, in the request's business). Coaches search it (words, level at most, the equipment there is, muscle, goal,
who may use it), write exercises in the languages they choose (they are their author), add up to 6 pictures and link a
YouTube or Vimeo video. Another business's exercise opens to be read in full, and is never changed. `PTA_TRAINING_URL`: pta-training's base URL (dev: `http://localhost:8089`).

**Marketplace** (`/marketplace`, from the library): the exercises other businesses share, with the name of the
business sharing each, searched like the library, and read in full before choosing. A coach uses one as it is (it shows in the library "From …", read
only; "Stop using it" takes it out) or copies it into the library as the business's own, to change it ("Copied from
…"); the coach copying it is the copy's author. See [pta-training](../pta-training/README.md#sharing).

**Bought**: the exercises of a pack the business bought (its owner, in the back office) show in the library "From …"
and "Bought", read only and kept: no "Stop using it". See [pta-training](../pta-training/README.md#selling-packs).

**Refusals** about invitations, gifts and the marketplace carry a code (`src/refusals.ts`), which the pages say in the
coach's language; about exercises, programmes and profiles, they are pta-training's own words, in English.

## Profiles

**Profiles** (`/profiles`): the business's clients' training profiles waiting for a review, the oldest first; a
participant's name in the agenda opens theirs (in the session's business, when the coach coaches there). A profile
shows the client's answers, a warning when they answered yes to a health question, the library as it fits them
(suitable, flagged for their conditions, above their level or needing other equipment) and its history; the coach
completes it and marks it reviewed, with notes for the coaches only. Health data:
[ADR 0006](../docs/architecture/0006-health-data-anamnesis.md).

## Programmes

**Programmes** (`/programs`): the business's templates, and its clients' programmes with their client and status. The
builder: a title, weeks, start and notes for the client; sessions, each a list of exercises picked from the library —
for a client, matched against their profile (suitable first; the others with why: their conditions, above their level,
other equipment) — with sets of reps or seconds, load, tempo, rest and notes, in the order the coach sets. Assigned,
the client sees it on the site; back to draft, they no longer do. A client's profile lists their programmes and starts
one, new or from a template, for a client of the workspace's own business. The coach who creates one is its author. When
the client's profile cannot be read, or there is none, the builder says that the exercises are not checked against it.

## Run locally

`scripts/dev-all.sh` at the repository's root starts it on http://<slug>.localhost:8087 with the rest of the stack (Zitadel on :8180, set up from
`pta-auth/zitadel/setup/dev.json`); sign in as `lea@example.ch` (coaches for both businesses), `marco@…` or `lucia@…` (test credentials in that file). Alone, with Node 24
(`.nvmrc`), once `npm install` has run at the root:

```sh
npm run dev -w pta-coaches-portal     # its server (restarted on change) in front of ng serve on :4202 (live reload)
npm test -w pta-coaches-portal        # type check and tests (vitest, the services stubbed)
npm run build -w pta-coaches-portal   # webui/dist and dist/server.mjs, one bundle: no node_modules needed to run it
```

The services and Zitadel must run for the pages to show data. Its server is TypeScript (Express, `src/`), built on
[pta-portal-kit](../pta-portal-kit/README.md); the SPA is Angular, in `webui/`,
with [pta-webui-kit](../pta-webui-kit/README.md) for what the portals' pages share.

## Scenarios

`features/` tells what coaches do every day (their agenda, who comes and who came, equipment, their availability, clients'
profiles and programmes, the exercise library and the marketplace, the people they invite and the gifts they offer), and
runs in a browser against this portal, with the services played by Microcks
([why](../docs/architecture/0015-acceptance-tests.md)); the payment page is played too. With Docker started, from the
repository's root:

```
npx playwright-core install chromium-headless-shell          # once
npm run build:webui -w pta-coaches-portal                    # after each change of the pages
npm run test:acceptance -w pta-coaches-portal                # reports in target/cucumber
```

## Image

`Dockerfile`, from the build (CI: `ci-coaches-portal.yml`, pushed for a tag `vX.Y.Z-pta-coaches-portal`): Node 24 on Alpine, the site on
:8080, its health checks (`/q/health`) on :9000. `NODE_ENV=production`: the secrets are then required.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `PTA_BOOKING_URL`, `PTA_CUSTOMER_URL`, `PTA_TRAINING_URL`, `PTA_SHOPPING_URL`, `PTA_INVOICING_URL` | `http://localhost:` 8080, 8082, 8089, 8083, 8084 | the services |
| `PTA_COACHES_PUBLIC_URL` | dev: `http://localhost:8087` | its address when it serves one business (`PTA_TENANT`): Stripe sends the coach back there |
| `PORT`, `PTA_MANAGEMENT_PORT` | `8087`, `9007` (image: 8080, 9000) | the site's port, the health checks' |
| `PTA_OIDC_URL`, `PTA_OIDC_CLIENT_ID`, `PTA_OIDC_SECRET` | dev: `http://localhost:8180`, the rest from `scripts/dev-all.sh` | the identity provider (Zitadel, its root URL) and the id and secret of the app `pta-workspace` (made by the Zitadel setup, see [pta-auth](../pta-auth/README.md)) |
| `PTA_SESSION_SECRET` | the client secret | seals the session cookie; the same on every instance |
| `PTA_TENANT`, `PTA_TENANT_URL` | (by host), `http://localhost:8086` | the business served (else the host's, as pta-tenant registers it), pta-tenant |
| `PTA_REQUIRE_MFA` | `false` (`scripts/dev-all.sh`: `true`) | whether nothing opens without a second factor at sign-in ([0022](../docs/architecture/0022-a-second-factor.md)); the sign-in pages ask for it by `PTA_MFA_PORTALS` ([pta-login](../pta-auth/login/README.md)) |
| `PTA_CALLER_KEY` | none in development | its key for the services, which refuse whoever has none ([0018](../docs/architecture/0018-known-callers.md)) |
| `PTA_BEHIND_PROXY` | `false` | behind a reverse proxy (forwarded headers; secure cookies) |
| `PTA_PORTAL_LANGUAGES`, `PTA_PORTAL_DEFAULT_LANGUAGE` | `fr,en,de,es,pt`, `en` | the languages, when the business has none of its own |
