# 0007 PostgreSQL, each aggregate a JSONB document

**Status:** Accepted, 2026-12-08. Amends [0001](0001-shared-services-tenant-per-record.md) (one database per service).
Since then the services share one database in development too ([README](../../README.md#run-locally)).

## Context

Each service kept its data in a MongoDB database of its own, one document per aggregate. Running six MongoDB databases
in production, with their backups and encryption at rest, costs more than the platform needs; PostgreSQL is what
hosting offers everywhere, and does transactions and constraints where a service needs them (one host per business's
portal, an anamnesis and the mark of the previous one). The aggregates themselves stay documents: their state is read
and written whole.

## Decision

- Every service stores its aggregates in **PostgreSQL**: a table per aggregate type, a row per aggregate (`id`,
  `tenant_id`, `version`, `updated_at`) and its state as a **JSONB** document (PostgreSQL's binary JSON). Files (logos,
  banners, exercise pictures) are `bytea` rows. The shared code is the library **pta-storage**.
- **One database, a schema and a user per service** (`booking`, `customer`, `invoicing`, `shopping`, `tenant`,
  `training`): a service only owns its schema. Tables and indexes are Liquibase changesets in each service
  (`db/postgresql/changelog.yaml`), applied at start.
- Every statement names the business, as before (0001); the queries across businesses are named so in pta-storage.
  Where a service locked optimistically with a version (orders, sessions), the row's version does it.
- The **MongoDB adapters are kept** (`Mongo*.java`, out of the default build): the Maven profile `mongodb` builds and
  tests a service on MongoDB. The seeds go through the repositories, so that both storages get the same data.
- Nothing is carried from MongoDB: the databases start empty (seeds in dev and test).

## Consequences

- Production needs one PostgreSQL database and, per service, a schema and a user (pta-storage/README.md);
  `PTA_<MODULE>_MONGODB_URL` gives way to `PTA_POSTGRESQL_*` and `PTA_<MODULE>_DB_USER` / `_PASSWORD`.
- In development and tests each service still starts a database container of its own (Dev Services cannot share one
  between applications): a schema per container.
- A document's fields are a contract with the data already stored: renaming one is a migration (a Liquibase changeset
  rewriting the JSONB).
- 0006's encryption at rest applies to the PostgreSQL database (the anamneses are in `training.anamnesis`).
