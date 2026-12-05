# pta-backoffice
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-backoffice.yml/badge.svg)

The agency staff's back office. It hosts the staff SPA (Angular, in `src/main/webui`, served by Quinoa) and relays
its API calls (`/api/**`) to pta-shopping, pta-customer, pta-booking, pta-invoicing and pta-training. It stores no data.

- **Articles**: the shop's sessions, subscriptions, passes and programmes; create, change, close (no longer on sale) or
  remove. A programme (`PROGRAM`) sells one of the business's templates (pta-training's, chosen in the form): once
  paid online, the customer gets their own copy, assigned to them, which their coach may adapt.
  To let newcomers try the business, sell a pass tagged `TRIAL` (e.g. one class at a reduced price): only someone who
  has never been a customer may buy it.
- **Requests**: subscription requests made in the shop and paid at the desk, oldest first; confirm (the subscription
  starts on the chosen day) or turn down. The menu shows how many are waiting.
- **Customers**: searchable by name, e-mail or phone; each with contact details, subscriptions and requests.
- **Sessions**: a week's planning with seats; schedule, change or cancel a session, see who is booked or waiting.
- **Payments**: whether customers can pay online, on the business's own Stripe account (Stripe Connect); its **owner**
  sets it up, or goes on setting it up, on Stripe's pages (country, who the business is, its bank account), back here
  afterwards.
- **Marketplace** (its **owner** only): the packs of its exercises for sale it sells to other businesses — title and
  description in the portal's language, the exercises (those its coaches marked for sale), a price in the business's
  currency; a draft, published or withdrawn (one sold is withdrawn, not removed) — and who bought them. The packs
  other businesses sell, with what they hold: **buying** one opens Stripe Checkout, paid to the seller's Stripe account
  (pta-invoicing, a licence order in the seller's business); back here, the page follows the order until the pack is
  held, and the business's coaches find its exercises in their library, read only, as the seller keeps them.

**Header**: the business's, as on its sign-in pages: its picture under its shade and colours, its logo (else its
initials), the portal's name; the menu under them. Drawn with the business's brand files in pta-tenant, served at
`/brand/logo`, `/brand/banner` and `/brand/theme.css` (its colours, for the whole portal).

**Languages**: French, English, Spanish, Portuguese and German, switched in the header (kept in the browser), with the
business's currency for its prices; the business's own languages (`brand.languages` in pta-tenant, set in
pta-console), else `PTA_PORTAL_LANGUAGES` and `PTA_PORTAL_DEFAULT_LANGUAGE`. Its sign-in pages follow (see
[pta-auth](../pta-auth/README.md#languages-of-the-sign-in-pages)).

## Access

Every page needs a signed-in user (OpenID Connect code flow, client `pta-backoffice`; the session is an HttpOnly
cookie, no token reaches the browser). The API needs the role **`staff` of the business it serves**: the group `staff` of
that business's organization (see [pta-auth](../pta-auth/README.md#one-sign-in-several-businesses)); staff of another
business is nobody here. Except `/api/me`,
which tells the SPA whether the user is staff: others see "No access to the back office". State-changing calls need
the `X-PTA-Request: 1` header, which the SPA sends (protection from CSRF, with the Lax session cookie).

## Run locally

`scripts/dev-all.sh` at the repository's root starts it on :8085 after pta-www, whose Keycloak (:8180, realm and theme of pta-auth) it shares;
sign in as `dana` (credentials in `pta-auth/realm/dev/pta-realm.json`, test only). Alone:

```sh
mvn -f pta-backoffice quarkus:dev
```

It then starts the Keycloak itself with the same realm, but the services must run for the pages to show data.
To work on the SPA alone, `npm start` in `src/main/webui` serves it on :4200 and proxies `/api` to :8085.

## Configuration

| Property / variable | Default | Purpose |
|---|---|---|
| `PTA_SHOPPING_URL` | `http://localhost:8083` | pta-shopping |
| `PTA_CUSTOMER_URL` | `http://localhost:8082` | pta-customer |
| `PTA_BOOKING_URL` | `http://localhost:8080` | pta-booking |
| `PTA_INVOICING_URL` | `http://localhost:8084` | pta-invoicing (payments, packs bought) |
| `PTA_TRAINING_URL` | `http://localhost:8089` | pta-training (packs, the marketplace) |
| `PTA_BACKOFFICE_PUBLIC_URL` | `http://localhost:8085` | its address when it serves one business (`PTA_TENANT`): Stripe sends the user back there |
| `PTA_OIDC_URL`, `PTA_OIDC_SECRET` | (prod) | realm URL and secret of the client `pta-backoffice` |
