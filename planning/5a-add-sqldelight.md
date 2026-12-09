# Add SQLDelight

## Scope

In this pass:

- SQLDelight 2.4.1 with the PostgreSQL dialect and the JDBC driver on HikariCP
- The four repositories (`users`, `logbooks`, `tags`, `txs`) on SQLDelight queries

## Status

- [x] 0. Add this plan
- [x] 1. Migrations as flyway files, one single sqm file that is derived from them.
- [x] 2. SQLDelight on the Hikari pool
- [x] 3. `UserRepository` on SQLDelight
- [x] 4. `LogbookRepository` on SQLDelight
- [x] 5. `TagRepository` on SQLDelight
- [x] 6. `TxRepository` on SQLDelight
- [x] 7. Flyway runs hand-written `.sql` files, with a single `.sqm` file only for SQLDelight, `V1__sqldelight_final_schema.sqm`
