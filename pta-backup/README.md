# pta-backup

The backups of the platform's databases: a job of the cluster, every six hours ([why so](../docs/architecture/0016-backups.md)).
What it does is in [its scenarios](features/back-up.feature); how to look after it, and to restore, in
[the playbook](../deploy/PLAYBOOK.md), section 8.

For each database: `pg_dump` in one snapshot, restored into a PostgreSQL inside the job and compared, encrypted
([age](https://age-encryption.org)), sent locked to an S3 store and read back; then those whose time is over are removed. A
database that fails does not hold back the other; the job then ends with an error.

| | |
|---|---|
| `src/main.ts` | the job |
| `src/databases.ts` | reading, and the restore that proves it |
| `src/store.ts`, `src/crypt.ts` | the S3 store and its locks, the encryption |
| `src/kept.ts` | the names, and how long |
| `src/owner.ts` | the owner's side: `scripts/restore-backup.sh`, `scripts/check-backup-store.sh` |

Its settings are listed in [deploy/secrets/pta-backup.example.env](../deploy/secrets/pta-backup.example.env); besides,
`PTA_POSTGRESQL_HOST` and `_PORT`, `PTA_BACKUP_DATABASES` (`pta zitadel`), `PTA_BACKUP_DB_USER` (`backup`).

```shell
npm test                    # the rules
npm run test:acceptance     # the scenarios: the image, against PostgreSQL and an S3 store with locks, in Docker
```
