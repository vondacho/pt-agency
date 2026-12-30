# 0019 A client's account is closed, not deleted

**Status:** Accepted, 2026-12-30.

## Context

A client who leaves could not: nothing closed their account, and their health answers stayed for ever, against
[0006](0006-health-data-anamnesis.md). Deleting everything at once would lose what the business must keep (what was paid),
what the client may want back (a pass still valid), and what others hold (a gift they gave).

## Decision

- **Closed, in one business.** By the client, on the site, or by the owner, in the back office; not by the staff. The
  sign-in account, for all the businesses, is not touched.
- **Said first, then done**: the sessions cancelled and what each gives back, by the rules of any cancellation; the passes
  and subscriptions, of no use any more and not refunded; what is erased and what is kept.
- **The health answers go at once**, every version; the name, contact details and notes are kept two years
  (`pta.closure.kept`), read by the owner only: a "Former client" to the coaches and the staff.
- **A closed account does nothing**: no booking, purchase, request, free pass, invitation nor gift (409 `AccountClosed`).
  A payment already under way is still recorded, and a gift already paid stays valid for who got it.
- **It opens again**: the client by signing in, unless the owner closed it, then only the owner. Passes still valid are of
  use again; the sessions cancelled and the training profile do not come back.
- **pta-customer holds the truth and tells the others**: it calls pta-booking (`/participants/{id}/closure`) and
  pta-training (`/customers/{id}/closure`) at once, then each minute until both answered, with the time of the closing, so
  that what came after a reopening is not touched. Each can be asked again. The client is told by e-mail once pta-booking
  answered, with what was cancelled.
- **pta-customer may have health answers erased, and never read**: an address of its own, the only one it may call at
  pta-training ([0018](0018-known-callers.md)).

## Consequences

- Closing does not wait for a service that does not answer: the account is closed, its sessions go later.
- A seat given up too late to be given back is free, and nobody moves up from the waiting list, as for any late
  cancellation.
- What was bought to open online is out of reach while the account is closed.
- **The name is not erased yet**: this comes next, two years after the closing; no account can be due before.
- Stripe keeps its own record of the payments, with the e-mail address, and the backups theirs for their time.
- Someone may ask to be erased earlier: it is their right, and still done by hand.
