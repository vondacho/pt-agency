# pt-agency
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-booking.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-shopping.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-customer.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-invoicing.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-training.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-common.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-storage.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-customers-portal.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-backoffice-portal.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-coaches-portal.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-admin-portal.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-tenant.yml/badge.svg)
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-auth.yml/badge.svg)

A system which supports the daily business of a personal training agency

## What participants can do

On **pta-customers-portal**, participants browse the training sessions of the coming weeks with their seat availability,
sign up (account, e-mail confirmation, profile) or sign in, and book a session, join its waiting list or cancel. A booking needs a pass or a
subscription that opens the session, bought online or at the desk; an appointment can also be paid for when booking.

## What the agency's staff can do

On **pta-backoffice-portal** (http://localhost:8085 in dev), staff members (role `<slug>:staff`) manage the shop's articles,
confirm the subscription requests paid at the desk (or turn them down), look up customers with their subscriptions,
schedule, change or cancel sessions and see who is booked, and keep the venues, the equipment, the invitations and the
gifts. The owner (`<slug>:owner`) also sees the online payments, sets up the business's Stripe account, team, brand,
rewards and marketplace, and closes a customer's account.

## What coaches can do

On **pta-coaches-portal** (http://<business>.localhost:8087 in dev), coaches (role `<slug>:coach`) see
their day across every business they coach for: the classes and appointments they lead, in their order, each with who
comes (booked, paid with a pass and to confirm, or waiting), how to reach them and the business's notes about them;
they tell who came, and set when clients can book appointments with them. They also keep the exercise library, review the
clients' training profiles and build their programmes. A coach works for several businesses with one
account: in each, pta-booking's instructor names their account (the token's subject).

| Module | Role | Dev port |
|---|---|---|
| pta-customers-portal | The business's site for its customers (Node server, Angular SPA): sessions, booking, appointments, the shop, the customer's own space | 8081 |
| pta-backoffice-portal | Staff back office (Node server, Angular SPA), for the business's staff: articles, desk requests, customers, sessions | 8085 |
| pta-coaches-portal | Coach workspace (Node server, Angular SPA), for the business's coaches: their day across businesses, who came, availability | 8087 |
| pta-admin-portal | The platform operator's console (Node server, Angular SPA): businesses (registration, status, sign-in, people and roles), the platform's fees | 8088 |
| pta-portal-kit | What every portal's server does (a Node package): sign-in, session, the business by host, relays | – |
| pta-webui-kit | What the portals' pages share (Angular): languages, dates, sorted tables, plannings, maps, the offices' look | – |
| pta-tenant | The businesses on the platform: their portals' hosts, offer, currency and brand | 8086 |
| pta-auth | Sign-in: Zitadel (its chart and setup) and the agency's sign-in pages (pta-login) | 8180 (dev) |
| pta-booking | Sessions and bookings, source of truth | 8080 |
| pta-customer | Participants and their subscriptions | 8082 |
| pta-shopping | Articles: sessions, passes and what they give access to | 8083 |
| pta-invoicing | Online payments: orders, refunds, each business on its own Stripe account | 8084 |
| pta-watch | Tells the operator, by e-mail and on their phone, when something fails ([README](pta-watch/README.md)) | – |
| pta-journeys | A few full journeys through the portals, on the whole platform ([README](pta-journeys/README.md)) | – |
| pta-documentation | Makes the [functional documentation](docs/functional): every scenario, by capability ([README](pta-documentation/README.md)) | – |
| pta-acceptance | What the portals' scenarios share ([README](pta-acceptance/README.md)) | – |
| pta-common | What the services share (a library): the businesses, the callers they know, problems | – |
| pta-storage | The services' storage in PostgreSQL (a library): each aggregate a JSONB document in its service's schema | – |
| pta-training | Each business's exercise library (pictures, linked videos, what they train and need, contraindications) and its clients' training profiles (anamneses, health data) | 8089 |

## Checks

A pull request runs the tests of the modules it changes, and of all those built on them (`ci-pull-request`); it
publishes nothing. The images and packages are built and published from `main` and the version tags, by each module's
own workflow.

A change of behaviour starts with its scenarios ([0015](docs/architecture/0015-acceptance-tests.md)). The run of a pull
request keeps their report, `scenarios-<module>`, to read what a service does, as just checked.

Each night, and by its "Run workflow" button, `journeys` plays a few [full journeys](pta-journeys/README.md) through the
portals, on the whole platform started from `main`.

What the platform does, by capability, is in [`docs/functional`](docs/functional): open its `index.html` in a browser. It is
made from the scenarios; after changing one, `npm run make -w pta-documentation`
([README](pta-documentation/README.md)).

## Run locally

Requirements: Java 21+, Maven 3.9, Node 24 (`.nvmrc`), Docker with Compose v2. In dev mode the services share
PostgreSQL (a schema each), NATS and Zitadel (the sign-in, with its login app), defined in [`compose-devservices.yml`](compose-devservices.yml) and
started by Quarkus' [Compose Dev Services](https://quarkus.io/guides/compose-dev-services) (the first service up starts
them, the others use them); tests have Dev Services of their own. The portals are Node servers in front of
their Angular apps ([ADR 0008](docs/architecture/0008-node-portals.md)), one npm workspace: `npm install` at the root,
`npm test -w <portal>`.

```sh
scripts/dev-all.sh
# with Rancher Desktop, if /var/run/docker.sock is not available:
DOCKER_HOST=unix://$HOME/.rd/docker.sock scripts/dev-all.sh
```

The services answer the portals only ([ADR 0018](docs/architecture/0018-known-callers.md)): to call them by hand,
`PTA_CALLERS=off scripts/dev-all.sh`.

Then open http://localhost:8081 and sign in with one of the development accounts, `<user>@example.ch`, which
`scripts/dev-all.sh` makes in Zitadel from `pta-auth/zitadel/setup/dev.json` (test credentials only):

Who works (dana, lea, marco, fabien, lucia, olga) sets up a second factor at their first sign-in, as in production: an
authenticator app, or the computer's fingerprint. `PTA_REQUIRE_MFA=false scripts/dev-all.sh`: a password is enough.

| User | Situation |
|---|---|
| alice | a participant of Fabien holding an "Unlimited pass": can book every session (at Lucia's, she can sign up) |
| bob | a participant of Fabien holding no subscription: bookings are refused |
| carol | account not linked to a participant |
| dana | staff of both businesses: may use their back offices (:8085) |
| lea | coach of both businesses (:8087) |
| marco | coach of Fabien |
| fabien | owner of his business: sets up its payments |
| lucia | owner, staff and coach of her own business |
| olga | the platform's operator: the console (http://localhost:8088) |

Passwords are in that file.

Anyone can also sign up on pta-customers-portal ("Create an account" on the sign-in page): the verification e-mail lands in
GreenMail (http://localhost:8090; invitations and gifts too), then the new participant completes their profile and can book.

Each service stores its data in PostgreSQL, in a schema of its own: a row per aggregate, its state a JSONB document
([pta-storage](pta-storage/README.md), [ADR 0007](docs/architecture/0007-postgresql-documents.md)); in dev the services
share one database, in tests each has its own. pta-booking's domain events reach pta-customer and pta-invoicing through NATS
JetStream ([ADR 0009](docs/architecture/0009-nats-jetstream-events.md)); in tests, the extension's Dev Service starts
NATS. Tables and indexes are versioned Liquibase changesets in each module's
`src/main/resources/db/postgresql/changelog.yaml`. Seed data (sessions, articles, customers), dated from today, is
written again at each start in dev and test by each module's `infrastructure/data/DevSeed.java`, through its
repositories. The MongoDB adapters are kept for later, out of the default build and no longer all up to date: `mvn verify
-Pmongodb` builds and tests a service on MongoDB (see pta-storage's README).

`mvn verify` runs the unit and component tests (surefire, `*Test`), then the integration tests (failsafe, `*IT`): a
`@QuarkusIntegrationTest` runs against the packaged application with its `prod` profile and PostgreSQL from Dev Services.
`-DskipITs` skips them.

The cluster runs native executables, which hold only the classes and files they were told to. So the `*IT` are also run on
them, on each pull request and before an image is published; the same here, for one service (Docker needed, some minutes):

```shell
mvn -f pta-customer/pom.xml verify -Dnative -Dquarkus.native.container-build=true
```

They reach the service from outside only: its API, the messages on NATS, the e-mails a mail server received. Every table of
the service must have been written to by the end, so a new kind of document needs a line in its `<Service>IT`.

## Sign-in

The portals sign in through Zitadel (OpenID Connect code flow with PKCE: passwords never reach the apps), on the
agency's own sign-in pages, each business's with its brand. **pta-auth** holds Zitadel's chart and setup and these
pages (`pta-login`); see [pta-auth/README.md](pta-auth/README.md). The pages take the portal's language (`ui_locales`)
and follow the system's light or dark mode.

## Several coaches on one platform

The decisions behind it are recorded in [docs/architecture](docs/architecture/README.md).

The services (pta-booking, pta-customer, pta-shopping, pta-invoicing, pta-training) run once for every coach or studio: each is a
**tenant**, named by a slug (`fabien-gerard`, `lucia-nunez`), and every document, call (header
`X-PTA-Tenant`) and message belongs to one; no business sees another's data (see
[pta-common](pta-common/README.md#tenants)). Data stored before belongs to `PTA_TENANT_LEGACY` (default
`unnamed-business`).

Each business has three portals: pta-customers-portal (its customers), pta-backoffice-portal (its owner and staff) and pta-coaches-portal (its
coaches), each serving every business by host name (below), or one with `pta.tenant` (`PTA_TENANT`). People sign in
once for the platform: the roles `<slug>:owner`, `<slug>:staff` and `<slug>:coach` say who works for a business
and as what, so that one coach can work for several businesses and staff of one is nobody at another (see
[pta-auth](pta-auth/README.md#one-sign-in-several-businesses)); a customer account is a participant of each business on
its own. Nothing in the
code names the brand: pta-customers-portal serves it to its SPA (`GET /api/brand`) before it starts, from pta-tenant or, serving
one business, from an instance's `pta.brand.*` (`PTA_BRAND_PROPERTIES=<its application.properties>`), each setting
overridable by a variable (`pta.brand.contact.email` is `PTA_BRAND_CONTACT_EMAIL`; see
[pta-customers-portal](pta-customers-portal/README.md#configuration)).

| Setting | Purpose |
|---|---|
| `pta.brand.name` | the name in the header, the titles and the texts (`{brand}` in the dictionaries) |
| `pta.brand.currency` | the currency of the prices, e.g. `CHF` (default) or `EUR`; pta-invoicing charges the same (`PTA_PAYMENT_CURRENCY`) |
| `pta.brand.default-language`, `pta.brand.languages` | the language when the browser's is not offered; the languages offered, among `fr`, `en`, `es`, `pt`, `de` |
| `pta.brand.tagline.<lang>`, `pta.brand.subline.<lang>` | the header's words per language (else the site's own) |
| `pta.brand.contact.place`, `.address`, `.email`, `.phone` | the contact page (address lines separated by `\n`) |
| `pta.brand.banner-seconds`, `pta.brand.banner-positions` | with several header pictures (`banner-1`, `banner-2`… in the assets folder), how long each stays (default 6 seconds) and the part of each kept in view, in their order (e.g. `40% 25%,55% 25%`); visitors asking for reduced motion see the first one only; a button in the header's corner shows the whole picture shown (the header takes its proportions), for the pictures whose size is known (not SVG) |
| `pta.brand.links.<label>` | footer links, e.g. `pta.brand.links.Instagram=https://…` |
| `pta.brand.assets-dir` (`PTA_BRAND_ASSETS_DIR`) | a folder served at `/brand/`: `logo.svg` or `logo.png`, `banner.jpg`/`.webp`/`.png`/`.svg` (or several: `banner-1.jpg`, `banner-2.jpg`…, fading into each other), `favicon.png`/`.ico`/`.svg`, `theme.css` (overrides of the tokens of `styles.scss`: colours, `--header-bg`, `--header-overlay`, `--banner-position`, `--hero-height` and `--hero-height-narrow` for the banner's height on wide and narrow screens), `messages.json` (the site's words said otherwise, per language, nested like the dictionaries: `{"fr": {"home": {"title": "…"}}}`); a file it lacks is the built-in one |

For example, an instance's `application.properties`, given as `PTA_BRAND_PROPERTIES`:

```properties
pta.brand.name=Fabien Gérard
pta.brand.default-language=pt
pta.brand.languages=pt,fr,de,en
pta.brand.tagline.pt=Invista na sua saúde
pta.brand.tagline.fr=Investis dans ta santé
pta.brand.contact.place=Fabien Gérard, personal trainer
pta.brand.contact.email=contact@example.pt
pta.brand.assets-dir=/srv/brand
```

Real businesses' instances live in `.instances/<slug>/`, ignored by git; the two made-up ones of the development data, in
[pta-tenant/dev-instances](pta-tenant/dev-instances). A setting left empty in an instance's file
(`pta.brand.contact.address=`) removes the built-in one.

**One site for every business.** With `PTA_TENANT` left empty, pta-customers-portal serves the business whose site answers at the
host it is reached at, with its brand, as [pta-tenant](pta-tenant/README.md) registers it (from the instance folders,
which it imports at start). The back office likewise, its business named in its header. `scripts/dev-all.sh` runs
them so: http://fabien-gerard.localhost:8081 (also http://localhost:8081) and http://lucia-nunez.localhost:8081,
the back offices on :8085. A host no business answers at gets 404. The portals share this in
[pta-portal-kit](pta-portal-kit/README.md).

The sign-in pages (pta-login) take the business's name, logo, banner, colours and languages from pta-tenant too.

## Images

Each deployable module's CI workflow (`.github/workflows/ci-<module>.yml`: the services, the four portals, pta-watch, and pta-login in `ci-auth.yml`)
builds its image on every run, with the shared action `.github/actions/container-image`, so a broken Dockerfile fails
the build. The image is published to the GitHub Container Registry as `ghcr.io/vondacho/pt-agency/<module>`:

| Pushed | Tags |
|---|---|
| to `main` | `main`, `sha-<commit>` |
| a module's version tag, e.g. `v0.4.0-pta-coaches-portal` | `0.4.0`, `latest` |

Each published image carries a build provenance attestation.

The images are deployed to the cluster by hand or after each merge, from GitHub: [deploy/README.md](deploy/README.md#deploying-from-github).

The libraries (pta-common, pta-storage) and their parent POM (pta-quarkus-parent) are published to GitHub Packages,
the Maven registry the services' CI builds resolve them from, with the shared action `.github/actions/maven-publish`:
from `main` and from their version tags, each version once (one already in the registry is left as it is). A new
version is published by the first push to `main` that carries it; a service's build started by that same push may
not find it yet: run it again once the library's workflow has finished.

## Maps

Venues are placed on a map in the back office, and shown on it on the customer site and the coaches' portal, drawn with
[Leaflet](https://leafletjs.com) from the maps of [swisstopo](https://www.swisstopo.admin.ch) (GeoAdmin, the Swiss federal
geoportal), also used to look addresses up. They are free and need no key, for fair use and naming "© swisstopo", under
GeoAdmin's [terms of use](https://www.geo.admin.ch/terms-of-use), the same in development and in production. The search runs
when staff press its button, at most once a second per server, and its answers are kept.

They cover Switzerland and Liechtenstein: a venue has a map when its country is one of `PTA_MAP_COUNTRIES`; elsewhere, or
without a country, its address. The customer site and the coaches' portal also link to the business's own map link, if it gave one. For other countries, set another provider's tiles,
attribution and countries together (if its address holds a key, browsers see it: restrict it to the portals' hosts);
addresses are still looked up in Switzerland and Liechtenstein only.

On both a map is fetched only once the visitor asks for it: the provider then gets their IP address.

## Configuration in production

In the module column, www is pta-customers-portal, backoffice pta-backoffice-portal, workspace pta-coaches-portal and
console pta-admin-portal.

| Variable | Module | Purpose |
|---|---|---|
| `PTA_SESSION_SECRET` | www, backoffice, workspace, console | seals the portal's session cookie; the same on all its instances (default: its client secret) |
| `PTA_BOOKING_URL` | www | base URL of pta-booking |
| `PTA_TENANT` | www, backoffice, workspace | the business the portal always serves (its slug; www: brand from `PTA_BRAND_PROPERTIES` and `PTA_BRAND_*`), named to the services in `X-PTA-Tenant`; empty: the business whose portal answers at the host, from pta-tenant |
| `PTA_PORTAL_LANGUAGES`, `PTA_PORTAL_DEFAULT_LANGUAGE` | backoffice, workspace, console | the languages a portal offers (default `fr,en,de,es,pt`, `en`) when its business has none of its own in pta-tenant (`brand.languages`, set in pta-admin-portal); the console's own |
| `PTA_TENANT_URL`, `PTA_BEHIND_PROXY` | www, backoffice, workspace, console (the first: customer, invoicing too) | base URL of pta-tenant; `true` behind a reverse proxy, for the host and scheme of its `X-Forwarded-*` headers (the site's address Stripe sends participants back to) |
| `PTA_TENANT_IMPORT_DIR` | tenant | see [pta-tenant/README.md](pta-tenant/README.md) |
| `PTA_TENANT_LEGACY` | customer, invoicing (and the MongoDB builds) | the business of the messages that name none, and of the MongoDB data stored before tenants (default `unnamed-business`) |
| `PTA_TRAINING_URL` | www, customer | base URL of pta-training (participants' training profiles; pta-customer: to have them erased when an account is closed, and the programmes two years later) |
| `PTA_BOOKING_URL` | customer | base URL of pta-booking (the sessions cancelled when an account is closed; two years later, where the client lived) |
| `PTA_INVOICING_URL`, `PTA_WWW_PUBLIC_URL` | www | base URL of pta-invoicing; pta-customers-portal's public URL, where Stripe sends participants back |
| `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_CONNECT_WEBHOOK_SECRET`, `PTA_PAYMENT_FEE_PERCENT`, `PTA_PAYMENT_OWN_ACCOUNT_BUSINESS` | invoicing | online payment, each business on its own Stripe account (Stripe Connect), in its currency (pta-tenant's), see [pta-invoicing/README.md](pta-invoicing/README.md) |
| `PTA_MAP_TILES_URL`, `PTA_MAP_ATTRIBUTION`, `PTA_MAP_COUNTRIES` | www, coach, backoffice | the map server's tiles (`https://…/{z}/{x}/{y}.png`), who made the map (HTML) and the countries it covers (`CH,LI`; `none`: no map); default swisstopo's. See [Maps](#maps) |
| `PTA_GEOCODER_URL` | backoffice | where addresses are looked up, default GeoAdmin's search; another must answer the same way |
| `PTA_REGISTRATION_CLIENT_SECRET` | www | secret of the machine user `pta-registration` at Zitadel, with which pta-customers-portal links new accounts to their participant |
| `PTA_TEAM_CLIENT_ID`, `PTA_TEAM_CLIENT_SECRET`, `PTA_ZITADEL_PROJECT_ID` | backoffice | the machine user `pta-team` at Zitadel (its name by default), with which an owner gives and takes their team's roles, and the project; without them the Team page says that it is not set up |
| `PTA_OIDC_URL`, `PTA_OIDC_CLIENT_ID`, `PTA_OIDC_SECRET` | www, backoffice, workspace, console | the identity provider (Zitadel, its root URL) and the id and secret of the app `pta-www`, resp. `pta-backoffice`, `pta-workspace`, `pta-console` (made by `pta-auth/zitadel/setup`) |
| `PTA_BOOKING_URL`, `PTA_CUSTOMER_URL`, `PTA_TRAINING_URL`, `PTA_SHOPPING_URL`, `PTA_INVOICING_URL` | backoffice, invoicing (but its own) | base URLs of the services |
| `PTA_BOOKING_URL`, `PTA_CUSTOMER_URL`, `PTA_TRAINING_URL`, `PTA_SHOPPING_URL`, `PTA_INVOICING_URL` | workspace | base URLs of the services |
| `PTA_CUSTOMER_URL`, `PTA_SHOPPING_URL` | booking | base URLs of pta-customer and pta-shopping |
| `PTA_POSTGRESQL_HOST`, `PTA_POSTGRESQL_PORT`, `PTA_POSTGRESQL_DATABASE` | booking, customer, invoicing, shopping, tenant, training | the platform's PostgreSQL database (port `5432`, database `pta` by default) |
| `PTA_<MODULE>_DB_USER`, `PTA_<MODULE>_DB_PASSWORD` | booking, customer, invoicing, shopping, tenant, training | the service's user, owner of its schema only (default user: the schema's name: `booking`, `customer`, `invoicing`, `shopping`, `tenant`, `training`); see [pta-storage/README.md](pta-storage/README.md) |
| `PTA_NATS_URL`, `PTA_NATS_USERNAME`, `PTA_NATS_PASSWORD` | booking, customer, invoicing | the NATS server (JetStream) of the domain events (`nats://host:4222`, or `tls://host:4222`): pta-booking publishes on the stream `PTA_BOOKING` (subject `pta.booking.<the event's type>`), pta-customer and pta-invoicing consume through their durable consumers `pta-customer` and `pta-invoicing`; a message is given again until it is applied, see [ADR 0009](docs/architecture/0009-nats-jetstream-events.md) |

Zitadel's own settings, and the setup that makes the apps and machine users the portals rely on, are in
[pta-auth/zitadel](pta-auth/zitadel/README.md).
