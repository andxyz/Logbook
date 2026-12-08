# SQL with SQLDelight

- Status: accepted
- Date: 2026-12-06

## Context

Management decided that the app uses SQLDelight for its SQL. SQLDelight reads SQL files at build time and writes
type-safe Kotlin for them. It must know the schema to check a query.

SQLDelight is designed so that its `.sqm` migration files are the source of truth for the schema. In that design a
developer writes each migration one time, as a `.sqm` file. SQLDelight derives the schema from those files, and
Flyway runs the SQL that SQLDelight generates from them.

That design does not fit this app. The zero-downtime rules (`db-zero-downtime.md`) need `DROP INDEX CONCURRENTLY`,
`NOT VALID`, `VALIDATE CONSTRAINT` and `UNIQUE USING INDEX`. SQLDelight 2.4.1 cannot parse these statements, so a
`.sqm` file cannot hold such a migration.

## Decision

Flyway is the source of truth. It runs hand-written `.sql` files (`db-migrations.md`).

The `.sqm` files are a mirror of those files, for SQLDelight only. They repeat the types and the columns, and they
do not change a database. SQLDelight 2 with the PostgreSQL dialect derives its schema from them, as if they were
the source of truth.

We accept the mirror because we want what SQLDelight gives the queries: plain SQL that the build checks against the
schema, and generated Kotlin types for each row and parameter.

### Two files for a change to a table

- The Flyway migration is `V<n>__<name>.sql` in `src/main/resources/db/migration`. It is plain Postgres SQL, and it is
  the only file that changes a database.
- A migration that creates a type, or creates or changes a table, also has `V<n>__<name>.sqm` with the same name in
  `src/main/sqldelight/com/andxyz/logbook/db/migrations`. It has the `CREATE TYPE`, `CREATE TABLE` and
  `ALTER TABLE` statements of the `.sql` file, with the Kotlin types below.
- A migration that changes no type and no column has no `.sqm` file. Indexes, triggers, functions, comments and
  extensions are only in the `.sql` file.
- `deriveSchemaFromMigrations` makes SQLDelight apply the `.sqm` files in version order. `verifyMigrations` fails the
  build when one does not parse.

### The two files must agree

- `SchemaTest` runs the `.sqm` statements in a second schema of the migrated test database. It fails when a column
  differs from the Flyway schema in name, order, type, nullability, default or identity.
- `MigrationFilesTest` fails when a `.sqm` file has no `.sql` file with the same name.
- The `.sqm` name must have a letter right after `V<n>__`. SQLDelight reads `V10__2fa` as version 102.

### What the `.sqm` grammar cannot parse

The PostgreSQL grammar of SQLDelight covers less than Postgres does. This matters only for the `.sqm` files:

- SQLDelight 2.4.1 matches some keywords as exact text. `DEFAULT false` and `LANGUAGE plpgsql` do not parse, and
  `DEFAULT FALSE` does. Write keywords in upper case in a `.sqm` file.
- If a column constraint does not parse, leave it out of the `.sqm` file. SQLDelight needs the column name, the type,
  `NOT NULL` and whether a default exists.
- Statements that it cannot parse at all, such as `DROP INDEX CONCURRENTLY`, `NOT VALID` and `CREATE FUNCTION` in
  SQL, change no column. So they are never in a `.sqm` file.

### Kotlin types for columns

A column gets `AS <KotlinType>` in its `.sqm` file when its domain type is not the default type of SQLDelight:

| Column                     | Kotlin type                       |
|----------------------------|-----------------------------------|
| `public_id`                | `PublicId`                        |
| An enum column             | Its Kotlin enum (`TxProvidedBy`)  |
| `txs.payload`              | `JsonObject`                      |
| Each `timestamptz` column  | `Instant`                         |

The `import` lines for these types are at the top of the `.sqm` file.

### Queries

- Each slice has one `.sq` file in its own package, for example
  `src/main/sqldelight/com/andxyz/logbook/slices/users/Users.sq`. SQLDelight writes `UsersQueries` into the Kotlin
  package of the repository.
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

- The `.sqm` files as the only source, with the Flyway `.sql` files generated by the build. This is the setup in the
  SQLDelight docs, and the app had it for a short time. Flyway's checksum was then on a generated file, so a
  SQLDelight upgrade that prints SQL in a different way fails the checksum of each applied migration. A statement
  that SQLDelight cannot parse also needed a second, Flyway-only file and a custom Gradle task.
- Each table declared in a `.sq` file. A `.sqm` file per migration can be compared with its `.sql` file in review.
- The r2dbc driver with `generateAsync`. Flyway and Hikari use JDBC already, and the JDBC driver is the one that the
  SQLDelight docs show for a JVM server.

## Consequences

- We use SQLDelight against its design. The `.sqm` files are not the source of truth, and we must keep them equal to
  the Flyway files by hand.
- A change to a table is written twice. `SchemaTest` finds a difference, but only after the developer runs the tests.
- The build does not check the Flyway `.sql` files. The tests do, because they run each migration on Postgres.
- Flyway's checksum is on a file that a developer wrote. A SQLDelight upgrade cannot change it.
- The cause is the zero-downtime rules together with the limits of the SQLDelight grammar. Look at this decision
  again when SQLDelight can parse the four statements in the context. The checksum on a generated file, in
  "Rejected", is then the question that stays.

## Sources

- SQLDelight, migrations for PostgreSQL on the JVM: <https://sqldelight.github.io/sqldelight/latest/jvm_postgresql/migrations/>
- SQLDelight, column types for PostgreSQL: <https://sqldelight.github.io/sqldelight/latest/jvm_postgresql/types/>
