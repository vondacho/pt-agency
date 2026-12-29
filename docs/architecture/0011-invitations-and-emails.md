# 0011 Invitations: one-time links, and e-mails sent by a service

**Status:** Accepted, 2026-12-27.

## Context

A business's owner, staff, coaches and clients invite people by e-mail; who registers with the link gets a free session.
Until now only Zitadel sent e-mails (codes, passwords), and people a business does not know yet were nowhere stored.

## Decision

- **pta-customer** keeps the invitations and sends their e-mails itself (Quarkus mailer), next to the customers and free
  passes they are about, so that a link is used and its pass given in one place. No notification service: there is one
  kind of e-mail. A second kind from another service is the moment to make one.
- **The platform's mailbox**, the one Zitadel uses, in the business's name; answers go to the business's contact address.
  Businesses bring no mailbox of their own.
- **The link is the right to the free session**, not the address: it may be forwarded, and works once. Its token (32
  random bytes) is stored as a hash, and travels after the `#` of the link, then in request bodies.
- **The link is taken before the pass is given**, by a write that succeeds only if the invitation did not change
  meanwhile: two people never both get a pass. What is interrupted between the two is finished when the same customer
  asks again.
- **Only at registration.** A customer created that moment may take an open invitation, nobody else: the registration
  creates the customer, uses the invitation, then links the account, so that a failure of the last step loses nothing.
- **The address is kept while the link works**, then erased; a keyed hash per business stays: a client
  invites nobody twice, nor whom someone else invited, unless that invitation was cancelled.

## Consequences

- pta-customer needs the mail server, pta-tenant and two keys more in its Secret; without the mail server only sending
  invitations fails.
- The daily limit per business (50) and the yearly ones per client, coach and member of the staff protect the shared mailbox's reputation.
- An address refused later by its own server is seen in the mailbox only.

## News of sessions (added 2026-12-29)

Clients are told when a session they are to come to is cancelled, moves or is confirmed, and when they get a seat from the
waiting list. This is the second kind of e-mail asked for by another service, the moment named above to make a notification
service. **pta-customer sends them all the same**: it has the clients' addresses and languages, the mailbox, the business's
name and the way to try again. A service of its own would ask it for all of that.

- **pta-booking decides who is told what**, comparing the sessions before and after a change, and saves it with the change
  ([0009](0009-nats-jetstream-events.md)); pta-customer decides how it is said.
- **The client's language** is the one they last used on the customers' portal while signed in, else the business's first.
- **Useful or not at all**: an e-mail the mail server refuses is tried again until the session starts, 3 days at most.
- These e-mails are outside the 50 a day: they answer a booking, nobody chooses the address.
- Kept only until sent: then the content is erased.
