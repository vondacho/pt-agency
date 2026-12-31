# 0003 Three portals per business, and the operator's console

**Status:** Accepted, 2026-12-03; amended by [0008](0008-node-portals.md): the portals' names and technology

## Context

The customers' site and the staff's back office were the only front ends; coaches had no tool of their own, and
nobody ran the platform itself.

## Decision

Each business has three portals, each one application serving every business by host:

- **pta-www**, its customers': discover, book, buy passes and subscriptions, pay.
- **pta-backoffice**, its owner's and staff's: catalogue, desk requests, customers, planning, payments setup.
- **pta-workspace**, its coaches': the day's sessions with who comes, attendance, availability for appointments.

**pta-console** is the platform operator's, no business's: it registers businesses, their sign-in and people, and reads
the platform's fees. The portals store nothing: they relay to the services, with the session in an HttpOnly cookie.

## Consequences

- A coach's identity is the same in every business (instructor `account` = the account's subject), so their agenda
  can span businesses ([0004](0004-one-sign-in-organizations.md)).
- Four Angular SPAs share their look and their conventions (the `X-PTA-Request` header against CSRF, problem
  documents).
