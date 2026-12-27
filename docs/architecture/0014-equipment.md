# 0014 The business's equipment, counted by kind

**Status:** Accepted, 2026-12-27.

## Context

A business owns mats, weights, speakers. Its owner wants to know, simply, how many there are, in what condition, and when,
where and how they are used.

## Decision

- **pta-booking** keeps it: equipment is at the venues and used in the sessions, both of which are there. No new service.
- **Counted by kind**: so many at each place in each condition. A machine is a kind there is one of.
- **Counts change by lines of a history only**, saved together: who, when, what, where. Nothing rewrites a line; a mistake
  is put right by counting again.
- **No fixed place** is a place: a coach's bag, a store. It is where the equipment of a removed venue goes.
- **Not the shop's products**: what is sold is an article, with its *sold out* switch, and is not counted here.
- Changes made at once follow each other (the row is locked), so that none is lost.

## Consequences

- The history grows by a line for each change, and names the staff who made it.
- A kind with a history is archived, never removed.
- With MongoDB, a failure between a change and its line leaves the change without it.
