# Database migrations with Flyway

- Status: accepted
- Date: 2026-12-03

## Question

What is the difference between `migrateDb` and Flyway? We want Flyway.

## Answer

Flyway is the migration tool. `migrateDb` was a Gradle task that ran the Flyway library and then synced the column
comments. So it used Flyway, but it hid Flyway behind a Gradle task, and `mise run db-docs` did not call Flyway directly.

## Decision

Flyway owns every schema change.

- The migrations are versioned SQL files in `src/main/resources/db/migration`. Flyway records each one in
  `flyway_schema_history`.
- The app runs the Flyway library at boot (`migrate()` in `db/Migrations.kt`, called from `configureDatabase`).
- Developers and tools run the Flyway CLI. `mise run db-docs` runs `flyway migrate`.
- The Flyway CLI in `mise.toml` and the Flyway library in `gradle/libs.versions.toml` use the same version (13.13.0).
  Change both together.

## Column comments are not in Flyway

- Column comments live in the Exposed tables (`.comment("...")` in the `<Entity>.kt` files).
- The Flyway CLI cannot read Kotlin, so a Kotlin step applies them after Flyway runs: `syncColumnComments()` at app boot,
  and the Gradle `syncDbComments` task in `mise run db-docs`.
- That step runs only `COMMENT ON COLUMN` statements. It never changes tables, columns, constraints or indexes.

## Rejected

- `migrateDb` as the way to migrate for developers and tools. It replaced the Flyway CLI that we want to use directly.
