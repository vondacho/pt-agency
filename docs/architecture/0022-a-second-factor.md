# 0022 A second factor: asked by portal, checked twice

**Status:** Accepted, 2027-01-02

## Context

An e-mail address and a password opened everything: the console, a business's back office with its clients and payments,
a coach's notes on their clients' health. Passwords get stolen and reused. Clients, whose own data alone is at stake,
should not be made to take a phone out for a yoga class, but may want to.

Accounts are one per person for the whole platform ([0010](0010-zitadel-project-roles.md)): the same one may be a client
here and a coach there. Zitadel's own setting asks every account for a second factor, or none.

## Decision

**Who works must have a second factor; a client may.** An authenticator app, or the device itself (fingerprint, face,
PIN, security key). No code by e-mail, whose mailbox the same password often opens, nor by SMS.

- **The portal asked for decides, not the account.** The sign-in pages (`pta-login`) know which portal a sign-in goes back
  to; `PTA_MFA_PORTALS` lists those which ask. Zitadel's pages read one setting for all of it (set one up, ask for it, no
  "Skip"), which ours answers by portal: a small patch rather than copies of its pages.
- **The portals check again.** The sign-in says how somebody proved who they are (`amr` in the ID token, `mfa` when two
  factors were given). A portal for who works opens nothing without it, however the session was obtained.
- **Whoever has one is asked for it everywhere**, the customers' site too: it protects the account, not a page.
- **Demonstration businesses do not ask**: invented data, accounts made to be lent.
- **One page for everybody** to see to their second factor, on the sign-in site (`/second-factor`), opened from each
  portal. Changing it takes having given it less than ten minutes ago.
- **Ten wrong codes lock the account.** Codes are only asked for after the right password, so nobody is locked out by a
  stranger; wrong passwords therefore lock nothing.

**A lost phone** is settled by people who know each other: the owner for their team and their clients, an operator for the
owners. Not by an owner for another owner, an operator, or somebody who works for another business too: one business must
not weaken another's door. The person is told by e-mail each time. No recovery codes: Zitadel has none, and two devices
do the same.

## Consequences

- The last operator who loses everything comes back only from the server ([playbook](../../deploy/PLAYBOOK.md), section 17).
- The sign-in pages start asking before the portals check: the other way round, who works would be told that a second
  factor is missing, and have nowhere to set it up.
- A patch (`pta-auth/login/patches`) is checked at each Zitadel upgrade by the image's build, which stops when the place
  it changes is no longer there.
- Should pta-tenant not answer, the sign-in pages do not know the portal and ask for nothing: the portal then refuses.
- Zitadel's own console is not one of our portals: its administrator's account is protected by hand.
