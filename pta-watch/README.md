# pta-watch

Looks at the platform every minute, and tells its operator, by e-mail and on their phone, when something fails. What it
watches and when it speaks: [features/tell-the-operator.feature](features/tell-the-operator.feature). What to do then, and how to set
it up: [deploy/PLAYBOOK.md](../deploy/PLAYBOOK.md), section 14. Why so: [ADR 0017](../docs/architecture/0017-alerts.md).

| File | What it does |
|---|---|
| `src/checks.ts` | the pods, the events, the database, the mailbox: what each finds wrong |
| `src/told.ts` | what the operator knows already: when to tell, to remind, to say that it is over |
| `src/ways.ts` | the e-mail and the notification, tried again until they leave |
| `src/watcher.ts` | one look at everything; the weekly e-mail; `/alive` |
| `src/extensions/` | what not every platform has, each with its switch: the backups, `PTA_WATCH_BACKUPS` ([their scenarios](features/watch-the-backups.feature)) |
| `src/outside.ts` | the check from the outside, run by GitHub ([watch.yml](../.github/workflows/watch.yml)), without any dependency |

```sh
npm test -w pta-watch                    # the rules, one by one
npm run test:acceptance -w pta-watch     # the scenarios: cluster, NATS, mailbox and ntfy played, PostgreSQL real (Docker)
```

One more thing to watch: a `Check`, its scenario, its line in the playbook's table. What not every platform has is an extension: a
check in a file of its own, with its switch in `src/extensions/index.ts`; the core does not know it. The settings are in
`deploy/jcloud/pta-watch.yaml` and `deploy/secrets/pta-watch.example.env`.
