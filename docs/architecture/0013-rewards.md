# 0013 Rewards for clients who bring new clients

**Status:** Accepted, 2026-12-27.

## Context

Clients invite friends ([0011](0011-invitations-and-emails.md)) and offer passes and subscriptions
([0012](0012-gifts.md)). When that brings a new client, they get something back.

## Decision

- **pta-customer** gives the rewards: it has the invitations, the gifts, the subscriptions, and hears from pta-booking.
- **An invitation counts once the friend's booking is confirmed**, not when they register: an account alone brings
  nothing. The event is the one that charges their free pass; that pass has the invitation's id. It is not taken back when they cancel.
- **A gift counts once used by someone who never was a client.** Whether they were is noted when the link is taken, before
  they have the subscription. What was announced when it was offered counts, whatever the owner decides since.
- **The owner decides**, for each article; nothing is given until then.
- **One id for the invitation or gift, the reward and what it gives**: a repeated event or request finds it done.
- **Sessions earned stand beside the pass held**, months follow it. For that, pta-booking uses, of two passes for the same
  article, the one ending first.
- **The client chooses their free session**, whose month starts that day: given at once, it might run out unseen.
- **The new client is not named** to who brought them; the staff see it.
- **The e-mail comes after, on its own**: a job sends those not sent yet, so that neither a booking event nor who uses a gift
  waits for the mail server. An instance takes note of an e-mail before sending it, so that two do not send the same.

## Consequences

- Someone may invite a second address of their own. The yearly limit of invitations contains it, and the owner sees every
  reward; there is no way to take one back.
- Free months and sessions appear in no order and no revenue.
