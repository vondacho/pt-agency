# 0016 Backups: proven by a restore, encrypted for one key, locked in a store

**Status:** Accepted, 2026-12-29.

## Context

Everything the platform knows is in PostgreSQL, uploaded files included: the databases `pta` and `zitadel`. Backups were made
by hand, now and then, and never restored. They hold health data ([0006](0006-health-data-anamnesis.md)).

## Decision

- **A job every six hours** (`pta-backup`): at most six hours of work are lost. A few minutes at most would take
  PostgreSQL's journal, sent continuously by the database servers, which this repository does not manage.
- **Restored before it counts.** Each dump is restored into an empty PostgreSQL inside the job, thrown away after: every
  table must be there with as many rows as when it was read (both in the same snapshot). What is sent is read back.
- **Encrypted with `age` for the owner's key.** The cluster only has the public half: whoever gets into it, or into the
  store, reads no backup. The price: without the private half, nobody ever does.
- **Kept outside the cluster**, in an S3 store in Switzerland (Infomaniak's), and **locked** there (Object Lock, compliance): nobody
  deletes or changes a backup before its time, the owner included. A name can still be given to a newer version, so the
  oldest version of a name is the backup.
- **30 days**: all of the last 7, then the first of each day (UTC). An erased client is gone from the backups after a
  month. The job itself removes what is outdated, once a newer backup has succeeded.
- **Restored beside** the live database; taking its place is a step of its own (deploy/PLAYBOOK.md, section 8).

## Consequences

- The two databases are read one after the other: a person who signed up in between may be in one only.
- NATS's messages are not saved: pta-booking keeps in the database those not sent yet ([0009](0009-nats-jetstream-events.md)).
- Stripe goes on by itself: after a restore, its payments since the backup are to be compared by hand.
- The locks depend on the store: `scripts/check-backup-store.sh` shows them on the bucket itself.
- A compromised cluster could stop making backups, or make false ones: the good ones stay, up to 30 days.
- The job's PostgreSQL must be as recent as the server's: its image names the major version.
