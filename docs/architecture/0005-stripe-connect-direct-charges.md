# 0005 Stripe Connect: each business paid on its own account

**Status:** Accepted, 2026-12-04

## Context

Each deployment had the coach's own Stripe keys and one currency. On one platform, the money must still be each
business's, in its currency, and the platform may take a share.

## Decision

The platform's Stripe account is a Connect platform; each business connects its **own Standard account** (with its
own dashboard) through Stripe's onboarding, which its owner starts from the back office. Payments are **direct
charges** on that account (`Stripe-Account` header): the business is the merchant of record; the platform takes an
application fee (`PTA_PAYMENT_FEE_PERCENT`), given back with a refund. An order remembers the account and fee it was
charged with. `account.updated` (Connect webhook) tells when an account takes payments; until then the business's shop
offers the desk only. One business may stay paid on the key's own account (a deployment from before the platform).

## Consequences

- pta-invoicing holds one merchant per business; its `/platform/fees` reports what each business took and what the
  platform keeps, for pta-console.
- Invoices still come from Stripe in the business's name; documents of the platform's own (statements) are to come.
