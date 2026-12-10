# Money in Postgres

- Status: accepted
- Date: 2026-12-03

## Question

Is `total_amount NUMERIC(19,4) CHECK (total_amount >= 0)` a best practice for representing money in Postgres, for
Canadian funds with up to 2 decimal places?

## Type

- `NUMERIC` is the standard type for money in Postgres. Its math is exact: `0.10 + 0.20` is exactly `0.30`.
- `real` and `double precision` are binary floating point. Cents drift, so never use them for money.
- The built-in `money` type formats values by the server's `lc_monetary` locale and stores no currency. The Postgres
  wiki advises against it.
- `bigint` minor units (cents) are what Stripe uses. They work, but every read and write must convert, and the number of
  decimals changes by currency (JPY 0, KWD 3). `NUMERIC` with `BigDecimal` in Kotlin is simpler for this app.

## Precision

- `NUMERIC(19,4)` is common in multi-currency ledgers. It leaves room for 3-decimal currencies and for fractional cents
  in tax steps.
- `NUMERIC(12,2)` matches CAD receipts exactly and holds up to 9,999,999,999.99.
- The declared precision is only a limit. Storage depends on the actual digits, so `129.99` takes about the same space in
  `(12,2)` and in `(19,4)`.
- Unit prices with more decimals, such as gas at $1.459/L, go in a trait (`fuel: {"price_per_litre": "1.459"}`), not in
  `total_amount`.

## Rounding

Postgres rounds extra decimals on insert and does not reject them. `NUMERIC(12,2)` stores `10.005` as `10.01` with no
error, and `NUMERIC(19,4)` does the same past 4 decimals. The Kotlin `Money` type must reject a `BigDecimal` with more
than 4 decimals before the value reaches the database.

## Decision

Keep `total_amount NUMERIC(19,4) NOT NULL CHECK (total_amount >= 0)` with `currency_code CHAR(3) NOT NULL DEFAULT 'CAD'`.
Kotlin maps it to `BigDecimal`. SQLDelight reads a `numeric(19, 4)` column as `BigDecimal`.

Why: subtotals and tax steps need at least 3 decimals. A receipt total has 2, but the fractional cents before rounding
must survive. 4 decimals keeps them.
