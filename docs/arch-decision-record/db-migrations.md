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

## Column comments come from Kotlin, through Flyway

- Column comments live in the Exposed tables (`.comment("...")` in the `<Entity>.kt` files).
- `mise run app_db_comments` runs `flyway migrate`, then the Gradle `generateCommentMigration` task, then `flyway migrate`
  again. The Gradle task asks Exposed's `MigrationUtils` for the schema diff and writes only its `COMMENT ON COLUMN`
  statements as the next `V<n>__update_column_comments.sqm`.
- So Flyway applies the comments like any other migration. The app does not change the schema outside Flyway.
- `SchemaTest` fails when a `.comment()` changed and the migration is missing.
- `FlywayVersionTest` fails when the Flyway versions in `mise.toml` and `gradle/libs.versions.toml` differ.

## Rejected

- `migrateDb`, a Gradle task that ran the Flyway library and then synced comments. It hid Flyway from developers and
  tools, and only offered `migrate`. The Flyway CLI offers every command (`info`, `validate`, `repair`).
- Syncing comments at app boot. It changed the schema outside Flyway, so `flyway_schema_history` did not show it.
