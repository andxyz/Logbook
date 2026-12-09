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

One `.sqm` file, `V1__sqldelight_final_schema.sqm`, is a mirror of the final schema that the Flyway migrations produce.
It is for SQLDelight only, and it does not change a database. It has the types and the columns of the final schema, not
the steps that Flyway took to get there. SQLDelight 2 with the PostgreSQL dialect derives its schema from it, as if
it were the source of truth.

We accept the mirror because we want what SQLDelight gives the queries: plain SQL that the build checks against the
schema, and generated Kotlin types for each row and parameter.

The mirror must agree with the final Flyway schema because the prod database has that schema. Then all the SQL that
we write is checked against the same tables, columns and types as the prod database. `db/prod_schema.sql` shows
when the prod database is different from the migrations.

All the queries of the app are plain SQL in `.sq` files. This rule is strict, and we want it to be strict. When a
query causes a problem on the prod database, a developer can find the statement as it was written and run it with
`EXPLAIN`. A search of the `.sq` files finds each query that can use a table or a column. An ORM builds its SQL in
the code at run time. The SQL is then hidden, and it is difficult to find all the places that can send a query.

Exposed is in the app only for the column comments (`db-migrations.md`). Each slice has an Exposed table object with
a `.comment()` for each column. No code runs a query through Exposed.

### Three files keep the schema

Developers and AI agents keep these three in step. A change to one is a reason to change the other two:

| File                                    | What it holds                               | Who reads it                         |
|-----------------------------------------|---------------------------------------------|--------------------------------------|
| The Flyway migrations                   | The schema changes, with `COMMENT ON COLUMN` | Flyway, on each database             |
| `V1__sqldelight_final_schema.sqm`       | The final types and columns                 | SQLDelight, to check the `.sq` files |
| The Exposed table in each slice         | The text of each column comment             | `mise run app_db_comments`           |

- Edit `V1__sqldelight_final_schema.sqm` and the Exposed tables at any time.
- `mise run app_db_comments` may change a Flyway migration to add or replace a `COMMENT ON COLUMN`.
- Nothing has run in `staging` or `prod` yet, so a migration can still change. After the first prod run, a
  migration that ran there must not change (`db-zero-downtime.md`).

### A change to a table

- Add a Flyway migration `V<n>__<name>.sql` in `src/main/resources/db/migration`. It is plain Postgres SQL, and it is
  the only file that changes a database.
- Add the column to the Exposed table of its slice, with a `.comment()`. Then run `mise run app_db_comments`. It
  writes the `COMMENT ON COLUMN` into the migration.
- Run `mise run app_db_dump_schema test`. It writes `db/test_schema.sql`, the `pg_dump` of a new database after all
  the Flyway migrations. Commit it with the migration, so that a review shows the change to the schema.
- When the migration creates or changes a type, a table or a column, edit `V1__sqldelight_final_schema.sqm` in
  `src/main/kotlin/com/andxyz/logbook/db/migrations` so that it shows the schema after the migration. It has
  one `CREATE TYPE` for each enum and one `CREATE TABLE` for each table, with the Kotlin types below. A new column
  goes in the `CREATE TABLE` at the position that Postgres gives it. An `ALTER TABLE ... ADD COLUMN` puts it last.
- Do not add a second `.sqm` file. SQLDelight does not need the history of the schema, because Flyway runs the
  migrations.
- Indexes, triggers, functions, comments and extensions are only in the `.sql` files. The comment text comes from
  the Exposed tables.
- `deriveSchemaFromMigrations` makes SQLDelight read its schema from `V1__sqldelight_final_schema.sqm`.
  `verifyMigrations` fails the build when the file does not parse. The app never runs the file on a database.

### The schema dumps

- `db/<env>_schema.sql` is a `pg_dump --schema-only` of one environment, without owners, privileges and
  `flyway_schema_history`. Its header names the Postgres and `pg_dump` versions.
- `db/test_schema.sql` comes from a new database with all the Flyway migrations. It is the reference.
- `mise run app_db_dump_schema dev`, `staging` or `prod` dumps that live database, writes its file and fails when it
  differs from `db/test_schema.sql`. A difference shows a change that was made by hand and not by a migration, or a
  migration that did not run. `dev` uses the Compose Postgres. `staging` and `prod` need `PGHOST`, `PGUSER`,
  `PGPASSWORD` and `PGDATABASE`.
- The comparisons skip the two `-- Dumped ...` version lines, so a new Postgres minor version alone is no difference.

### The mirror must agree with the dump

- `SchemaDumpTest` migrates a new database, dumps it and fails when `db/test_schema.sql` is different.
- `SchemaDumpTest` then loads `db/test_schema.sql` into an empty database and runs `V1__sqldelight_final_schema.sqm` in
  a second schema of it. It fails when a column differs in name, order, type, nullability, default or identity, or
  when an enum has different values.
- `MigrationFilesTest` fails when `src/main/kotlin` has a `.sqm` file other than `V1__sqldelight_final_schema.sqm`.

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

The `import` lines for these types are at the top of `V1__sqldelight_final_schema.sqm`.

### Queries

- The `.sq` and `.sqm` files are in `src/main/kotlin`, next to the Kotlin code of the same package. `srcDirs` in
  `build.gradle.kts` tells SQLDelight to read them there, and not from its default `src/main/sqldelight`.
- Each slice has one `.sq` file in its own package, for example
  `src/main/kotlin/com/andxyz/logbook/slices/users/Users.sq`. SQLDelight writes `UsersQueries` into the Kotlin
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
- One `.sqm` file for each Flyway migration that changes a column, with the same name. Each change to a table was
  then a new file with an `ALTER TABLE`, and a reader had to add up all the files to see a table. The app had this
  for a short time.
- Each table declared in the `.sq` file of its slice. The schema is then in several files. One file shows all of
  it in one place.
- The r2dbc driver with `generateAsync`. Flyway and Hikari use JDBC already, and the JDBC driver is the one that the
  SQLDelight docs show for a JVM server.

## Consequences

- We use SQLDelight against its design. `V1__sqldelight_final_schema.sqm` is not the source of truth, and we must keep
  it equal to the final Flyway schema by hand.
- A new column is written three times: in a Flyway migration, in `V1__sqldelight_final_schema.sqm` and in the Exposed
  table of its slice. `SchemaDumpTest` and `SchemaCommentsTest` find a difference, but only after the developer runs
  the tests.
- Exposed is a dependency of the app, but no code may query through it. Code review checks this.
- The build does not check the Flyway `.sql` files. The tests do, because they run each migration on Postgres.
- Flyway's checksum is on a file that a developer wrote. A SQLDelight upgrade cannot change it.
- The cause is the zero-downtime rules together with the limits of the SQLDelight grammar. Look at this decision
  again when SQLDelight can parse the four statements in the context. The checksum on a generated file, in
  "Rejected", is then the question that stays.

## Sources

- SQLDelight, migrations for PostgreSQL on the JVM: <https://sqldelight.github.io/sqldelight/latest/jvm_postgresql/migrations/>
- SQLDelight, column types for PostgreSQL: <https://sqldelight.github.io/sqldelight/latest/jvm_postgresql/types/>
