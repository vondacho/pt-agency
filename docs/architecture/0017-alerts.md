# 0017 Alerts: a watcher of our own inside, a check from the outside

**Status:** Accepted, 2026-12-29.

## Context

Nothing told the operator that a service had stopped, that a refund was refused, or that the mailbox was blocked: one
had to look. The cluster has Prometheus and Grafana, but what matters most is not in their figures
(a refund that waits, a mailbox that refuses), and they fall with the cluster.

## Decision

- **`pta-watch`**, a small service: one look a minute at the pods, NATS's consumers, pta-booking's unsent
  events, the refunds that wait, and the mailbox (every ten minutes, or it would close).
- **Told when it lasts**, not when it happens: each thing has its time, then a reminder each day, and a word when it is over. What
  is wrong at the same look makes one message.
- **Two ways out**, each on its own: the platform's mailbox, and [ntfy](https://ntfy.sh) for the phone. What could not leave is
  tried again at each look.
- **What cannot be looked at counts as wrong**, and what was wrong there is not declared over.
- **A second check from the outside**, on GitHub: the sites, their certificates, and the watcher's page `/alive`, which says no
  when it has not looked, or can tell nobody, for 10 minutes.
- **It may do very little:** read pods and cronjobs of its namespace, and three columns of two tables.
- **What not every platform has is an extension**: a check of its own, which the core does not know. The backups'
  job (`pta-backup`) is one: `PTA_WATCH_EXTENSIONS=backups`. Once chosen, their job missing is an alert too.

## Consequences

- An alert says what is wrong, never whom it concerns: ntfy's servers, and whoever guesses the topic's name, may read it.
- What was told is in memory: when the watcher restarts, what is still wrong is told once more, and the week's e-mail only
  covers the time since.
- It reads the tables of two other services, against the usual rule, each service its own schema ([0007](0007-postgresql-documents.md)): its tests read their
  schema and code, and fail when these change.
- GitHub's schedule is late when it is busy: an outage of the whole cluster is told within 15 to 30 minutes.
- The database servers' disk and memory stay with the hosting's own alerts.
