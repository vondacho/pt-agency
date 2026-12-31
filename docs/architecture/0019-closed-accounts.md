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
- **Two years later (`pta.closure.kept`), who they were is erased**, each day, unless the account was opened again:
  - in pta-customer, at once: name, birth date, contact details, addresses, notes, language; then their name on the gifts and
    invitations they sent, and the words of the gifts they sent and received;
  - in pta-booking, where they live and the notes of their personal trainings; in pta-training, their programmes
    (`POST …/erasure`, pta-customer's only). Who does not answer is asked again the next day.

  Their id stays on what they bought and booked, so that the figures do not change: the owner too reads "Former client". There
  is no way back (`AccountErased`): who signs in later signs up as anyone new, and the new client replaces the old one on
  their sign-in account.
- What the platform does not erase: their sign-in account, theirs and good for other businesses; the payments as Stripe
  keeps them, with the e-mail address; the backups, for their time; the keyed hash of an address once invited, which says
  no name ([0011](0011-invitations-and-emails.md)).
- **Who asks to be erased earlier is, at once**: the owner does it in the back office, on an account closed already and whose
  closing is settled, since who they were is needed to tell them what it cancelled. The same is erased and kept as two years
  later. The owner is told first what cannot be erased from here, and what was paid and not collected: nobody would know whom
  to hand it to. The platform tells the client nothing: who asked is answered by the owner. A service that does not answer is
  asked again each day.
