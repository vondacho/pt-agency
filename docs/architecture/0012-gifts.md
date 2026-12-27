# 0012 Gifts: a pass or a subscription, by a one-time link

**Status:** Accepted, 2026-12-27.

## Context

An invitation gives a new client one free session. People also want to offer a whole pass or subscription, to someone who
may be a client already: the owner for free, the staff, coaches and clients by paying for it.

## Decision

- **pta-customer** keeps the gifts and sends their e-mails, next to the invitations (see
  [0011](0011-invitations-and-emails.md)): the same mailbox, tokens and hashes, and the same order, the link taken before
  the subscription is given.
- **Not an invitation of another kind**: a gift is for anyone, lasts a year, is not limited per person and year, and may
  be paid for. They share the daily limit of e-mails, which protects the mailbox.
- **The link is the right to the gift**, not the address: it may be forwarded, and works once.
- **Paid first, then sent.** pta-invoicing takes the payment for the shop's price and tells pta-customer, which then sends
  the link; told again until the mail server accepted it, never given up. The limits are checked before paying: what is paid is sent.
- **Only the owner's are free**: who offers comes from the session in every portal (one module of pta-portal-kit), never
  from the request. The payer of a gift is a customer, or stands as an id derived from their account.
- **Only the owner gives money back**, while the gift is not used: the link is cancelled first, then the payment refunded,
  so that nothing is both used and refunded. A gift that is gone when its payment arrives is refunded at once.
- **The terms are fixed when offered**, so that the article may change or go in the year the link works.
- **Given as if bought**: a subscription with the gift as its payment reference (`gift:<id>`), which makes giving it
  idempotent, and makes the recipient a customer, no newcomer any more.

## Consequences

- Free gifts appear in no order and no revenue.
- A gift not used within a year is lost; until then it can be cancelled.
- A gift offered and not paid waits 8 days, then is removed; a payment that arrives later is given back.
- The giver sees whether it was used, not by whom; the owner sees everything.
