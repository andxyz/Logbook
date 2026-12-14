# Future plans

These items are not in the OpenAPI spec ticket.

- The design for each one is in `planning/1-planning-api.md`.
- The idempotency design is in `planning/idempotency-keys.md`.
- The expert review that many of these items come from is in `planning/2-outdated-api-review.md`.

The order is the order to build them in. Each item needs the items above it.

## Phase 1: foundations

Do these first. They change names and shapes that every later handler uses.

### 1. The Flyway setting for index migrations

- `docs/arch-decision-record/db-zero-downtime.md` says to create an index with `CREATE INDEX CONCURRENTLY`.
- Flyway holds its own transaction open while it runs a migration. The index build waits for that transaction to
  end, and Flyway waits for the index. Neither moves, and the app never starts. A reviewer reproduced this with the
  repo's Flyway 13.13.0.
- Set `flyway.postgresql.transactional.lock=false` in `Migrations.kt` and in `.config/flyway.toml`. Add the setting to
  the ADR.
- It comes first because item 5 has index migrations.

### 2. Trait fields

Built in the third pass (`planning/7-api-impl-thirdpass-txs.md`).

- Rename the fields in `Traits.kt` from camelCase to `snake_case`: `filterReplaced` becomes `filter_replaced`.
- Do this before any production data exists. After that, a rename needs a data migration of `txs.payload`.
- `planning/0-erd-plan.md` says a trait key is stable for ever, so this is also the last cheap moment to fix unclear
  names. Proposed names, to confirm:
  - `receipt.invoice_no` becomes `invoice_number`
  - `oil_change.spec` becomes `viscosity`
  - `tire_pressure` `fl`, `fr`, `rl`, `rr` become `front_left_psi`, `front_right_psi`, `rear_left_psi`,
    `rear_right_psi`
  - `tire_change.season` becomes one of `winter`, `summer`, `all_season`
  - `next_service.date` is checked as a date
- The `manual` provider may write every trait key. Today it cannot write `receipt` or `warranty`.
- Money inside a trait is a decimal string, like `amount`.

### 3. Prefixed public IDs

- `PublicIdSerializer` writes `usr_...`, `lb_...`, `tx_...` and `prv_...`, and rejects the wrong prefix.
- The API accepts only the form that it sends. `PublicId.decode` accepts lower case today, so two strings can name
  one resource.
- Every response and every path parameter uses these IDs, so it comes before the first real handler.

### 4. Errors and request parsing

- One `StatusPages` setup turns every failure into `application/problem+json` in the shape of `1-planning-api.md`,
  section "Errors".
- A validation failure lists every bad field in `errors`.
- Requests are parsed with a strict parser that rejects an unknown field. `AppJson` has `ignoreUnknownKeys = true`
  today. Keep a lenient parser for reading `txs.payload`, so old rows still load.
- A body limit of 64 KB, and `application/json` only.
- A resource that belongs to another user returns 404, never 403.

### 5. Schema migrations

Partly built in the third pass (`planning/7-api-impl-thirdpass-txs.md`): every `txs` column except `version`, the
`external_id` check and unique index, and the new list index. `users.public_id`, `users.slug_chosen_at`, `txs.version`
and `tx_versions` are still to do.

One migration each, `V7` and later:

- `users.public_id` and `users.slug_chosen_at`.
- `logbooks.is_default` with a unique index on `(user_id) WHERE is_default`.
- `txs.title`, `txs.body`, `txs.meta`, `txs.version`, `txs.deleted_at`, `txs.deleted_by_user_id`.
- `txs.external_id` with `CHECK (length(external_id) BETWEEN 1 AND 255)`.
- The `tx_versions` table.
- The `txs` index `(logbook_id, occurred_at DESC, id DESC)` replaces `txs_logbook_id_occurred_at_idx`.

How to write them, under the repo's zero-downtime rules:

- An index is `CREATE INDEX CONCURRENTLY` in its own file. The old index is dropped with `DROP INDEX CONCURRENTLY` in
  a later file.
- A unique constraint is three steps: add the column, `CREATE UNIQUE INDEX CONCURRENTLY`, then
  `ALTER TABLE ... ADD CONSTRAINT ... UNIQUE USING INDEX ...`. A plain `ADD CONSTRAINT ... UNIQUE` blocks reads and
  writes while the index builds.
- A foreign key is added as `NOT VALID`, then `VALIDATE CONSTRAINT` in the next migration.

Each migration is a Flyway `.sql` file (`docs/arch-decision-record/db-sqldelight.md`):

- Give each new column a `.comment()` in the Exposed table of its slice, and run `mise run app_db_comments`. It
  writes the `COMMENT ON COLUMN` into the migration. `SchemaCommentsTest` fails when they differ.
- Run `mise run app_db_dump_schema test` and commit `db/test_schema.sql` with the migration.
- A migration that creates or changes a type, a table or a column also needs an edit to
  `V1__sqldelight_final_schema.sqm`, for SQLDelight. `SchemaDumpTest` fails when that file and `db/test_schema.sql` give
  different columns or enums.

### 6. The `providers` table

Built in the third pass (`planning/7-api-impl-thirdpass-txs.md`). `txs` has no rows, so `provider_id` and
`origin_provider_id` needed no fill step.

- A table with `public_id`, `key` and `name`, and rows for `manual`, `toyota_dealership` and `mr_lube`.
- `txs.provider_id` and `txs.origin_provider_id` replace the enum column `txs.provided_by`, in expand and contract
  steps: add the columns, fill them, switch the code, then drop the old column and the `tx_provided_by` type.
- `UNIQUE (logbook_id, origin_provider_id, external_id)` on `txs`.
- The trait set of a provider is in the code today (`TxProviders`). Where it lives for a business that registers
  online is part of item 23.

### 7. The outbox table

It comes before login, because a login creates a user and writes the first event.

- The `outbox_events` table, its guard trigger and its partial index. The SQL is in `1-planning-api.md`, section
  "Outbox: tracing and audit".
- One helper that a repository calls inside its transaction, after the change. The event and the change commit
  together.
- The Kotlin side reads `event_type` as text and passes an unknown type through.
- Change `CallId` so that the app always makes the request ID and does not take it from the caller's `X-Request-Id`
  header.
- `x_trace_id` is the value of the `x-datadog-trace-id` request header when it fits the format, or `NULL`.
- `published_at` stays `NULL` for now. The worker in item 30 sets it.

## Phase 2: login

No endpoint works without a session, so login comes before the resource handlers.

### 8. Google OAuth login

- `GET /v1/auth/google/start`, `GET /v1/auth/google/callback` and `POST /v1/auth/logout`.
- Ktor's OAuth plugin makes a `state` value but accepts any value that comes back. Give it a checker that ties
  `state` to the browser with a short-lived cookie. Without it, an attacker can send a victim the last step of the
  attacker's own login, and the victim then enters records into the attacker's account.
- Add a `nonce` and PKCE.
- Ktor does not check Google's ID token. The app checks `iss`, `aud`, `exp`, `nonce`, `email_verified` and `hd`. A
  token with no `hd` is rejected.
- During the beta, `hd` must be the one configured Google Workspace domain.
- The callback finds the user by `google_subject`, never by email, or creates the user with a random slug.
- `users.email` is unique and is written again on each login. A Workspace address that passes to a new person then
  fails that person's first login. Decide the rule here.
- `return_to` is checked against the pattern in `1-planning-api.md` and stored with the `state`.
- A failed login redirects to the front-end with a fixed error code. It never shows Google's error text.
- Each login writes a `user_logged_in` event, and each logout a `user_logged_out` event.
- Ship it with a new session ID at each login (item 9). Today `/dev/login` is the only login, and staging and prod
  refuse it.
- Add a recent-login check to `POST /v1/api_tokens`, as `deleteMe` has. A stolen session must not make a token
  that outlives the session.

### 9. Session hardening

Partly built in the fourth pass (`planning/8-api-impl-fourthpass-auth.md`): the cookie name and `Secure`.

- The cookie is `__Host-LOGBOOK_SESSION` with `Secure`. No config key turns them off, because every local caller
  uses TLS.
- A new session ID at every login. Ktor keeps the ID of a session that the browser already sent, so a planted
  cookie becomes a working session after the victim logs in. This needs a small custom session tracker and a test:
  log in while holding a session, and check that the ID changed.
- `UserSession` gets `createdAt` and `authenticatedAt`. A session ends after an absolute maximum age. Today Redis
  extends the lifetime on every read with no upper limit.
- Each request loads the user row, so a deleted user is out at once.
- API responses have `Cache-Control: no-store`. Staging and prod send HSTS.
- Refuse `/v1` on port 80 with an error, not a redirect. A script that calls `http://` sends its API token in clear
  text before any redirect.

### 10. The `Origin` check

- One host serves the front-end pages and `/v1` (`planning/8-api-impl-fourthpass-auth.md`). The API needs no CORS
  and no `allowed_origin` config key.
- `SameSite=Lax` does not stop a request from another subdomain of the same site. For a cookie request, the API
  rejects a POST, PATCH or DELETE whose `Origin` is missing or is not the origin of the host itself:
  403 `origin_not_allowed`. This covers the logout and the API token routes too.
- A token request has no cookie, so it needs no `Origin` check.
- Until then, a write from another site fails, because the body must be `application/json` and the app answers no
  preflight.

### 11. `/v1/me` and the slug rules

- `GET /v1/me` and `PATCH /v1/me`.
- The reserved slug list and the format rule from `1-planning-api.md`.
- `PATCH /v1/me` with `default_logbook` clears the old default and sets the new one in one transaction. The logbook
  must be the caller's own.
- A slug that a user gives up stays held for that user for a time, so a stranger cannot take over old links.
- The front-end `/welcome` page uses this to let a new user pick a slug.
- The pages share the host with the API, so reserve the slugs `health`, `openapi`, `swagger`, `dev` and `v1`.

### 12. A first rate limit

- A simple limit on the auth endpoints and on `PATCH /v1/me`. Without it, nothing stops slug probing through
  409 `slug_taken`.
- Ktor's rate-limit plugin counts per instance. More than one instance needs a shared counter in Redis.

## Phase 3: reading and writing

### 13. Repository lookups take the caller

Partly built in the third pass (`planning/7-api-impl-thirdpass-txs.md`): `TxRepository.find` is now `findForUser`.
`LogbookRepository` had `findForUser` already.

- `find(publicId)` in `LogbookRepository` and `TxRepository` takes no owner today. The 404 rule then depends on each
  handler remembering a second check.
- Change them to `findForUser(userId, publicId)`, so a read that skips the owner check cannot be written.
- A cursor ID is read through the same lookup.

### 14. Logbook endpoints

- List, create, read, rename and delete.
- The list sorts by `created_at DESC, id DESC` and has `is_default` on each logbook.
- The first logbook a user creates becomes the default: `is_default` is set only when the user has no default, in
  the same statement, so two creates at once cannot both set it.
- Each write adds a `logbook_created`, `logbook_updated` or `logbook_deleted` event. The delete event lists the IDs
  of the txs that went with the logbook.

### 15. Tx read endpoints and the dashboard

Partly built in the third pass (`planning/7-api-impl-thirdpass-txs.md`): the list with the `external_id` filter, and the
read of one tx. `GET /v1/txs/{tx_id}/versions` waits for item 18.

- `GET /v1/logbooks/{logbook_id}/txs`, `GET /v1/txs/{tx_id}` and `GET /v1/txs/{tx_id}/versions`.
- The page query is
  `WHERE logbook_id = $1 AND deleted_at IS NULL AND (occurred_at, id) < ($2, $3) ORDER BY occurred_at DESC, id DESC LIMIT $4 + 1`.
  On 200,000 rows a reviewer measured 26 rows read for this form, and 143,336 for the same condition written with
  `OR`.
- The `external_id` filter.
- With items 11 and 14, the dashboard at `app.logbook.com/andy` has all of its data.

### 16. Idempotent tx create

Partly built in the third pass (`planning/7-api-impl-thirdpass-txs.md`): the create with a required and checked
`Idempotency-Key`. The server does not store the key yet, so the table, the flow and the replay are still to do.

- The `idempotency_keys` table and its migration.
- `POST /v1/logbooks/{logbook_id}/txs` with a required `Idempotency-Key`.
- The flow in `planning/idempotency-keys.md`, section "The flow": the checks before the transaction, then the
  try-lock, the lock on the user row, the lookup, the tx insert with `ON CONFLICT DO NOTHING`, the `tx_created`
  event and the key insert.
- SQLDelight runs a transaction block one time, so this transaction needs no retry setting. The isolation level is
  set to `READ COMMITTED` in the code. The transaction runs on `Dispatchers.IO` through `inTransaction`, because a
  JDBC call blocks its thread.
- The three config keys in `planning/idempotency-keys.md`, section "Config".
- A scheduled job deletes expired keys in batches.
- A kiosk session must send `entry_type`, `currency`, `occurred_at` and `external_id`.
- `Idempotency-Key` also works on `POST /v1/logbooks`, where it is optional.
- The tests are listed at the end of `planning/idempotency-keys.md`.

### 17. Client retry rules

A key makes a retry safe. These rules stop the retries from becoming a flood, for example when one of our own systems
replays traffic.

- Write the rules in the API docs: the statuses to retry, the same key and body, the growing wait with jitter, and
  the limit of 4 retries.
- Build them into the front-end fetch wrapper, so no page writes its own retry loop.
- Every internal caller of the API uses the same rules.
- The server sends `Retry-After` on a 409 `idempotency_key_in_use` and a 503. The 429 comes with items 12 and 24.

### 18. Tx edit and soft delete

Partly built in the third pass (`planning/7-api-impl-thirdpass-txs.md`): the edit changes the row in place, and the soft
delete. `tx_versions`, `version` and the events are still to do.

- `PATCH /v1/txs/{tx_id}` copies the current row to `tx_versions`, writes the new values and adds 1 to `version`, in
  one transaction with the `tx_updated` event.
- The new version has `provided_by: manual`. `origin_provider_id` does not change.
- A `PATCH` that changes nothing writes no version and no event.
- `DELETE /v1/txs/{tx_id}` sets `deleted_at` and `deleted_by_user_id` with `AND deleted_at IS NULL`.
- Only a normal session of the owner can edit or delete.

### 19. `GET /v1/providers` and `GET /v1/traits`

- The providers come from the `providers` table.
- The traits and their schemas are built from `Traits.kt`, so the list cannot drift from the code.

## Phase 4: account and kiosks

### 20. A session index per user

- Ktor's `SessionStorage` maps a session ID to a session. It cannot list the sessions of one user.
- Add a Redis set per user that holds the user's session IDs.
- This gives `GET /v1/me/sessions` and `DELETE /v1/me/sessions/{id}`, which is "sign out my other devices".

### 21. Account delete

- `DELETE /v1/me` with the recent-login check, 403 `reauthentication_required`. The Google account that comes back
  from the second login must be the one in the session.
- It deletes the user row, and the FK cascade deletes the rest.
- It uses item 20 to end every session of the user.
- It writes a `user_deleted` event and deletes no outbox rows. The audit trail must outlive the account.

### 22. Provider registration

- A business registers with us online and becomes a row in `providers`.
- Its `key` is added to the reserved slugs, so no user can take `mr-lube` as a slug.
- Not designed yet: who approves a registration, and what a business must prove.

### 23. Kiosk login and kiosk sessions

What is decided:

- The user scans a key or a card at the kiosk. The kiosk sends the user through our login with one logbook selected.
- The kiosk hardware is tied to its provider. We do not control the kiosk.
- A kiosk session may add txs to that one logbook and read that logbook and its txs. Everything else is
  403 `session_scope`.
- The session sets `provided_by`.

What is not designed yet:

- How a kiosk shows our login which provider it belongs to, and how we check that.
- How the kiosk names the logbook. First idea: it sends a logbook ID with the login, and we check that the user owns
  it. With no ID, the user picks a logbook after the login.
- Which security scheme the kiosk uses in the spec: the cookie, or a token. A kiosk token can build on
  `api_tokens` from the fourth pass, with a provider and one logbook bound to the row.
- The trait set of a provider that registered online.
- How long a kiosk session lives. It should be short and end with the visit, or the next customer at the same screen
  gets the session.

### 24. Rate limits for every operation

- 429 with `Retry-After`, per session.
- It is also the last guard against a caller that ignores the retry rules in item 17.

## Phase 5: later

No date. Build each one when a user need shows up.

### 25. Amount rules

The owner chose to do these later. What the review found:

- `Money` accepts `"1e3"`, `"+5"`, `".5"` and `"5."`.
- There is no upper limit. `"1E+20"` passes `Money`, does not fit `NUMERIC(19,4)` and returns a 500.
- The database returns `89.9900`. The API examples show `"89.99"`. One output rule is needed for the create response,
  the stored replay and every read.
- Four decimals are allowed for every currency, so `"1000.50"` yen is stored although yen has no decimals.
- `currency_invalid` only checks for three capital letters, so `"CDN"` passes. `java.util.Currency` has the ISO 4217
  list and the decimals of each currency.
- `amount` has no stated meaning. First idea: the total paid, taxes included, as on the receipt.

### 26. Totals and date filters

- The API cannot answer "how much did I spend on this car this year". A client must read every page and add the
  amounts in JavaScript, which brings back the rounding error that the decimal string prevents.
- A summary endpoint, for example `GET /v1/logbooks/{logbook_id}/summary?from=&to=`, with one row per currency:
  spend, fund, net and the number of txs. Never one total across currencies.
- The reserved list filters: `occurred_at_gte`, `occurred_at_lt`, `entry_type`, `provided_by`.

### 27. Refund links

- A nullable `refund_of` on a tx links a `fund` tx to the `spend` tx it refunds.
- Without the link, a report cannot tell a refund from a warranty payout or from the sale of old tires.
- Rules to decide: same logbook, same currency, and the refunds on one tx do not exceed its amount.

### 28. Deletes with a grace period

- Today the three deletes do not match. One deleted tx keeps its row for ever. A deleted logbook erases 200 txs at
  once with no undo.
- One model for all three: a delete marks the row and starts a timer, a restore works until the timer ends, then a
  job removes the row.
- The purge of soft-deleted txs is part of this. Decide whether a purged tx keeps its `external_id` reserved. If it
  does not, a kiosk that sends the record again brings it back.

### 29. Data export

- `GET /v1/me/export` gives a user all of their logbooks and txs in one file.
- Include soft-deleted txs, earlier versions and the user's outbox events.
- Offer it on the settings page before the account delete.

### 30. The outbox worker

- The first consumer is the audit trail system. Later ones can be a webhook to a provider or an email.
- A worker reads the rows that have no `published_at`, sends each one, then sets `published_at`.
- It never reads "rows after the last ID I sent", and the consumer must accept events out of order.
- Each call carries a key built from the outbox row `id`, so the other service can drop a repeat.
- The request still ends at the commit. This keeps the rule "a 500 rolls back everything" true.

### 31. Outbox retention

- After the consumer confirms that it has a row, a scheduled task deletes the row. It runs as a database role that
  may pass the guard trigger.
- Privacy concern, not a requirement: until this exists, `outbox_events` keeps a full copy of every tx and of the
  user's email after an account delete, with no time limit. PIPEDA and GDPR both expect a stated purpose and a time
  limit for data that is kept after a delete.

### 32. Open signups after the beta

- The beta runs for a year with sign-in limited to one Google Workspace domain.
- When signups open, the rate limits and the slug rules matter more, because anyone can then probe and claim slugs.

### 33. Public profiles

- `GET /v1/users/{slug}` and `GET /v1/users/{slug}/logbooks`, for a logbook that a user shares.
- A slug history table, so an old link redirects after a rename.

### 34. Smaller items from the review

- An `If-Match` header on `PATCH /v1/txs/{tx_id}` with the `version`, so an edit from a stale tab gets a 412 and does
  not overwrite a newer edit.
- A hint on a tx create when a tx with the same amount, currency and day already exists from another provider.
  Today a user's own record and the kiosk's record of one visit both stay.
- A limit on a future `occurred_at`. A typo of `2036` stays at the top of the list for ten years.
- The local date of a tx. A receipt from 31 December at 9:00 pm in Toronto is `2027-01-01T02:00:00Z`, so a report by
  UTC year puts it in the wrong year.
- A typed confirmation, such as the slug, on the account delete.
- A hash chain on `outbox_events`, so a changed or missing row can be detected.
- The `existing_tx` field on a 422 `idempotency_key_reused`, so the front-end can say "already saved".

### 35. A dated version header

- Only if a breaking change is needed and `/v2` is too heavy.
- A header such as `Logbook-Version: 2027-06-01` pins a caller to one behaviour, as Stripe does.
