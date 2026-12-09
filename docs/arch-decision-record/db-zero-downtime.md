# Zero-downtime database migrations

- Status: accepted
- Date: 2026-12-03

## Context

The app must keep serving requests while we deploy. During a deploy, old and new app instances run at the same time
against one database. A rollback puts the old code back on a schema that a migration already changed. So a schema
change and the code that uses it often cannot ship in one deploy.

## Decision

`staging` and `prod` use zero-downtime migrations. `dev` follows the same rules, because developers write and test
migrations there. Only `test` may load a SQL dump in place of running the migrations.

| Env       | Schema comes from        | Zero-downtime rules |
|-----------|--------------------------|---------------------|
| `prod`    | Flyway migrations        | Required            |
| `staging` | Flyway migrations        | Required            |
| `dev`     | Flyway migrations        | Required            |
| `test`    | Flyway or a SQL dump     | Not required        |

A `test` dump must come from the migrations (`flyway migrate`, then `pg_dump --schema-only`). Nobody edits it by hand.

## Rules

### Every release works with the schema before and after its migrations

- Release N runs on schema N-1 (during the rollout) and on schema N.
- A rollback to release N-1 runs on schema N. So a migration only adds things the old code can ignore.
- PayPal's rule is the same: live code and schemas must be forward compatible with the next code and schema.

### Split breaking changes into expand and contract steps

A change that the old code cannot handle (rename, type change, drop, new `NOT NULL`) ships over several deploys:

1. **Expand.** Add the new column or table. Make it nullable or give it a default. The old code ignores it.
2. **Write both.** Deploy code that writes the old and the new column, and still reads the old one.
3. **Backfill.** Copy old rows to the new column in small batches, outside the migration.
4. **Read new.** Deploy code that reads the new column.
5. **Contract.** In a later release, after no running code uses the old column, drop it.

Each step is its own deploy. A rename is never one `ALTER TABLE ... RENAME`.

### Two-phase deploys for new data formats

This follows the AWS Builders' Library on rollback safety:

1. **Prepare.** Deploy code that can read the new format but still writes the old format. Verify that every instance
   runs it.
2. **Activate.** Deploy code that writes the new format.

If an instance missed the prepare phase, it cannot read the new data. A rollback from activate to prepare stays safe,
because prepare can read both formats. This applies to `txs.payload` trait formats as well as to columns.

### Roll forward, never down

- Flyway migrations have no undo scripts. To reverse a change, write a new migration. PayPal does the same.
- A rollback changes the code only. The schema stays expanded until a later contract step.
- After a migration runs in `staging` or `prod`, nobody edits or deletes it. Flyway's checksum check enforces this.

### Keep Postgres locks short

- Set `lock_timeout` (for example `SET lock_timeout = '5s'`) at the top of a migration that changes a busy table. A
  migration that cannot get its lock fails fast and does not queue every query behind it.
- Create indexes with `CREATE INDEX CONCURRENTLY`. It cannot run in a transaction, so put it in its own migration with
  `executeInTransaction=false` in a `.sql.conf` file next to it.
- Flyway must run with `flyway.postgresql.transactional.lock=false`. Flyway holds its lock in a transaction, and
  `CREATE INDEX CONCURRENTLY` waits for every open transaction to end. With the lock on, the migration never ends.
  `migrate()` in `Migrations.kt` and the mise tasks that run `flyway` set it.
- Add a foreign key or `CHECK` as `NOT VALID`, then `VALIDATE CONSTRAINT` in a later migration.
- Add `NOT NULL` in steps: a `CHECK (col IS NOT NULL) NOT VALID`, then validate it, then `SET NOT NULL`.
- Backfill large tables in batches from a job, not in one `UPDATE` inside a migration.
- Square built Shift on `pt-online-schema-change` for the same reason: long table locks on MySQL. Postgres needs the
  steps above instead.

## Consequences

- Developers keep their `dev` data across migrations. A migration that only works on an empty database fails in `dev`
  first. `docker compose down -v` is for a broken local database, not part of the normal workflow.
- The schema reset in `LB-3` (`V1` to `V6` replaced the `entries` migrations) is allowed only because nothing ran in
  `staging` or `prod` yet. The same is true for the second reset: the column comments moved from
  `V6__update_column_comments.sql` into `V2` to `V5`, and `V7` to `V9` became `V6` to `V8`. Each `dev` database needs
  `docker compose down -v` one time after it.
- Code review checks each migration against these rules.
- The app runs Flyway at boot today (`configureDatabase`). These rules make that safe during a rolling deploy, because
  new instances only expand the schema. Whether `staging` and `prod` move Flyway to a separate deploy step is a later
  decision.

## Sources

- AWS Builders' Library, "Ensuring rollback safety during deployments":
  <https://aws.amazon.com/builders-library/ensuring-rollback-safety-during-deployments>
- PayPal Technology Blog, "PostgreSQL at Scale: Database Schema Changes Without Downtime":
  <https://medium.com/paypal-tech/postgresql-at-scale-database-schema-changes-without-downtime-20d3749ed680>
- Square, "Shift: Safe and Easy Database Migrations": <https://developer.squareup.com/blog/shift-safe-and-easy-database-migrations/>
- Martin Fowler, "Parallel Change" (expand and contract): <https://martinfowler.com/bliki/ParallelChange.html>
