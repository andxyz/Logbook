# SQL with SQLDelight

- Status: accepted
- Date: 2026-12-06

## Context

Management decided that the app uses SQLDelight for its SQL. SQLDelight reads SQL files at build time and writes
type-safe Kotlin for them. It must know the schema to check a query. Flyway owns every schema change
(`db-migrations.md`). So both tools must work from the same migration files.

## Decision

SQLDelight 2 with the PostgreSQL dialect derives the schema from the migrations. Flyway runs SQL that the build writes
from the same files.

### One set of migration files

- A migration is a file `V<n>__<name>.sqm` in `src/main/sqldelight/com/andxyz/logbook/db/migrations`.
- `deriveSchemaFromMigrations` makes SQLDelight apply the `.sqm` files in version order. No table is declared a second
  time for SQLDelight.
- `verifyMigrations` fails the build when a migration does not parse, or when it names a table or column that does
  not exist.
- The Gradle task `flywayMigrations` writes one `.sql` file for each `.sqm` file to `build/flyway/db/migration`. That
  folder is on the classpath as `db/migration`. So the app, the tests, the fat jar and the image run the same files.
- The mise tasks that call the Flyway CLI run `flywayMigrations` first.
- The name must have a letter right after `V<n>__`. SQLDelight reads `V10__2fa` as version 102.

### Statements that SQLDelight cannot parse

The PostgreSQL grammar of SQLDelight covers less than Postgres does. For each statement, use the first treatment
that works:

1. Write the statement as usual.
2. Write it in a form that parses and gives the same schema. For example, `DEFAULT false` does not parse and
   `DEFAULT FALSE` does.
3. Put it in `V<n>__<name>.flyway.sql`, next to the `.sqm` file. SQLDelight does not read that file.
   `flywayMigrations` adds it to the end of the generated `.sql` file, so it runs in the same Flyway version.

These statements need treatment 3 in SQLDelight 2.4.1:

- `CREATE FUNCTION` in SQL
- `CREATE FUNCTION` in plpgsql that assigns with `=` or names the language in lower case. `set_updated_at()` does both
- `COMMENT ON TYPE` and `COMMENT ON FUNCTION`
- `ADD CONSTRAINT ... NOT VALID` and `VALIDATE CONSTRAINT`
- `ADD CONSTRAINT ... UNIQUE USING INDEX`
- `DROP INDEX CONCURRENTLY`

SQLDelight does not see a statement in a `.flyway.sql` file. So a statement that adds, removes or changes a column
must be in the `.sqm` file. If not, the queries compile against the wrong schema.

A migration that has only such statements is an empty `.sqm` file with its `.flyway.sql` file.

### Flyway script configuration

A migration with `CREATE INDEX CONCURRENTLY` needs `executeInTransaction=false` (`db-zero-downtime.md`). The file
is `V<n>__<name>.sql.conf`, next to the `.sqm` file. `flywayMigrations` copies it.

`MigrationFilesTest` fails when a `.flyway.sql` or `.sql.conf` file has no `.sqm` file with the same name, because the
build does not use such a file.

### Kotlin types for columns

A column gets `AS <KotlinType>` in its migration when its domain type is not the default type of SQLDelight:

| Column                     | Kotlin type                       |
|----------------------------|-----------------------------------|
| `public_id`                | `PublicId`                        |
| An enum column             | Its Kotlin enum (`TxProvidedBy`)  |
| `txs.payload`              | `JsonObject`                      |
| Each `timestamptz` column  | `Instant`                         |

The `import` lines for these types are at the top of the `.sqm` file. The generated `.sql` file has no `import` and no
`AS` type, so Flyway runs plain Postgres SQL.

### Queries

- Each feature has one `.sq` file in its own package, for example
  `src/main/sqldelight/com/andxyz/logbook/users/Users.sq`. SQLDelight writes `UsersQueries` into the Kotlin package of
  the repository.
- Each statement has a label, and the label is the name of the generated function (`selectByGoogleSubject`).
- The generated row class has the column names (`public_url_slug`). One `toUser()` function in the repository maps
  it to the domain model by name, so the row class does not leave the repository.
- SQLDelight has no dynamic SQL. A query with an optional part is one statement for each form. The logbook list has
  three: the first page, the page after a cursor and the page before a cursor.

### The driver and transactions

- `appDatabase(dataSource)` in `db/Adapters.kt` builds the `AppDatabase` on the Hikari pool that Flyway also uses.
  Each repository gets the `AppDatabase` in its constructor.
- For a statement outside a transaction, the JDBC driver takes a connection from the pool and gives it back. In a
  transaction it keeps one connection for the current thread.
- The pool must keep `autoCommit = true`, which is the Hikari default. The driver does not start a transaction on a
  connection that has it off.
- JDBC blocks its thread. `io` and `inTransaction` in `db/Transactions.kt` run a block on `Dispatchers.IO`. The block
  is not a `suspend` function, so a transaction cannot move to a different thread.
- SQLDelight does not run a failed transaction again. A retry is explicit, as in `retryOnUniqueViolation`.
- The driver does not wrap exceptions. A unique violation is a `PSQLException` with the SQL state `23505`.

## Rejected

- Flyway `.sql` files, with each table declared again in a SQLDelight `.sq` file. Each schema change is then written
  twice, and the build does not check the migrations.
- `V1` to `V9` left as `.sql`, with one hand-written schema file for SQLDelight. It also declares five tables twice.
- Flyway on the output folder of SQLDelight, as the SQLDelight docs show. SQLDelight empties that folder on each run
  and writes no `.sql.conf` file, so `flywayMigrations` builds a second folder from it.
- The r2dbc driver with `generateAsync`. Flyway and Hikari use JDBC already, and the JDBC driver is the one that the
  SQLDelight docs show for a JVM server.

## Consequences

- Flyway's checksum is on the generated `.sql` file. An edit to an applied `.sqm` or `.flyway.sql` file fails the
  check, as before.
- The move from `.sql` to `.sqm` changed the checksums of `V1` to `V5` and `V7` once. The schema is the same: a
  `pg_dump` of a database from the old files equals one from the new files. A `dev` database that ran the old files
  needs `mise run app_db_repair` once.
- A new Postgres feature can need treatment 3 until SQLDelight supports it.

## Sources

- SQLDelight, migrations for PostgreSQL on the JVM: <https://sqldelight.github.io/sqldelight/latest/jvm_postgresql/migrations/>
- SQLDelight, column types for PostgreSQL: <https://sqldelight.github.io/sqldelight/latest/jvm_postgresql/types/>
- Flyway, script configuration files: <https://documentation.red-gate.com/fd/reference/script-configuration>
