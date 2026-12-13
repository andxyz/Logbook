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

- The migrations are versioned SQL files in `src/main/resources/db/migration`. Flyway records each one in
  `flyway_schema_history`.
- A migration that creates or changes a type or a table also needs an edit to `V1__sqldelight_final_schema.sqm` for
  SQLDelight (`db-sqldelight.md`).
- Seed data that every environment needs goes in a repeatable migration, for example `R__seed_global_tags.sql`.
  Flyway runs it after the versioned migrations, and again when its checksum changes, so the list can grow. It must
  be safe to run again (`ON CONFLICT DO NOTHING`). A row that leaves the list stays in the database. A versioned
  migration removes or renames it.
- Demo data is not a migration, because only `dev` needs it. The app adds it at boot, after the migrations, when
  `database.demo_seed_enabled` is on (`docs/demo-users.md`).
- The app runs the Flyway library at boot (`migrate()` in `db/Migrations.kt`, called from `configureDatabase`).
- Developers and tools run the Flyway CLI. `mise run docs_erd` runs `flyway migrate`.
- The Flyway CLI in `mise.toml` and the Flyway library in `gradle/libs.versions.toml` use the same version (13.13.0).
  Change both together.

## Column comments come from the Exposed tables

- The text of each column comment is a `.comment()` call on the Exposed table of its slice, for example `Logbooks` in
  `slices/logbooks/Logbook.kt`. The comment is next to the code that uses the column.
- The `COMMENT ON COLUMN` statements are in the migration that adds the column: in `V3__create_logbooks.sql` for
  `logbooks.name` and in `V6__add_logbooks_is_default.sql` for `logbooks.is_default`.
- `mise run app_db_comments` writes them there. It adds a missing statement, or replaces the statement of a comment
  that changed. Then it updates `db/test_schema.sql` and the Compose Postgres (`flyway repair`, then the statements).
- `SchemaCommentsTest` fails when a migration and a `.comment()` differ, or when an Exposed table does not list each
  column of the database. `SchemaTest` fails when a column has no comment. `mise run docs_erd` shows the comments in
  the ERD docs.
- After a migration runs in `staging` or `prod`, its checksum must not change (`db-zero-downtime.md`). A comment
  change on such a column then goes in a new migration, written by hand.
- `FlywayVersionTest` fails when the Flyway versions in `mise.toml` and `gradle/libs.versions.toml` differ.

## Rejected

- `migrateDb`, a Gradle task that ran the Flyway library and then synced comments. It hid Flyway from developers and
  tools, and only offered `migrate`. The Flyway CLI offers every command (`info`, `validate`, `repair`).
- Syncing comments at app boot. It changed the schema outside Flyway, so `flyway_schema_history` did not show it.
- Comments written by hand in each migration. The text was then far from the Kotlin code that uses the column.
- A generator that wrote each comment change as a new `V<n>__update_column_comments.sql`. The comments of a table
  were then in many files, away from the migration that adds the column.
