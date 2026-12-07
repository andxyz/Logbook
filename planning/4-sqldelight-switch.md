# Switch from Exposed to SQLDelight

## The steps in short

1. Write this plan down first, and tick off each step as it lands.
2. Make each commit one small, working change: code, tests, docs and a clean `mise run lint_only`.
3. Prove that the SQLDelight plugin works with this build before any file moves. Stop if it does not.
4. Turn `V1` to `V9` into `.sqm` files. SQLDelight derives the schema from them, so nothing is declared twice.
5. Keep each statement as it is. If SQLDelight cannot parse one, move it to a Flyway-only file of the same version.
6. Let the build write the `.sql` files that Flyway runs. The app, the tests, the CLI and the image use that output.
7. Prove with a `pg_dump` diff that the old and the new migrations build the same schema.
8. Repair the Flyway checksums of each `dev` database once. The schema and the data do not change.
9. Give each column its Kotlin type in the migration (`AS`), so IDs, enums and times cannot be mixed up.
10. Connect SQLDelight to the Hikari pool that Flyway already uses.
11. Run each query on `Dispatchers.IO`, and never suspend inside a transaction.
12. Hand each repository its database. No code reads a global connection.
13. Move one repository per commit, behind the interface it already has. The routes do not change.
14. Write each query as plain SQL in a `.sq` file next to its feature. The build checks it against the schema.
15. Write column comments in the migration, and fail a test when a column has none.
16. Remove Exposed last, when no code calls it.
17. Update the ADRs, `AGENTS.md` and the task docs in the commit that makes them true.
18. Finish with `mise run test_everything` and the Hurl tests.

## Scope

In this pass:

- SQLDelight 2.4.1 with the PostgreSQL dialect and the JDBC driver on HikariCP
- `V1` to `V9` as `.sqm` files, and Flyway on the generated `.sql` files
- The four repositories (`users`, `logbooks`, `tags`, `txs`) on SQLDelight queries
- The column comment test, and the removal of `app_db_comments`
- The removal of Exposed

Not in this pass:

- New endpoints, new tables or new migrations. The second API pass stays paused
- The r2dbc driver and `generateAsync`. JDBC with a thread pool is the stable choice for a server
- A transaction that covers two repositories. The outbox work adds it when it needs it

## Status

- [x] 0. Add this plan
- [x] 1. Migrations as `.sqm` files, Flyway on the generated `.sql`
- [x] 2. SQLDelight on the Hikari pool
- [x] 3. `UserRepository` on SQLDelight
- [x] 4. `LogbookRepository` on SQLDelight
- [x] 5. `TagRepository` on SQLDelight
- [x] 6. `TxRepository` on SQLDelight
- [x] 7. Column comment test in place of the Exposed comment loop
- [x] 8. Remove Exposed
- [x] 9. Results in this plan
- [x] 10. Flyway runs hand-written `.sql` files again, with `.sqm` files only for SQLDelight

## Result

All nine steps are done. The app has one SQL library, SQLDelight 2.4.1, and Exposed is not in the build.

### Changes from the first draft

- Steps 2 and 3 are one commit. SQLDelight asks for the adapters of a table only after a query uses that table, so
  the driver setup had no caller without the first repository.
- `set_updated_at()` is in the Flyway-only file of `V1`. The parser accepts a plpgsql function only with `:=` and
  with `PLPGSQL` in upper case. That rewrite changes the stored function text, so the function moved unchanged.
- `DEFAULT false` in `V7` is `DEFAULT FALSE`. It is the only statement that changed.
- The other statements on the "to check" list parse as they were: `DEFAULT random_public_id()`, the `~` and
  `jsonb_typeof` checks, `USING gin`, and the quoted `"name"` in `V6`.
- `flywayMigrations` is a small task class in `build.gradle.kts`. It puts a blank line between the generated SQL and
  the Flyway-only file.
- Only the checksums of `V1` to `V5` and `V7` changed. `V6`, `V8` and `V9` kept theirs.
- `inTransaction` came with step 4, where `rename` first needed it.
- The tests expect `SQLException`, not `PSQLException`. It names no driver class.
- `db-migrations.md` still names Exposed twice, as history: it wrote `V6`, and its comment generator is a rejected
  option. No other file in `src`, `gradle`, `docs`, `AGENTS.md` or `README.md` names it.

### Found on the way

- SQLDelight reads `V10__2fa` as version 102. `MigrationFilesTest` checks the names.
- SQLDelight cannot parse `NOT VALID`, `VALIDATE CONSTRAINT`, `DROP INDEX CONCURRENTLY` or `UNIQUE USING INDEX`. The
  zero-downtime rules need all four, so they go in `.flyway.sql` files. `db-sqldelight.md` and
  `99-future-plans.md` say so.
- `INSERT ... ON CONFLICT (...) DO NOTHING RETURNING *` compiles. The idempotency design needs it.
- A migration with only Flyway-only statements works as an empty `.sqm` file with its `.flyway.sql` file.

### Checks that passed

- A database from the `.sql` files of `3d9d963` and one from the new files give the same `pg_dump --schema-only`
  output, 759 lines each.
- `flyway repair` on the database from the old files, then `flyway migrate`: no pending migration.
- `mise run app_db_repair` ran on the Compose Postgres of this worktree. It kept its data.
- `mise run test_unit --rerun`: 58 tests, none skipped. That is 2 more than before, from `MigrationFilesTest`.
- `mise run test_e2e`: the fat jar boots as `test`, 5 tests. The jar has the 9 `.sql` files, both `.sql.conf` files
  and no Exposed class.
- `mise run test_hurl` against `mise run app_dev`: 24 requests in 3 files.
- `build/flyway/db/migration` is the same after each of steps 2 to 8 as after step 1.
- `mise run lint_only` before each commit. `intellij` `lint_files` reports only the raw SQL in the test helper
  `TestDatabase`, which is its purpose.

### Not run here

- `mise run test_everything`. The developer runs it. It adds `test_e2e_all` for the other three environments, the
  skipped-test check, the image build and the image smoke test.

### Known items

- Gradle prints one deprecation warning, for `Configuration.setVisible`. The SQLDelight plugin 2.4.1 and the Kotlin
  plugin both call it. It is a warning until Gradle 10. Whether it was there before the switch was not checked.
- A `dev` database in a different worktree or on a different machine that ran `V1` to `V9` as `.sql` files needs
  `mise run app_db_repair` once. Until then the app stops at boot with a checksum error.
- The SQLDelight changelog lists a fix for a connection leak when a commit or rollback fails, not yet in a
  release (issue 6401). This comes from the research for this plan and was not reproduced here.

### Change after the result: step 10

Steps 1 to 9 made the `.sqm` files the only source, and the build generated the `.sql` files for Flyway. Step 10
turns that round. The sections above describe the first setup, so read this one first.

Why:

- Flyway's checksum was on a generated file. A SQLDelight upgrade that prints SQL in a different way then fails
  the checksum of each applied migration.
- SQLDelight cannot parse `DROP INDEX CONCURRENTLY`, `NOT VALID`, `VALIDATE CONSTRAINT` or `UNIQUE USING INDEX`. Its
  grammar on `master` is the same. Each needed a second, Flyway-only file.

What step 10 did:

- `V1` to `V9` and the two `.sql.conf` files are in `src/main/resources/db/migration` again, the same bytes as in
  `3d9d963`. So the checksums are the first ones again, and no `pg_dump` comparison was needed.
- Six `.sqm` files stay, for `V1` to `V5` and `V7`. Each has only the types or the table columns of its `.sql`
  file, with the `AS` types.
- Gone: the Gradle task `flywayMigrations`, the `.flyway.sql` file, and the mise task `app_db_repair`. The mise
  tasks read the source folder with no Gradle step.
- New in `SchemaTest`: the `.sqm` statements run in a second schema, and each column must equal the Flyway one.
  The test failed when `numeric(19, 4)` was `numeric(18, 4)` in a `.sqm` file, and passes with the real files.
- `MigrationFilesTest` now checks that each `.sqm` file has a `.sql` file with the same name.
- The repositories, the queries and the adapters did not change.

This replaces these earlier points:

- "Known items": no database needs `app_db_repair`. The Compose Postgres of this worktree got one `flyway repair`
  to go back to the first checksums.
- "Found on the way": the statements that SQLDelight cannot parse are now only in `.sql` files, which it does
  not read.

### Next

The second API pass is still paused. `planning/3-api-impl-firstpass.md`, section "Next", has its first choice.

## Layout after the switch

```
src/main/sqldelight/com/andxyz/logbook/
  db/migrations/V1__create_extensions_enums_and_triggers.sqm         SQLDelight reads it, the build writes its .sql
  db/migrations/V1__create_extensions_enums_and_triggers.flyway.sql  Flyway only, the build appends it
  db/migrations/V8__create_logbooks_one_default_per_user.sqm
  db/migrations/V8__create_logbooks_one_default_per_user.sql.conf    the build copies it
  users/Users.sq   logbooks/Logbooks.sq   tags/Tags.sq   txs/Txs.sq
build/flyway/db/migration/V*.sql and *.sql.conf                      what Flyway runs, on the classpath as db/migration
```

## The commits

### 1. Migrations as `.sqm` files

First, checks that need a build (no commit until they pass):

- The plugin `app.cash.sqldelight` 2.4.1 works with Gradle 9.9.2, Kotlin 2.4.21, JDK 25 and the configuration cache.
  If it does not, stop and report. Do not work around it.
- Each statement of `V1` to `V9` parses, or gets one of the three treatments below.
- The output task keeps the file names (`V8__create_logbooks_one_default_per_user.sql`).

Build (`gradle/libs.versions.toml`, `build.gradle.kts`):

- Add the plugin and `postgresql-dialect`. Database `AppDatabase`, package `com.andxyz.logbook.db`,
  `deriveSchemaFromMigrations = true`, `verifyMigrations = true`, `migrationOutputFileFormat = ".sql"`.
- A `flywayMigrations` task builds `build/flyway/db/migration`: each generated `.sql`, plus its `.flyway.sql` file
  at the end when one exists, plus each `.sql.conf`. That folder is a resource folder of `main`.
- So `classpath:db/migration` in `migrate()` stays as it is. The fat jar and the image need no change.

Migrations (`git mv` each `.sql` to `src/main/sqldelight/com/andxyz/logbook/db/migrations/` as `.sqm`):

- Treatment of a statement, in this order of preference:
  1. Keep it unchanged.
  2. Rewrite it to a form that parses and builds the same schema (for example `logbooks.name` for `logbooks."name"`).
  3. Move it unchanged to `V<n>__<name>.flyway.sql`. SQLDelight never reads that file.
- Known for treatment 3, all in `V1`: `random_public_id()`, 2 `COMMENT ON TYPE`, 2 `COMMENT ON FUNCTION`.
- To check: the plpgsql `set_updated_at()`, `DEFAULT random_public_id()`, the `~` and `jsonb_typeof` checks in `V4`,
  `USING gin`, and the quoted `"name"` in `V6`.
- Add the `AS` types here, so no later commit edits a migration. The rule: a column gets `AS` when its domain type
  is not SQLDelight's default type.
  - `public_id` as `PublicId`, `provided_by` as `TxProvidedBy`, `entry_type` as `TxEntryType`
  - `payload` as `JsonObject`, each `timestamptz` column as `Instant`
- The `.sql.conf` files of `V8` and `V9` move with their migration, unchanged.

Proof that the schema is the same (once, the result goes in the commit body):

- Make two empty databases in the Compose Postgres. Run the Flyway CLI on one with the `.sql` files of `3d9d963`
  (`git archive` into the scratchpad) and on the other with `build/flyway/db/migration`.
- `pg_dump --schema-only` on both. The diff must be empty. Then drop both databases.

Tasks, tests and docs:

- `mise.toml`: `app_db_migrate` and `docs_erd` run `./gradlew flywayMigrations` first and use
  `FLYWAY_LOCATIONS=filesystem:build/flyway/db/migration`. `app_db_comments` keeps working until step 7.
- New `app_db_repair`: runs `flyway repair` on the Compose Postgres. A `dev` database that ran the old files needs it
  once, because the checksums of `V1` to `V9` change. Without it the app stops at boot with a checksum error.
- New `MigrationFilesTest`: each `.sqm` name matches `^V\d+__[a-z][a-z0-9_]*\.sqm$` (SQLDelight reads `V1__2fa` as
  version 12), and each `.flyway.sql` and `.sql.conf` has a `.sqm` with the same name.
- `writeCommentMigration` and `MIGRATIONS_DIR` point at the new folder until step 7 removes them.
- Docs: `db-migrations.md` (folder, format, the three treatments), `db-zero-downtime.md` (`.sql.conf` next to the
  `.sqm`), `AGENTS.md` (the folder in the Postgres rules), a new ADR `docs/arch-decision-record/db-sqldelight.md`.
- Exposed still runs every query in this commit. `SchemaTest` and `LogbookApiTest` must pass unchanged.

### 2. SQLDelight on the Hikari pool

- Add `app.cash.sqldelight:jdbc-driver`.
- `db/Adapters.kt`: the `ColumnAdapter`s (`PublicId`, `Instant`, `JsonObject`, and one for an enum whose Postgres
  values are the lowercase names) and `appDatabase(dataSource)`, which calls `dataSource.asJdbcDriver()`.
- `db/Transactions.kt`: two helpers on `AppDatabase`. One runs a block on `Dispatchers.IO`. The other also wraps it
  in `transactionWithResult`. The block is not `suspend`, so a transaction cannot leave its thread.
- `plugins/Database.kt`: `configureDatabase` returns the `AppDatabase`. Hikari keeps `autoCommit = true`, which the
  driver needs. `Application.module` passes it on: `configureRouting(..., Repositories(database))`.
- `db/Constraints.kt`: `retryOnUniqueViolation` catches `SQLException`. The driver does not wrap exceptions, and
  `ExposedSQLException` is a `SQLException`, so both libraries work during steps 3 to 6.
- Tests: `migratedDatabase()` returns a `TestDatabase` with the pool, the `AppDatabase`, and `execute(sql)` and
  `query(sql)` on plain JDBC. `apiTestModule` takes the database. Until step 8 it also connects Exposed.
- If SQLDelight writes no `AppDatabase` without a `.sq` file, steps 2 and 3 become one commit.

### 3 to 6. One repository per commit

The same pattern each time:

- A `.sq` file in the feature's folder, with one labelled statement per query.
- `Exposed<X>Repository` becomes `SqlDelight<X>Repository(db: AppDatabase)`. The interface does not change.
- One `toX()` function maps the generated row to the domain model by name. `User`, `Logbook`, `Tag` and `Tx` stay.
- `Repositories` and the tests construct the new class. The Exposed table object stays until step 8.

Per repository:

- **Users** (`users/Users.sq`): `insert ... RETURNING *`, `selectById`, `selectByGoogleSubject`.
- **Logbooks** (`logbooks/Logbooks.sq`):
  - `insert` keeps `is_default = NOT EXISTS (SELECT ... WHERE user_id = :user_id AND is_default)`, inside
    `retryOnUniqueViolation`. Exposed ran a failed block up to 3 times. SQLDelight does not, so the one explicit
    retry is the only retry. The test with 8 creates at the same moment must still pass.
  - `rename` is the guarded `UPDATE ... AND name <> :name`, then the select, in one transaction.
  - SQLDelight has no dynamic SQL. The list becomes three queries: first page, after a cursor
    (`(created_at, id) < (:created_at, :id)`), before a cursor (`>`, ascending, and Kotlin reverses the page).
    If the row comparison does not compile, use `created_at < :at OR (created_at = :at AND id < :id)`.
- **Tags** (`tags/Tags.sq`): `insert`, `tag` with `ON CONFLICT (logbook_id, tag_id) DO NOTHING`, `untag` (the row
  count gives the `Boolean`), `selectForLogbook` with the join.
- **Txs** (`txs/Txs.sq`): `insert`, `selectByPublicId`, `selectForLogbook`. The adapters bind the enums and the
  `jsonb`. `total_amount` is `BigDecimal` and `currency_code` is `String` with no adapter.

### 7. Column comment test

- `SchemaTest`: each column of each table in `public`, except `flyway_schema_history`, has a `col_description`.
  The failure message says to add `COMMENT ON COLUMN` to the migration that adds the column.
- Remove `columnCommentStatements`, `writeCommentMigration`, `main()`, `AppTables` and `MIGRATIONS_DIR` from
  `db/Migrations.kt`, the Gradle task `generateCommentMigration`, and the mise task `app_db_comments`.
- Docs: the comment section of `db-migrations.md`, `docs/why-mise-tasks.md`, `README.md`.

### 8. Remove Exposed

- Tests: `SchemaTest` and `LogbookApiTest` use `TestDatabase.execute` and `query` in place of the Exposed DSL, and
  `assertFailsWith<PSQLException>`. No test sets `TransactionManager.defaultDatabase`.
- Delete the table objects (`Users`, `Logbooks`, `Txs`, `Tags`, `LogbooksTags`), `db/Columns.kt`, `Database.connect`
  and the five Exposed entries in `gradle/libs.versions.toml` and `build.gradle.kts`.
- Docs: `db-money.md`, and the lines in `planning/99-future-plans.md` and `planning/idempotency-keys.md` that tell
  later work to set Exposed's `maxAttempts` or to run `app_db_comments`.
- Check: a search for `exposed` in `src`, `gradle`, `build.gradle.kts`, `mise.toml`, `docs`, `AGENTS.md` and
  `README.md` finds nothing.

## Code to reuse

- `isUniqueViolation` and `retryOnUniqueViolation` in `db/Constraints.kt`
- `PublicId`, `IdPrefix`, `Page` and `PageCursor` in `db/`. They have no Exposed imports
- `migrate()` in `db/Migrations.kt`, with its lock setting and its classpath location
- `testPostgres()` in the test fixtures, and `apiTestModule`, `cookieClient` and `devLogin` in `ApiTestModule.kt`
- The domain models and the repository interfaces, unchanged
- `FlywayVersionTest` as the pattern for `MigrationFilesTest`

## Checks for each commit

- `mise run lint_only`
- `mise run test_unit`
- `intellij` `lint_files` on the changed Kotlin files
- After step 1: the `pg_dump` diff is empty, and `mise run app_db_repair` then `mise run app_db_migrate` report a
  valid database with nothing pending
- After each of steps 2 to 8: `build/flyway/db/migration` is the same as the copy saved after step 1 (`diff -r`),
  so no checksum changes again
- After step 8: `mise run test_everything` (the developer runs it), then `mise run test_hurl` against
  `mise run app_dev`. The image smoke step proves that the fat jar carries the generated migrations
