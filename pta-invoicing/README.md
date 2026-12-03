# pta-invoicing
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-invoicing.yml/badge.svg)

Subscriptions and passes bought online, paid through [Stripe Checkout](https://docs.stripe.com/payments/checkout):
the participant pays on Stripe's hosted page, so no card data reaches the coach. Orders live in MongoDB (database
`pta-invoicing`, collections and indexes by Liquibase MongoDB); an order is one document, saved only if unchanged
since read, so a notification and a reconciliation settling it at once cannot both win: the loser reads again.

## Currency and payment methods, per instance

- `PTA_PAYMENT_CURRENCY`: `chf` (default) or `eur`, e.g. `eur` for a coach in Portugal.
- The methods offered are the ones **enabled in the instance's Stripe Dashboard** (Settings → Payment methods): no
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
- A paid order whose activation failed keeps the error and is retried every minute;
  `GET /orders?status=PAID` lists the ones still waiting.

## A session paid when booked

A client without a pass pays for the session itself: pta-booking holds the slot (35 minutes), `POST
/checkouts/appointments` charges the service's price in the session's format, and once paid the order books the held
slot (`POST /appointments/{id}/confirm` on pta-booking). Nothing to do by hand:

- the slot lost meanwhile (the hold expired and someone booked it): the payment is refunded at once (Stripe refund);
- the checkout abandoned: the hold is set free;
- the session cancelled in time: pta-booking publishes `PaidBookingCancelled` on RabbitMQ (exchange `pta.booking`),
  consumed here from the queue `pta-invoicing.booking-events`: the payment is refunded, once.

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

In production: `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET` (of a webhook endpoint created in the dashboard for
`https://<host>/webhooks/stripe`, with the four events above), `PTA_INVOICING_MONGODB_URL`, `PTA_PAYMENT_CURRENCY`,
`PTA_SHOPPING_URL`, `PTA_CUSTOMER_URL`.

## Several businesses

Every call names its business in the `X-PTA-Tenant` header (see [pta-common](../pta-common/README.md#tenants)), and
an order belongs to the business it was placed with. Stripe's notifications name no business: `/webhooks/stripe`
finds it from the checkout session's order, then settles it there; the activations to retry are retried in each
business having some, and a `pta.booking` message is applied in the business it names (one without names
`pta.tenant.legacy`). One Stripe account and one currency still serve every business: each coach's own account
(Stripe Connect) comes next.
