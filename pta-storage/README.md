# pta-storage
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-storage.yml/badge.svg)

The services' storage in PostgreSQL: each aggregate is a **JSONB document** in a table of its service's schema. A
library (no application of its own) used by pta-booking, pta-customer, pta-invoicing, pta-shopping, pta-tenant and
pta-training. Its dependencies bring the reactive PostgreSQL client, the JDBC driver and Liquibase (tables and indexes,
applied over JDBC at start).

## Tables of documents

`Documents<T>` is one table of documents:

| column       | type          |                                                                  |
|--------------|---------------|------------------------------------------------------------------|
| `id`         | `text`        | primary key: the aggregate's id                                  |
| `tenant_id`  | `text`        | the business it belongs to                                       |
| `version`    | `bigint`      | raised by each write: an optimistic lock for those who need one  |
| `data`       | `jsonb`       | the aggregate's state, written and read by the service's Jackson |
| `updated_at` | `timestamptz` |                                                                  |

Every statement names the business (`tenant_id`): another business's document is never read, changed nor removed,
even by its id; a write on an id another business holds fails (`IdTakenException`). The few queries across businesses
(the platform's, a webhook finding whose an order is) are named so: `acrossBusinesses`, `tenantsWhere`.

- `put`: writes whatever the version. `putIfVersion`: only if unchanged since read (0: only if new); false otherwise,
  the service refuses the change (orders, sessions: `ConcurrentModification`).
- `update`: read, changed, written if unchanged meanwhile, else again (a few times).
- `Where`: a condition in SQL over `id`, `version`, `data` (e.g. `data->>'name' = ?`); parameters are always bound,
  never written in the SQL. `Where.compare` only takes known comparisons (`=`, `<>`, `<`, `<=`, `>`, `>=`, `like`).
  JSONB operators made of `?` (`?|`, `?&`) are written as functions (`jsonb_exists_any`, `jsonb_exists`).

A JSON document's fields are the service's `…Document` classes (`infrastructure/data/postgresql`): renaming one is a
data migration. Files (logos, banners, exercise pictures) are `bytea` rows, not documents.

## One database, a schema and a user per service

In production the services share one PostgreSQL database (`PTA_POSTGRESQL_HOST`, `PTA_POSTGRESQL_PORT` (5432),
`PTA_POSTGRESQL_DATABASE` (`pta`)), each in a schema of its own, with a user of its own that only owns that schema
(`PTA_<MODULE>_DB_USER`, by default the schema's name, and `PTA_<MODULE>_DB_PASSWORD`). Liquibase keeps its changelog
tables in the service's schema. Create the schemas and users once, as the database's owner:

```sql
-- for each of: booking, customer, invoicing, shopping, tenant, training
create user booking with password '…';
create schema booking authorization booking;
revoke all on schema public from booking;
```

In development the services share one PostgreSQL, as in production: the `postgres` service of
`compose-devservices.yml` (Quarkus' Compose Dev Services), whose database `pta` gets every service's schema from its
`db/postgresql/dev-schema.sql`. In tests each service gets its own container from Quarkus Dev Services, with the same
script.

## MongoDB, kept for later

GitHub does not run these tests. Run by hand on 31 December 2026: pta-tenant passes; pta-shopping too, but for files over
16 MB, more than a MongoDB document holds; pta-booking no longer compiles, its sessions being saved with their events; in
pta-customer, pta-invoicing and pta-training the tests do not start, some of them asking for PostgreSQL directly.

Each service keeps its MongoDB adapters (`Mongo*.java`, `db/changelog.yaml`), out of the default build. The Maven
profile `mongodb` builds them instead of the PostgreSQL ones and runs the tests on MongoDB:

```shell
mvn verify -Pmongodb                                   # tests on MongoDB (Dev Services)
mvn package -Pmongodb                                  # an application on MongoDB (Quarkus profile prod,mongodb)
mvn quarkus:dev -Pmongodb -Dquarkus.profile=dev,mongodb
```

In production its connection string is `QUARKUS_MONGODB_CONNECTION_STRING`. No data is carried from one storage to the
other.

## Build

```shell
mvn install
```

Published to GitHub Packages with a tag `v<version>-pta-storage` (ci-storage), like pta-common.
