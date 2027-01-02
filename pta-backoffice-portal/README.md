# pta-backoffice-portal
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-backoffice-portal.yml/badge.svg)

The business staff's back office (replaces pta-backoffice). A Node server (backend for frontend) serves the Angular
SPA and relays its API calls (`/api/**`) to pta-shopping, pta-customer, pta-booking, pta-invoicing and pta-training, in
the business it serves. It stores no data.

- **Free session**: on a customer's page, the owner gives one session of the article chosen, valid one month from today.
- **Articles**: the shop's sessions, subscriptions, passes, programmes, packs of exercises and products; create, change, close (no longer on sale) or
  remove. A programme (`PROGRAM`) sells one of the business's templates (pta-training's, chosen in the form): once
  paid online, the customer gets their own copy, assigned to them, which their coach may adapt.
  A product (`PRODUCT`) is paid online and collected at the studio; a switch says it is **sold out** (still shown, not
  sold). A product from before they were sold online has no such tag: it is in the shop once saved again.
  A pack of exercises (`EXERCISES`) sells one of the business's packs (the Marketplace page's, published or not), at the
  article's price; a digital product (`DIGITAL`) gives access to files (25 MB each at most) and links to videos hosted
  elsewhere, added to the article once it is saved. Both are paid online and opened by the customer in their account,
  for good: a digital product customers bought cannot be removed, only closed. Without files nor links, it is not in
  the shop.
  The form asks what the article is (group class: `SESSION` and `COURSE`; personal training: `SESSION` and
  `PERSONAL_TRAINING`; another session: `SESSION`; subscription, pass, programme, pack of exercises, digital or physical
  product), how long a subscription
  or pass is valid, and themes, the usual ones or the business's own (`ZUMBA`); the tags are written from these
  (`webui/src/app/articles/badges.ts`). A subscription or pass opens a session when it grants **all** the session's
  tags: the form shows which open a session, or which sessions one opens. How a session is booked as an appointment
  (duration, formats) is not edited here, and kept when the article changes, unless it becomes a group class or is no
  longer a session.
  The name, the description and a session's objectives, level, prerequisites and what to bring can be translated into the business's other languages; customers see theirs, else the
  article's own words. Orders and payments keep the article's own name.
  To let newcomers try the business, sell a pass marked as a trial (`TRIAL`) (e.g. one class at a reduced price): only someone who
  has never been a customer may buy it.
- **Requests**: subscription requests made in the shop and paid at the desk, oldest first; confirm (the subscription
  starts on the chosen day) or turn down. Below, the products clients and other businesses paid online and **to hand over**, until marked as such.
  The menu shows how many of both are waiting.
- **Customers**: searchable by name, e-mail or phone; each with contact details, subscriptions and requests. The owner
  closes a customer's account, told first what it changes, and opens it again; closed accounts are listed apart, for them
  only. To the staff, who closed their account is a "Former client", wherever their name stood; two years later, once
  erased, to the owner too, who still sees what they bought (`src/former.ts`). The owner erases sooner whoever asks for it,
  told first what goes, what stays and what was paid and not collected.
- **Invitations** (from the customers' page): invite someone by e-mail to become a client, with a free session; who was
  invited, by whom, and who registered; send again (the former link then stops working) or cancel. The owner chooses the
  sessions offered; until then, nobody can invite. They also decide whether clients invite too, and how many people a client, a coach
  and a member of the staff may each invite a year (5 at first).
- **Gifts** (from the customers' page): offer a pass or a subscription on sale to an e-mail address, with a few words of
  one's own. The owner's are free; the staff pay the shop's price online, then the e-mail leaves. Send again (to a corrected
  address if needed, 3 times at most). The owner sees everyone's and who received which, and cancels them while not used,
  refunding those paid; the staff see their own only, not who used them, and cancel those they did not pay.
- **Rewards** (from the customers' page): what clients get for the new clients they bring. The owner decides: a free session
  for each invited friend who booked theirs, and for each subscription or pass on sale, the free months or sessions once a
  new client uses the one they offered (empty: nothing). The staff see who got what, and for whom.
- **Sessions**: the agenda as customers see it (month, week, day) and the week as a list, with seats and instructors; schedule, change or cancel a session, see who is booked or waiting.
  Clients are told by e-mail when a session is cancelled or moves, with a word from the staff if they like; who has no e-mail address is named, to be called.
  The **personal trainings** clients book are among the classes, with whose they are; everything, the classes or the personal
  trainings alone can be shown. One at a client's home reads "At home": the address is on its page only. When, with whom and the
  note can be changed there; the rest is what the client booked. Nothing changes while they are paying. A client whose personal
  training gets another instructor is told by e-mail.
  A new session can **repeat** (weekdays, every so many weeks, a number of times or until a day; at most 104): the
  form shows the days (`webui/src/app/sessions/repeat.ts`), those without a session are unticked, and the rest are
  scheduled as a series. A session of a series is changed or cancelled alone, or with the following ones, which then
  take only what was changed. A session may be planned without an instructor: the week marks it, shows such sessions
  alone if asked, and gives it one, for it alone or for the following ones like it. When the instructor already leads
  another session of the business then, staff are told which and decide. A session is at a venue, with a room or meeting point if needed, or at another place.
- **Coaches**: how well each coach leads each class, from 1 to 5, as staff find; seen in the back office only. The
  week proposes for each session without a coach those free then, the best one first: the rating counts, and the
  sessions they already lead that week (pta-booking's policy). Staff confirm; nobody is assigned by itself.
- **Team** (from the coaches' page, its **owner** only): who coaches and who is of the staff. The owner adds someone by
  name and e-mail address: who has no account is invited to choose a password, who has one is told by the business. The
  owner is never told which, nor where else they work. Roles are changed or taken away; when a coach leaves, the
  sessions to come stay planned without an instructor, after a warning saying how many. An instructor without access
  gets it and keeps their sessions and ratings. A change that stops halfway shows as *Not finished*: doing it again
  finishes it. Owners stay the platform's operator's to name. Who loses the back office may still see it for 15 minutes.
  Someone lost their phone: the owner resets their second factor (a client's, on the client's page), and they are told by
  e-mail. Not another owner's, nor that of someone who works for another business too: the platform's operator does.
- **Venues**: where sessions take place, with the address, the directions and a map for the participants: "Find on the map" looks the
  address up (`src/geocoding.ts`), then the pin is dragged to the exact place, or its latitude and longitude typed. Only for a venue in a country the map covers. See
  [Maps](../README.md#maps).
- **Equipment** (from the venues' page): what the business owns, by kind: how many, in what condition (good, worn, to
  repair) and at which venue. Staff add, count again, move, take off (broken, lost, sold, given away) or note a use; the
  history tells who did what and when. A kind with a history is archived, not removed.
  *What classes need* says how many each session takes, per participant or per session: the usage is then noted by itself
  the night after, and the agenda marks the sessions that will be short. *Reports* lists what coaches found damaged or
  missing, for staff to settle.
  *Labels* prints QR codes from the browser: a phone's camera opens the kind's page here, after sign-in. With *Label each
  piece*, every piece has its own number, label and history. *Maintenance* comes back every so many months; what is late
  or due within 30 days counts, with the reports, on the venues' page. What was paid, and what it is worth today or at the
  year's end, is the **owner**'s only: the server takes it out of the staff's answers.
- **Payments**: whether customers can pay online, on the business's own Stripe account (Stripe Connect); its **owner**
  sets it up, or goes on setting it up, on Stripe's pages (country, who the business is, its bank account), back here
  afterwards. Below, for the **owner** only, what was paid online: when, by whom, for what, how much, and whether it was
  refunded; the latest 200.
- **Marketplace** (its **owner** only): **what it sells**, in one list: its packs of exercises (title and description in
  the portal's language, the exercises its coaches marked for sale), digital and physical products. Each is offered to
  its clients, to other businesses, both or none, at a price for each, in the business's currency. A pack's price for
  businesses is pta-training's (published or withdrawn), its price for clients that of the article selling it, made
  here when it is first put in the shop; a product's are both pta-shopping's (`market`). Taken off sale, it stays with
  those who bought it. Below, who among the other businesses bought what.
  **What others sell**: buying opens Stripe Checkout, paid to the seller's Stripe account (pta-invoicing, an order in the
  seller's business); back here, the page follows the order until it is the business's. A pack's exercises are then in
  its coaches' library, read only; a digital product's files and links open here (served to the business that bought
  them only); a product is collected at the seller's studio, whose venues are shown, and handed over by the seller
  among its Requests.
- **Brand** (its **owner** only): what its site and portals show, kept in pta-tenant, shown there within a few minutes.
  - **Words**, in each of the business's languages: the header's tagline and the line below it, and the main texts of
    its site (home page title and introduction, the shop's and the contact page's introductions), kept in its
    `messages.json` beside the operator's other wording. Left empty, a text is the site's own; `{brand}` is its name.
  - **Contact and links:** place, address, e-mail and phone; the links at the site's foot (`https://` only).
  - **Logo:** any picture, made a PNG of at most 512 pixels in the browser, chosen or dropped. It replaces an SVG logo the operator
    gave. The **icon** of the browser's tab (`favicon.png`, 192 pixels square) is made from it in the background, in place
    of any other; for a logo without one, the next time the owner opens the page.
  - **Header pictures** (up to 9): JPEG, PNG or WebP, added after the others (chosen or dropped), each replaced or
    removed. A click on a picture sets the part kept in view on narrow screens. A single `banner.*` becomes `banner-1`
    once a second picture comes. A picture over 10 MB is made smaller in the browser.
  - **Seconds** each picture stays.

  The colours (`theme.css`), SVG files and the rest of `messages.json` stay the operator's, in the
  console. The API: `GET`/`PUT /api/brand` (what is left out stays), `PUT`/`DELETE /api/brand/logo`,
  `PUT /api/brand/favicon`,
  `POST /api/brand/banners`, `PUT`/`DELETE /api/brand/banners/{name}`, `GET /api/brand/pictures/{name}` (served inert).

**Header**: the business's, as on its sign-in pages: its picture under its shade and colours, its logo (else its
initials), the portal's name; the menu under them. Drawn with the business's brand files in pta-tenant, served at
`/brand/logo`, `/brand/favicon`, `/brand/banner` and `/brand/theme.css` (its colours, for the whole portal).

**Languages**: French, English, Spanish, Portuguese and German, switched in the header (kept in the browser), with the
business's currency for its prices; the business's own languages (`brand.languages` in pta-tenant, set in
pta-admin-portal), else `PTA_PORTAL_LANGUAGES` and `PTA_PORTAL_DEFAULT_LANGUAGE`. Its sign-in pages follow (see
[pta-auth](../pta-auth/README.md#languages-of-the-sign-in-pages)).

## Access

Every page needs a signed-in user (OpenID Connect code flow, app `pta-backoffice`; the session is an HttpOnly
cookie, no token reaches the browser). The API needs the role **`staff` of the business it serves**: its role
`<slug>:staff` (see [pta-auth](../pta-auth/README.md)); staff of another
business is nobody here. Except `/api/me`,
which tells the SPA whether the user is staff: others see "No access to the back office". State-changing calls need
the `X-PTA-Request: 1` header, which the SPA sends (protection from CSRF, with the Lax session cookie).

## Run locally

`scripts/dev-all.sh` at the repository's root starts it on http://<slug>.localhost:8085 with the rest of the stack (Zitadel on :8180, set up from
`pta-auth/zitadel/setup/dev.json`); sign in as `dana@example.ch` (staff), `fabien@…` or `lucia@…` (owners) (test credentials in that file). Alone, with Node 24
(`.nvmrc`), once `npm install` has run at the root:

```sh
npm run dev -w pta-backoffice-portal     # its server (restarted on change) in front of ng serve on :4201 (live reload)
npm test -w pta-backoffice-portal        # type check and tests (vitest, the services stubbed)
npm run build -w pta-backoffice-portal   # webui/dist and dist/server.mjs, one bundle: no node_modules needed to run it
```

The services and Zitadel must run for the pages to show data. Its server is TypeScript (Express, `src/`), built on
[pta-portal-kit](../pta-portal-kit/README.md); the SPA is Angular, in `webui/`,
with [pta-webui-kit](../pta-webui-kit/README.md) for what the portals' pages share.

The SPA's first load holds the desk requests, the first page; each other page is a file of its own, fetched in the
background afterwards (`app.routes.ts`). A tab left open during a deployment asks for files that are gone: the page is
then loaded in full.

## Scenarios

`features/` tells what the staff and the owner can do (the identity provider's accounts are played too), and runs in a browser against this portal, with the services played by Microcks
([why](../docs/architecture/0015-acceptance-tests.md)). With Docker started, from the repository's root:

```
npx playwright-core install chromium-headless-shell          # once
npm run build:webui -w pta-backoffice-portal                 # after each change of the pages
npm run test:acceptance -w pta-backoffice-portal             # reports in target/cucumber
npm run test:acceptance -w pta-backoffice-portal -- --name 'changes her mind'
```

## Image

`Dockerfile`, from the build (CI: `ci-backoffice-portal.yml`, pushed for a tag `vX.Y.Z-pta-backoffice-portal`): Node 24 on Alpine, the site on
:8080, its health checks (`/q/health`) on :9000. `NODE_ENV=production`: the secrets are then required.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `PTA_SHOPPING_URL`, `PTA_CUSTOMER_URL`, `PTA_BOOKING_URL`, `PTA_INVOICING_URL`, `PTA_TRAINING_URL` | `http://localhost:` 8083, 8082, 8080, 8084, 8089 | the services |
| `PTA_TEAM_CLIENT_ID`, `PTA_TEAM_CLIENT_SECRET`, `PTA_ZITADEL_PROJECT_ID` | `pta-team`; dev: from `scripts/dev-all.sh` | the machine user which gives and takes a team's roles at Zitadel, and the project; without the secret, the Team page says that it is not set up |
| `PTA_BACKOFFICE_PUBLIC_URL` | dev: `http://localhost:8085` | its address when it serves one business (`PTA_TENANT`): Stripe sends the user back there |
| `PORT`, `PTA_MANAGEMENT_PORT` | `8085`, `9005` (image: 8080, 9000) | the site's port, the health checks' |
| `PTA_OIDC_URL`, `PTA_OIDC_CLIENT_ID`, `PTA_OIDC_SECRET` | dev: `http://localhost:8180`, the rest from `scripts/dev-all.sh` | the identity provider (Zitadel, its root URL) and the id and secret of the app `pta-backoffice` (made by the Zitadel setup, see [pta-auth](../pta-auth/README.md)) |
| `PTA_SESSION_SECRET` | the client secret | seals the session cookie; the same on every instance |
| `PTA_TENANT`, `PTA_TENANT_URL` | (by host), `http://localhost:8086` | the business served (else the host's, as pta-tenant registers it), pta-tenant |
| `PTA_REQUIRE_MFA` | `false` (`scripts/dev-all.sh`: `true`) | whether nothing opens without a second factor at sign-in ([0022](../docs/architecture/0022-a-second-factor.md)); the sign-in pages ask for it by `PTA_MFA_PORTALS` ([pta-login](../pta-auth/login/README.md)) |
| `PTA_CALLER_KEY` | none in development | its key for the services, which refuse whoever has none ([0018](../docs/architecture/0018-known-callers.md)) |
| `PTA_BEHIND_PROXY` | `false` | behind a reverse proxy (forwarded headers; secure cookies) |
| `PTA_PORTAL_LANGUAGES`, `PTA_PORTAL_DEFAULT_LANGUAGE` | `fr,en,de,es,pt`, `en` | the languages, when the business has none of its own |
