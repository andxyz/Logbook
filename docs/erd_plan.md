# Logbook ERD plan

Goal: the first real domain: `users`, `logbooks`, `txs`, and `tags` for logbooks.

## Open questions

1. **Admins.** Admins and automation add tags. How does the app know who is an admin: a `users.role` column, or a group
   in the Google Workspace domain?
2. **Picking a `public_url_slug`.** Does a user pick it at first login (required), or later (`NULL` until then)? Can a
   user change it, which breaks old links? Which slugs are reserved (`admin`, `api`, `login`)?

## ERD

```mermaid
erDiagram
    users ||--o{ logbooks : owns
    logbooks ||--o{ txs : records
    logbooks ||--o{ logbooks_tags : "tagged with"
    tags ||--o{ logbooks_tags : "applied to"

    users {
        bigint id PK "identity"
        text public_url_slug UK "sam-stevens, user-picked"
        text google_subject UK "OIDC sub claim"
        citext email UK "sam@example.com"
        text display_name "Sam"
        timestamptz created_at
        timestamptz updated_at
    }
    logbooks {
        bigint id PK "identity"
        bigint public_id UK "random 64-bit"
        bigint user_id FK
        text name "Toyota Sienna"
        timestamptz created_at
        timestamptz updated_at
    }
    txs {
        bigint id PK "identity"
        bigint public_id UK "random 64-bit"
        bigint logbook_id FK
        tx_provided_by provided_by "manual | toyota_dealership | mr_lube"
        tx_entry_type entry_type "spend | fund"
        numeric total_amount "NUMERIC(19,4) >= 0"
        char currency_code "CHAR(3), default CAD"
        jsonb payload "trait bag"
        timestamptz occurred_at "when the work was done"
        timestamptz created_at
        timestamptz updated_at
    }
    tags {
        bigint id PK "identity"
        citext name UK "Car"
        timestamptz created_at
        timestamptz updated_at
    }
    logbooks_tags {
        bigint logbook_id PK, FK
        bigint tag_id PK, FK
        timestamptz created_at
        timestamptz updated_at
    }
```

## Decisions

### IDs: internal `bigint`, public random `bigint`

- `id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY`. All joins and FKs use `id`. The API never shows it.
- `public_id bigint NOT NULL UNIQUE DEFAULT ('x' || encode(gen_random_bytes(8), 'hex'))::bit(64)::bigint` on `logbooks`
  and `txs`. It uses the same 8 bytes as `id` and has no link to it, so it does not show row counts or creation time.
- `users` has no `public_id`. Its public identifier is `public_url_slug`.
- `gen_random_bytes` needs `CREATE EXTENSION IF NOT EXISTS pgcrypto;`.
- A collision is very unlikely (about 1 in a million at 6 million rows). The unique constraint rejects it, and the
  repository retries the insert once.
- The API sends `public_id` as a Crockford base32 string (13 chars). JavaScript numbers lose precision above 2^53.
- Rejected: UUIDv7 (16 bytes in every PK, FK and index), encrypting `id` (a permanent secret key), plain `BIGSERIAL`
  in URLs (IDs can be guessed).

### Timestamps on every table

- `created_at timestamptz NOT NULL DEFAULT now()` and `updated_at timestamptz NOT NULL DEFAULT now()`.
- One shared trigger function `set_updated_at()` sets `updated_at` on every `UPDATE`. Each table gets a `BEFORE UPDATE`
  trigger, so no code path can forget it.

### Users and login

- Login is Google OAuth (OpenID Connect), limited to one Google Workspace domain. The app checks the `hd` claim in the ID
  token, not only the `hd` parameter on the login URL.
- `google_subject text NOT NULL UNIQUE` stores the `sub` claim. Google never changes `sub`, but an email can change, so
  login finds the user by `google_subject`.
- `email citext NOT NULL UNIQUE` and `display_name text NOT NULL` come from the ID token on each login.
- No password columns. A `user_identities` table can replace `google_subject` if a second login provider arrives.
- The login flow and its config are a separate ticket. This change adds only the columns.

### `users.public_url_slug`

- The user picks it, for example `sam-stevens`. It is the user's public identifier in URLs.
- `public_url_slug text UNIQUE CHECK (public_url_slug ~ '^[a-z0-9]([a-z0-9-]{1,30}[a-z0-9])$')`: 3 to 32 characters,
  lowercase letters, digits and hyphens, no hyphen at the start or end.
- Lowercase only, so `Sam` and `sam` cannot both exist.
- An "is it available?" check helps the user pick. The unique constraint makes the final decision, because two users can
  pick the same slug at the same moment. The repository turns that constraint error into "slug taken".

### Tags

- `tags` holds each tag once (`Car`, `House`). `logbooks_tags` links tags to logbooks, many to many.
- Admins and automation add tags to help customer support. Users do not add them.
- `logbooks_tags` has the primary key `(logbook_id, tag_id)` and an index on `tag_id` for "all logbooks tagged Car".

### Deletes

- `ON DELETE CASCADE` from `users` to `logbooks` to `txs`.
- `ON DELETE CASCADE` from `logbooks` and from `tags` to `logbooks_tags`.

### Sessions: Redis, no `sessions` table

- Ktor keeps sessions in one key-value `SessionStorage`. Redis is that store in `staging` and `prod`. `dev` and `test`
  can also use `memory`.
- After login, put `userId` in the cookie session: `UserSession(userId: Long)`. That is the only link from a session to a
  user.
- A user has many sessions (one per device), not one.

### Tx: one class, composed from traits

`provided_by` is the only discriminator column. It selects a `TxProvider`, and a provider is a set of traits, not a
subclass. There is no `provider_class` column and no `kind` column.

```kotlin
interface TxTrait<D : Any> {
    val key: String                 // JSONB key in txs.payload, stable forever
    val serializer: KSerializer<D>
}

object Odometer       : TxTrait<OdometerData>        // {"km": 85000}
object Receipt        : TxTrait<ReceiptData>         // {"invoiceNo": "ML-44812"}
object Warranty       : TxTrait<WarrantyData>        // {"months": 24}
object NextService    : TxTrait<NextServiceData>     // {"km": 93000, "date": "2027-06-01"}
object OilChange      : TxTrait<OilChangeData>       // {"spec": "0W-20", "filterReplaced": true}
object EngineAirFilter : TxTrait<Unit>               // {}
object CabinAirFilter : TxTrait<Unit>                // {}

data class TxProvider(val providedBy: TxProvidedBy, val traits: Set<TxTrait<*>>)

val MrLube = TxProvider(MR_LUBE, setOf(Odometer, Receipt, NextService, OilChange, EngineAirFilter, CabinAirFilter))

data class Tx(
    val id: Long,
    val publicId: PublicId,
    val logbookId: Long,
    val provider: TxProvider,
    val money: Money,               // entry_type + total_amount + currency_code
    val traits: TraitBag,           // txs.payload
    val occurredAt: Instant,
)

tx.traits[Odometer]?.km
```

- Traits describe both the work (`OilChange`, `TireChange`) and the source details (`Receipt`, `Warranty`). Providers
  share traits, for example `Odometer` and `Receipt`.
- One visit with many jobs is one tx with many traits. "Every oil change" is `payload ? 'oil_change'`.
- `payload` has a GIN index for those key lookups.
- A provider's trait set lists the traits it may write. Each tx holds only the traits that apply to that visit.
- On write, the repository rejects a payload key that is not in the provider's trait set.
- A trait reads a missing key as `null`, so old rows still load after a provider changes its trait set.
- Traits hold data only. No trait runs code, for example to create a reminder.
- A tx has no line items. `total_amount` is the whole amount.

### Reading the trait bag (later)

- No SQL view and no generated columns in this change.
- A later web app, behind the Google login, gets a master-detail view of txs. A saved query pulls the trait keys and the
  main trait fields (`odometer.km`, `oil_change.spec`, `receipt.invoiceNo`) into columns, with the logbook name in place
  of `logbook_id`.
- The detail view shows every field in the trait bag.

### Money

- `entry_type tx_entry_type NOT NULL` (`spend` | `fund`) and `total_amount NUMERIC(19,4) NOT NULL CHECK (total_amount >= 0)`.
  A positive amount plus an entry type is easier to read than a signed amount.
- `currency_code CHAR(3) NOT NULL DEFAULT 'CAD' CHECK (currency_code ~ '^[A-Z]{3}$')`.
- A free check (tire inflation) is `spend` with `0`.
- Kotlin: `BigDecimal` with Exposed `decimal("total_amount", 19, 4)`. Never a Kotlin `Double`, and never the Postgres `money` type.
- Why: `docs/arch-decision-record/db-money.md`.

### Postgres enums and Kotlin enums

- Types: `tx_provided_by`, `tx_entry_type`.
- Exposed: `customEnumeration(...)` with a `PGobject` for each type.
- `ALTER TYPE ... ADD VALUE` adds a value without a table rewrite. Removing a value is hard, so add values with care.
- Add a test that checks each Kotlin enum against `enum_range(NULL::<type>)` so the two never drift.

### Column comments and generated docs

- Each migration adds `COMMENT ON TABLE` and `COMMENT ON COLUMN` with one line and an example value, as in the ERD above.
- IntelliJ and `\d+` in psql show them.
- `mise run db-docs` migrates the compose Postgres with the Flyway CLI, then `tbls` writes `build-docs/erd/README.md`
  with every table, the comments and a Mermaid ERD.

## Seed examples

All on one logbook named "Toyota Sienna":

| `provided_by`       | `entry_type` | `payload` (abridged)                                                                 |
|---------------------|--------------|--------------------------------------------------------------------------------------|
| `toyota_dealership` | `spend`      | `{"tire_purchase":{"size":"235/60R17","quantity":4},"receipt":{...}}`                |
| `toyota_dealership` | `spend`      | `{"tire_change":{"season":"winter"},"odometer":{"km":84210}}`                        |
| `mr_lube`           | `spend`      | `{"oil_change":{"spec":"0W-20","filterReplaced":true},"engine_air_filter":{},"cabin_air_filter":{},"odometer":{"km":85000}}` |
| `toyota_dealership` | `spend`      | `{"transmission_fluid_change":{"spec":"WS"},"odometer":{"km":96000}}`                |
| `manual`            | `spend` (0)  | `{"tire_pressure":{"fl":35,"fr":35,"rl":35,"rr":35}}`                                |

The Mr. Lube visit (oil, oil filter, engine air filter, cabin air filter) is one tx.

## Implementation steps

1. **Write the Flyway migrations.**
   - `V1__create_extensions_enums_and_triggers.sql` (`pgcrypto`, `citext`, the enum types, `set_updated_at()`)
   - `V2__create_users.sql`
   - `V3__create_logbooks.sql`
   - `V4__create_txs.sql` (indexes: `(logbook_id, occurred_at DESC)`, GIN on `payload`)
   - `V5__create_tags.sql` (`tags` and `logbooks_tags`)
   - Developers reset local data once: `docker compose down -v`. The old `entries` history is still in their database.
2. **Change `UserSession`** to hold `userId: Long`.
3. **Add dependencies.** `exposed-json` for the `jsonb` column. Add it to `gradle/libs.versions.toml`.
4. **Add `PublicId`.** A `@JvmInline value class PublicId(val value: Long)` with Crockford base32 encode/decode and a
   kotlinx serializer. Unit-test the round trip for negative values and `Long.MIN_VALUE`/`Long.MAX_VALUE`.
5. **Write tables and models.** New packages: `users/`, `logbooks/`, `tags/`, `txs/` (with `txs/traits/` and
   `txs/providers/`).
6. **Tests.** Testcontainers tests for each repository: FK cascade from `logbooks` to `txs`, the `public_id` default, the
   `updated_at` trigger, unknown trait keys are rejected, a taken `public_url_slug` is rejected, and the enum drift test.
7. **Docs.** Run `mise run db-docs` and check the ERD.
8. **API.** Write the new OpenAPI spec after the schema merges. That is a separate ticket.
