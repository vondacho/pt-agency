# pta-invoicing
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-invoicing.yml/badge.svg)

Subscriptions, passes, programmes, packs of exercises and products bought online, paid through [Stripe Checkout](https://docs.stripe.com/payments/checkout):
the participant pays on Stripe's hosted page, so no card data reaches the coach. Orders live in PostgreSQL (schema
`invoicing`: `orders`, a row per order, its state a JSONB document, and `merchant`, a business's Stripe account; tables by Liquibase, see pta-storage); an order is saved
only if unchanged since read, so a notification and a reconciliation settling it at once cannot both win: the loser reads again.

## Currency and payment methods, per business

- The currency is the business's, as pta-tenant registers it (`PTA_TENANT_URL`), e.g. EUR for Fabien in Portugal,
  CHF for Lucia; `PTA_PAYMENT_CURRENCY` (`chf` by default) for a business pta-tenant does not know.
- The methods offered are the ones **enabled in the business's Stripe Dashboard** (Settings → Payment methods): no
  method is imposed by the code. In Portugal: cards, **MB WAY** (immediate, confirmed in the app within 4 minutes)
  and **Multibanco** (a reference paid within 7 days: the order stays `PENDING` until Stripe's
  `checkout.session.async_payment_succeeded`). Neither MB WAY nor Multibanco supports recurring payments.
- The checkout speaks the participant's language (`language` of `POST /checkouts`: fr, en, de, es, pt).

## How an order goes

`PENDING` (checkout open) → `PAID` (Stripe notified the payment) → `ACTIVATED` (the subscription exists in
pta-customer). An abandoned checkout becomes `EXPIRED`, a refused asynchronous payment `FAILED`.

- The price is the catalogue's (pta-shopping); the purchase is checked against the customer's subscriptions
  (pta-customer) before any payment.
- Stripe notifies `POST /webhooks/stripe`; every notification's signature is verified.
- A participant coming back before the notification gets the order settled by asking Stripe.
- **A paid order is never given up**: what it pays for is asked again each minute, after 10 tries less and less often
  (2, 4… at most 60 minutes apart), as long as it takes. `GET /orders?status=PAID` lists the ones still waiting, with the
  last error.
- **What cannot be given is refunded**: refused by the service asked (404, 409 or 422, but `ConcurrentModification`), a
  session whose day is over, or something bought for good and paid twice (the payment received last). The order is then
  `refunding: true` until Stripe gave the payment back, tried as often as above; then `REFUNDED`. Any other error is ours
  or passing: tried again, never refunded.
- Orders given up before version 0.19.0 were set aside (`setAside` in their document): neither tried nor refunded, for the
  agency to look at.
- A **programme** (an article tagged `PROGRAM`, its `program` the template it sells) is not a subscription:
  pta-customer is not asked; the order keeps the template (`program`) and, once paid, is `ACTIVATED` when pta-training
  has made the customer's own copy, assigned to them (`POST /programs/{template}/sold`; the same order: the same copy).
- A **product** (an article tagged `PRODUCT`) is paid online and collected at the studio: no subscription is checked nor
  made, and the order (`product: true`) is `ACTIVATED` as soon as paid. `GET /orders/to-collect` lists those not
  collected yet, oldest first; `POST /orders/{id}/hand-over` marks one as handed over (`handedOverAt`), for good. A
  product `soldOut` is refused before any payment (`SoldOut`, 409); a checkout already open then can still be paid.
- A **digital product** (tagged `DIGITAL`: files and links kept by pta-shopping) and a **pack of exercises** (tagged
  `EXERCISES`, naming one of the business's packs) are paid online and opened in the customer's account, for good. The
  order says so (`digital: true`, `pack`); a digital product is `ACTIVATED` as soon as paid, a pack once pta-training
  opened it to the customer (`POST /packs/{id}/sold`). One bought already is refused (`AlreadyBought`, 409), as is a
  digital product with nothing to open yet (`NotForSale`, 422). `GET /articles/{id}/sold` says whether customers paid
  for an article, so that what they hold is not removed.

## A gift

`POST /checkouts/gifts` (`gift`, `giver`, `email`, `successUrl`, `cancelUrl`, `language`) takes the payment of a pass or a
subscription offered to someone else (pta-customer's gifts) at the shop's price, by who offers it: a customer, or a member
of the staff or a coach (an id derived from their account's; `GET /orders/{id}?account=<id>` is then their order). What
the giver holds does not matter. Only their own gift, not paid yet (`UnknownGift` 404, `GiftNotPayable` 409); asked again,
the checkout still open is answered.

- Once paid, the order is `ACTIVATED` when pta-customer sent the gift. A gift cancelled or removed meanwhile gives the
  payment back.
- `GET /orders/gifts` lists the gifts' orders paid or refunded. `POST /orders/{id}/gift-refund` cancels the gift, then
  refunds it; refused once used or expired (`GiftNotRefundable`, 409), and to be asked again if Stripe failed.

## A product bought by a business

`POST /checkouts/businesses` (`buyer`, `article`, `email`, `successUrl`, `cancelUrl`, `language`; the seller is the
request's business): a product or a digital product, at its price for businesses (pta-shopping's `market`), paid to the
seller less the platform's fee. Refused: not offered to businesses or the business's own (`NotForBusinesses`, 422), sold
out (`SoldOut`), a digital product bought already (`BusinessHolds`, 409). The order is the seller's, with its `buyer`: a
product waits at the seller's studio, among the seller's `GET /orders/to-collect`; a digital one is the buyer's to open.
`GET /purchases` lists what the request's business bought so, each with its `seller`.

## A pack of exercises bought by a business

A **licence order** (`POST /checkouts/licences`: `buyer`, `pack`, `email`, `successUrl` — `{order}` replaced by the
order's id —, `cancelUrl`, `language`) is made in the **seller's** business: the money goes to its Stripe account,
like its customers' payments, less the platform's fee. Before any payment, the pack is checked with pta-training
(`PTA_TRAINING_URL`): the seller's, published, priced in the seller's currency, not the buyer's own and not held by it
already (problems `UnknownPack` 404, `PackNotOffered` 422, `PackHeld` 409). Its customer is the buying business (an id
derived from its slug); `GET /orders/{id}?buyer=<slug>` is its order. Once paid, it is `ACTIVATED` when pta-training
has granted the buyer the licence (retried like any activation).

A trial (an article tagged `TRIAL`) is not sold to who has already been a customer of the business: the checkout fails
with 409 (`TrialForNewcomers`) before any order or Stripe call, as pta-customer's eligibility tells.

## A session paid when booked

A client without a pass pays for the session itself: pta-booking holds the slot (35 minutes), `POST
/checkouts/appointments` charges the service's price in the session's format, and once paid the order books the held
slot (`POST /appointments/{id}/confirm` on pta-booking). Nothing to do by hand:

- the slot lost meanwhile (the hold expired and someone booked it): the payment is refunded at once (Stripe refund);
- the checkout abandoned: the hold is set free once its time is over, or at once when the client comes back to the site by
  Stripe's back link; whoever pays all the same afterwards is refunded;
- the session cancelled in time: pta-booking publishes `PaidBookingCancelled` on NATS JetStream (stream `PTA_BOOKING`,
  subject `pta.booking.PaidBookingCancelled`), consumed here by the durable consumer `pta-invoicing`: the payment is
  refunded, once. The order is `refunding: true` at once, until Stripe gave the payment back, as above.

## Running it with Stripe test mode

The keys are secrets: never commit them. In dev, put them in a `.env` file next to this README (git-ignored):

```
STRIPE_SECRET_KEY=sk_test_...
STRIPE_WEBHOOK_SECRET=whsec_...
```

- `STRIPE_SECRET_KEY`: Stripe dashboard → Developers → API keys, in **test mode**.
- `STRIPE_WEBHOOK_SECRET`: printed by the [Stripe CLI](https://docs.stripe.com/stripe-cli) when forwarding the
  notifications to the dev service:

  ```
  stripe listen --forward-to localhost:8084/webhooks/stripe \
    --events checkout.session.completed,checkout.session.expired,checkout.session.async_payment_succeeded,checkout.session.async_payment_failed
  ```

Without the CLI, orders are still settled when the participant comes back to the shop.
Pay with Stripe's [test cards](https://docs.stripe.com/testing), e.g. `4242 4242 4242 4242`, any future date and CVC.

Without `STRIPE_SECRET_KEY`, online payment is reported unavailable and the shop only offers the desk.

In development, the test key of `.env` is Fabien's own (`%dev.pta.payment.own-account-business`): his shop is paid
on it as before. Setting up Lucia's in her back office (Payments) creates a **test-mode connected account** on that
Stripe account (Connect must be enabled in its dashboard), and Stripe's onboarding in test mode takes test data.

In production: `STRIPE_SECRET_KEY` (the platform's), `STRIPE_WEBHOOK_SECRET` (of a webhook endpoint created in the
dashboard for `https://<host>/webhooks/stripe`, with the four events above), `STRIPE_CONNECT_WEBHOOK_SECRET` (of a
second endpoint, at the same address, **listening to events on connected accounts**: the same four checkout events and
`account.updated`), `PTA_PAYMENT_FEE_PERCENT`, `PTA_POSTGRESQL_HOST` (`_PORT`, `_DATABASE`), `PTA_INVOICING_DB_USER`, `PTA_INVOICING_DB_PASSWORD`, `PTA_TENANT_URL`, `PTA_SHOPPING_URL`,
`PTA_CUSTOMER_URL`, `PTA_TRAINING_URL`; `PTA_PAYMENT_OWN_ACCOUNT_BUSINESS` for a deployment from before the platform whose key is the
coach's own.

## Tests

`AcceptanceTest` runs [the scenarios](src/test/resources/features/payments) through the API, Stripe's signed notifications
and pta-booking's events, and writes `target/cucumber/pta-invoicing.html`. pta-shopping, pta-tenant, pta-customer,
pta-booking and pta-training are played by Microcks from their `doc`, Stripe from the part of its contract used here
(`src/test/resources/stripe`; [why](../docs/architecture/0015-acceptance-tests.md)): no key, no call to Stripe.
`StripeItselfTest` asks the real Stripe, in its test mode, whether it still answers our gateway so: a checkout opened and
read back, a payment refunded once even when asked again. The build leaves it out; it runs each night on GitHub with the
secret `STRIPE_TEST_SECRET_KEY`, and here with `STRIPE_TEST_SECRET_KEY=sk_test_... mvn test -Dgroups=stripe` (a live key is
refused). A restricted key is enough, with write access to Checkout Sessions, PaymentIntents, Charges and Refunds. Nothing
checks a payment on Stripe's own page.
`ContractTest` checks that the service answers what [its examples](doc/examples.yaml) say: Microcks plays them to the
customers' portal's scenarios.

`InvoicingIT` tells a short story from outside, on what is deployed: with `mvn verify` the Java package, with
`mvn verify -Dnative -Dquarkus.native.container-build=true` the native executable ([when](../README.md#run-locally)). A new
table needs its line there.

## Several businesses

Every call names its business in the `X-PTA-Tenant` header (see [pta-common](../pta-common/README.md#tenants)), and
an order belongs to the business it was placed with. Stripe's notifications name no business: `/webhooks/stripe`
finds it from the checkout session's order, then settles it there; the activations to retry are retried in each
business having some, and a `pta.booking` message is applied in the business it names (one without names
`pta.tenant.legacy`).

## Each business paid on its own Stripe account (Stripe Connect)

The platform's Stripe account is a Connect platform; each business connects its **own Stripe account** (a Standard
account, with its own dashboard) and is the merchant of record of its customers' payments: the checkout is a **direct
charge** on that account (`Stripe-Account` header), refunds too, and the platform takes `PTA_PAYMENT_FEE_PERCENT` of
each payment as an application fee (given back with a refund). An order remembers the account and fee it was charged
with.

- `GET /payments`: what was paid to the business online, refunded since or not, the latest payment first; the 200 latest
  at most. The back office shows it to the business's owner only.
- `GET /payments/account`: how the business is paid: `CONNECTED` (its account takes payments), `OWN_ACCOUNT` (the key's
  own account, `pta.payment.own-account-business`) or `NONE` yet; with the account's state at Stripe (asked again
  while it does not take payments) and the business's currency.
- `POST /payments/account/onboarding` `{email, country, returnUrl, refreshUrl}`: creates the business's account once
  (idempotent per business), then answers a one-time link to **Stripe's onboarding**, where the business tells who it
  is and where to pay the money out; Stripe sends it back to `returnUrl` (or `refreshUrl` once the link expired).
  pta-backoffice-portal's Payments page drives it.
- `account.updated` (Connect webhook): the account's state follows (`charges_enabled`, `details_submitted`,
  `payouts_enabled`); `checkouts/availability` is true once the account takes payments.

`GET /platform/fees?from=&to=` (no `X-PTA-Tenant`: the platform's own query, across businesses; default this month):
per business and currency, the payments taken, their total, the platform's fees, and what was refunded since (fees
given back included); pta-admin-portal shows it.

Checkouts of a business with no account taking payments fail with 503 (`PaymentsNotConnected`), and the shop offers the
desk only.
