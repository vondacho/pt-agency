# 0021 A client takes their data away

**Status:** Accepted, 2026-12-31.

## Context

A client may ask a business for everything it holds about them, and for a copy another service can read. Nothing gave it to
them: the owner would have had to gather it by hand from four services.

## Decision

- **The client helps themselves**, on the business's site: from their profile, before closing their account, and once it is
  closed. Once who they were is erased ([0019](0019-closed-accounts.md)), there is nothing left to give.
- **One file, two readers**: a ZIP with a page in the client's language, which needs neither the Internet nor a script, and the
  same data as JSON.
- **One business.** Each has its own clients; the page says that the others, and the sign-in account, are apart.
- **Everything the services record about them**, past things included: who they are, passes, requests, sessions and whether they
  came, online payments, gifts and invitations sent, rewards, every version of the health answers, the programmes they were given.
- **Notes about them exist or not**: what the owner and the coaches wrote for themselves is not in the file, which says that it
  exists and whom to ask. The business may need to take somebody else's name out first.
- **Other people stay out**: of a friend, what the client typed, and what became of the gift or invitation; never who used it.
- **Everything or nothing**: when a service does not answer, there is no file. One lacking something would look complete.
- **The customers' portal gathers it**, by the addresses it could call already, and names each field it gives: one that a service
  adds later is not given away by accident. No service learns the health answers for this.

## Consequences

- Nothing is stored: the file is made when asked for, and no cache keeps it.
- **A service that starts recording something about a client adds it to `src/export.ts`**, or the file is not complete any more.
- A programme still a draft is its coach's, and is not given. The files and videos bought are named, not copied: they open in My
  purchases.
- What Stripe and the sign-in account hold is theirs to give.
