# pta-customers-portal
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-customers-portal.yml/badge.svg)

The business's site for its customers (replaces pta-www). A Node server (backend for frontend) serves the Angular SPA
and relays its API calls (`/api/**`) to the services, in the site's business (`X-PTA-Tenant`). It stores no data:
**pta-booking is the source of truth** for sessions and their seats. The site is public; signed in, a customer has
their own space (bookings, subscriptions, payments, profile, programmes). The session is an HttpOnly cookie: no token
reaches the browser.

**Trying a class**: a business's trial (a pass tagged `TRIAL`) comes first in the shop, "Try it first", for newcomers
only (`/api/me` tells `newcomer`: anonymous, not yet a participant, or never a customer of the business); a session
that a trial opens offers it to them ("New here? Try it with … for CHF 10"), and so does the booking page of an
appointment service it opens (`/api/appointments/services` gives each service its `trial`). Someone who has already
been a customer does not see it, and asking for it is refused.

**Invitations**: an invitation's link (`/invitation#<token>`) shows who invites and the free session. The token, which
browsers send to no server after a `#`, is kept in the browser while the visitor creates their account, then sent with
their profile and the session chosen (`POST /api/me/participant`, `invitation`). A participant the business knew already
is registered without a free session; one whose pass could not be given asks again in their space.
The link's page speaks the e-mail's language, unless the visitor chose another on the site before.
Where the owner lets clients invite, a participant invites friends from their space (`GET|POST /api/me/invitations`,
`DELETE …/{id}`), in their own name, a few times a year. They see what became of an invitation, not who registered; an
address that cannot be invited is refused in the same words whether it is a client's or was invited before.

**Gifts**: a gift's link (`/gift#<token>`) shows who offers which pass or subscription, and their message. A participant
takes it at once (`POST /api/me/gift`); anyone else signs in or creates an account first, the token kept in the browser,
then sent with their profile (`POST /api/me/participant`, `gift`). Unlike an invitation, it is for participants known
already too. What could not be given is asked again in their space.
Where the business takes online payments, a participant offers a subscription or a pass from the shop (*Offer it*, trials
apart) and pays its price; the e-mail leaves once paid. Their space lists their gifts (`GET|POST /api/me/gifts`): one not
paid is paid or cancelled there, one waiting is sent again. They see what became of a gift, not who used it; only the
owner cancels and refunds a paid one.

**Rewards**: where the owner gives any, a participant is told what a new client would bring them, in the invitation's panel
and when offering a pass or a subscription (`GET /api/me/reward-offers`). Their space lists what they got
(`GET /api/me/rewards`), never for whom; a free session is theirs to choose there (`POST /api/me/rewards/{id}/choice`),
where the e-mail's link (`/?reward=choose`) brings them.

**My purchases** (`/me/library`): exercise packs, and digital products (files, and links to videos hosted elsewhere), are
bought online only, once, and opened there for good: sounds and videos play on the page, the rest opens in a new tab. A
file or an exercise's picture is served to the participants who bought it only; the shop tells what a digital product
holds, never where. One with nothing to open yet is not in the shop.

**Products**: physical ones come last in the shop, bought online only and collected at the studio; one sold out is
shown as such. What the business sells to other businesses only is not in the shop. The customer's own space says which are still to collect, then when they were.

**Closing one's account** (`/me/close`, from the profile): the participant reads what they lose, then closes their account in
the business (`GET|POST|DELETE /api/me/closure`). `GET /api/me` then says `closed`, and by whom; the site shows how to open
it again in place of My space, unless the business closed it, and any other change is refused (409 `AccountClosed`): an
old tab cannot send health answers again. Two years later nobody knows them any more: they sign up as anyone new, and the new
client replaces the old one on their account.

**My data** (`GET /api/me/export?lang=`, from the profile, the page that closes the account, and the closed account): a ZIP with all
that the business holds about the participant, `my-data.html` to read and `my-data.json` for another service. Everything or nothing:
one service that does not answer, and there is no file. That the business and the coaches wrote notes is said, not what they say
(`src/export.ts` names each field given; see [0021](../docs/architecture/0021-a-client-takes-their-data-away.md)).

**Signing in**: the platform's one sign-in, in the colours of the business: the sign-in pages know it by the host the
site comes back to (pta-portal-kit's `SignIn`) and show its name, logo, colours, site and languages (see
[pta-auth](../pta-auth/README.md)). An account's participant in the business is its metadata `customers.<slug>` (the
customer's id), set when it signs up here;
`/brand/logo` and `/brand/banner` serve its logo and first header picture whatever their kind.

## API

`GET /api/venues`: where the business's sessions take place (public): the site's `/venues` lists them with their next three
sessions, in its menu once there is one, all on one [map](../README.md#maps) when asked for.

`GET /api/sessions?from=YYYY-MM-DD&to=YYYY-MM-DD`: sessions taking place in the period, in chronological order,
with their seat availability. Answers `502` with a problem document when pta-booking is unavailable.

Articles are shown in the visitor's language where the business translated them (`names`, `descriptions`, a course's `translations`). A session has
its article's translated name (`titles`) as long as its title is that article's name; a title of its own stays as written.

`GET /api/me/library`: what the participant bought to open: `products` (their `contents`) and `packs` (their `exercises`);
`…/products/{article}/files/{content}` (whole, or the part asked for by `Range`), `…/exercises/{exercise}/pictures/{name}`.

## Run locally

`scripts/dev-all.sh` at the repository's root starts it on http://localhost:8081 (each business: http://<slug>.localhost:8081) with the rest of the stack (Zitadel on :8180, set up from
`pta-auth/zitadel/setup/dev.json`); sign in as `alice@example.ch` (has a pass), `bob@…` (no subscription) or `carol@…` (account not linked) (test credentials in that file). Alone, with Node 24
(`.nvmrc`), once `npm install` has run at the root:

```sh
npm run dev -w pta-customers-portal     # its server (restarted on change) in front of ng serve on :4200 (live reload)
npm test -w pta-customers-portal        # type check and tests (vitest, the services stubbed)
npm run build -w pta-customers-portal   # webui/dist and dist/server.mjs, one bundle: no node_modules needed to run it
```

The services and Zitadel must run for the pages to show data. Its server is TypeScript (Express, `src/`), built on
[pta-portal-kit](../pta-portal-kit/README.md); the SPA is Angular, in `webui/`,
with [pta-webui-kit](../pta-webui-kit/README.md) for what the portals' pages share.

## Scenarios

`features/` tells what clients can do (signing up, booking, the shop, payments, My space, purchases, invitations, gifts and
rewards, the training profile), and runs in a browser against this portal, with the services played by Microcks
([why](../docs/architecture/0015-acceptance-tests.md)). The identity provider is one page of ours
(`features/steps/accounts.ts`): its real sign-in, sign-up and e-mails are not checked here. With Docker started, from the
repository's root:

```
npx playwright-core install chromium-headless-shell          # once
npm run build:webui -w pta-customers-portal                  # after each change of the pages
npm run test:acceptance -w pta-customers-portal              # reports in target/cucumber
npm run test:acceptance -w pta-customers-portal -- --name 'Without a pass'
```

## The language of the e-mails

The site tells pta-customer the language a signed-in client uses (`PUT /api/me/language`), once per visit and when they
change it: the business's e-mails about their sessions are in it.

## Refusals

What the server refuses has a `code` (`src/refusals.ts`), said by the pages in the visitor's language (`refusals` in
`webui/src/app/i18n`). An unknown code gives a general message, never the server's English. `test/refusals.test.ts`
checks that every language has them all.

## Image

`Dockerfile`, from the build (CI: `ci-customers-portal.yml`, pushed for a tag `vX.Y.Z-pta-customers-portal`): Node 24 on Alpine, the site on
:8080, its health checks (`/q/health`) on :9000. `NODE_ENV=production`: the secrets are then required.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `PTA_BOOKING_URL`, `PTA_CUSTOMER_URL`, `PTA_SHOPPING_URL`, `PTA_INVOICING_URL`, `PTA_TRAINING_URL` | `http://localhost:` 8080, 8082, 8083, 8084, 8089 | the services |
| `PTA_WWW_PUBLIC_URL` | dev: `http://localhost:8081` | its address when it serves one business (`PTA_TENANT`): Stripe sends customers back there |
| `PTA_REGISTRATION_CLIENT_ID`, `PTA_REGISTRATION_CLIENT_SECRET` | `pta-registration`; dev: from `scripts/dev-all.sh` | the machine user linking a new account to its participant (Zitadel's API, ORG_USER_MANAGER) |
| `PTA_BRAND_NAME`, `_CURRENCY`, `_LANGUAGES`, `_DEFAULT_LANGUAGE`, `_TAGLINE_<lang>`, `_SUBLINE_<lang>`, `_CONTACT_PLACE`, `_CONTACT_ADDRESS`, `_CONTACT_EMAIL`, `_CONTACT_PHONE`, `_LINKS_<label>`, `_BANNER_SECONDS`, `_BANNER_POSITIONS`, `_ASSETS_DIR` | Operhythm's | the brand of a site serving one business pta-tenant does not register (`PTA_TENANT`), over the `pta.brand.*` of an instance's file `PTA_BRAND_PROPERTIES` (e.g. `.instances/lucia-nunez/application.properties`; an empty setting there removes the built-in one, an assets folder is relative to the file); `_ASSETS_DIR`: its logo, banners, favicon, `theme.css` and `messages.json`, the built-in ones (`brand/`) for the others |
| `PORT`, `PTA_MANAGEMENT_PORT` | `8081`, `9001` (image: 8080, 9000) | the site's port, the health checks' |
| `PTA_OIDC_URL`, `PTA_OIDC_CLIENT_ID`, `PTA_OIDC_SECRET` | dev: `http://localhost:8180`, the rest from `scripts/dev-all.sh` | the identity provider (Zitadel, its root URL) and the id and secret of the app `pta-www` (made by the Zitadel setup, see [pta-auth](../pta-auth/README.md)) |
| `PTA_SESSION_SECRET` | the app's secret | seals the session cookie; the same on every instance |
| `PTA_TENANT`, `PTA_TENANT_URL` | (by host), `http://localhost:8086` | the business served (else the host's, as pta-tenant registers it), pta-tenant |
| `PTA_CALLER_KEY` | none in development | its key for the services, which refuse whoever has none ([0018](../docs/architecture/0018-known-callers.md)) |
| `PTA_BEHIND_PROXY` | `false` | behind a reverse proxy (forwarded headers; secure cookies) |
| `PTA_PORTAL_LANGUAGES`, `PTA_PORTAL_DEFAULT_LANGUAGE` | `fr,en,de,es,pt`, `en` | the languages, when the business has none of its own |
