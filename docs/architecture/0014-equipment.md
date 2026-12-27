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

- **Usage comes from the sessions**: a class says what each session needs, and a job writes what was used the night after,
  once the coach could tell who came. A line's id comes from its session and equipment: written once however often it runs.
- **A shortage warns, and blocks nothing**: planning goes on, someone may bring some more.
- **Coaches report, staff settle**: a coach's report changes no count.
- **A piece has a number only where its kind asks for it**: most are not worth telling apart. Its number is never used
  again, so that an old label never shows another piece. The counts are then derived from the pieces, and usage and
  shortages stay by kind.
- **A label holds an address**, the back office's page: any phone reads it, and signing in protects it.
- **Value is straight-line** over the kind's useful life: simple to explain, an indication and not the accounts'.
- **Kept in the kind's own document**: no new table; those stored before read as without labels, prices or maintenance.

## Consequences

- The history grows by a line for each change, and names the staff who made it.
- A kind with a history is archived, never removed.
- An attendance corrected after that night does not change the usage; staff can note a use by hand.
- With MongoDB, a failure between a change and its line leaves the change without it.
