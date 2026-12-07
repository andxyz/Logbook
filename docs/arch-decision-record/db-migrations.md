# Database migrations with Flyway

- Status: accepted
- Date: 2026-12-03

## Question

What is the difference between `migrateDb` and Flyway? We want Flyway.

## Answer

Flyway is the migration tool. `migrateDb` was a Gradle task that ran the Flyway library and then synced the column
comments. So it used Flyway, but it hid Flyway behind a Gradle task, and `mise run docs_erd` did not call Flyway directly.

## Decision

Flyway owns every schema change.

- The migrations are versioned `.sqm` files in `src/main/sqldelight/com/andxyz/logbook/db/migrations`. The build
  writes the `.sql` file that Flyway runs for each one (`db-sqldelight.md`). Flyway records each one in
  `flyway_schema_history`.
- The app runs the Flyway library at boot (`migrate()` in `db/Migrations.kt`, called from `configureDatabase`).
- Developers and tools run the Flyway CLI. `mise run docs_erd` runs `flyway migrate`. `mise run app_db_repair` runs
  `flyway repair`.
- The Flyway CLI in `mise.toml` and the Flyway library in `gradle/libs.versions.toml` use the same version (13.13.0).
  Change both together.

## Column comments are written in the migration

- A migration that adds a column also has its `COMMENT ON COLUMN`. `V7__add_logbooks_is_default.sqm` is an example.
- `SchemaTest` fails when a column of a table has no comment. `mise run docs_erd` shows the comments in the ERD docs.
- `V6__update_column_comments.sqm` has the comments of the first five tables. A generator wrote it from the Exposed
  tables, before the app moved to SQLDelight (`db-sqldelight.md`).
- `FlywayVersionTest` fails when the Flyway versions in `mise.toml` and `gradle/libs.versions.toml` differ.

## Rejected

- `migrateDb`, a Gradle task that ran the Flyway library and then synced comments. It hid Flyway from developers and
  tools, and only offered `migrate`. The Flyway CLI offers every command (`info`, `validate`, `repair`).
- Syncing comments at app boot. It changed the schema outside Flyway, so `flyway_schema_history` did not show it.
- Comments generated from Kotlin (`mise run app_db_comments`). The generator read the Exposed table definitions, and
  SQLDelight has no place for a column comment outside the SQL.
