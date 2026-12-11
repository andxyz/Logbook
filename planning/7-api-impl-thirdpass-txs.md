# API implementation: third pass, txs

## The steps in short

1. Start from the latest `main`. Write this plan before any code, and tick off each step as it lands.
2. Make each commit one working change: `.sq` query, route, spec, Kotlin test, Hurl test, clean `lint_only`.
3. Keep the dev login. Every session is a normal session, so the `manual` provider writes every new tx.
4. Fix the trait names before the first endpoint. After this pass a client can write a trait, so a name must stay.
5. Make `providers` a table. Each tx points at the provider of its current version and at its first provider.
6. Add all the new `txs` columns in one schema step, written as the small steps of the zero-downtime ADR.
7. Put every SQL statement in `Txs.sq`. Kotlin code writes no SQL.
8. Find every tx through the caller's logbooks, so another user's tx is always 404.
9. Build create first, so the later endpoints have data to work on.
10. Parse the body strictly, and list every bad field in one response.
11. Require the `Idempotency-Key` on create, but store nothing yet. A retry still makes a second tx.
12. Let `external_id` reject a second copy of one record from one provider in one logbook.
13. Keep `meta` flat and small with Stripe's limits: 50 keys, 40-character names, 500-character string values.
14. Then build the two reads: the list with cursor pages, newest `occurred_at` first, and one tx.
15. Then build the edit. It changes the row in place, and an edit that changes nothing writes nothing.
16. Then build the delete. It is a soft delete: the row stays, and the tx leaves every list and read.
17. Move each route out of the stubs when it becomes real, and remove its 501 from the spec.
18. Grow one Hurl file with each endpoint: the happy path, the bad input and a second user.
19. Leave versions, stored idempotency keys, outbox events and kiosk sessions for later passes.

## Scope

In this pass, all inside `authenticate("session")`:

- `POST /v1/logbooks/{logbook_id}/txs` (`createTx`)
- `GET /v1/logbooks/{logbook_id}/txs` (`listLogbookTxs`)
- `GET /v1/txs/{tx_id}` (`getTx`)
- `PATCH /v1/txs/{tx_id}` (`updateTx`)
- `DELETE /v1/txs/{tx_id}` (`deleteTx`)
- The groundwork: the trait names (future-plans item 2), the `providers` table (item 6), the new `txs` columns

Not in this pass:

- `tx_versions`, the `version` field and `GET /v1/txs/{tx_id}/versions` (item 18). An edit overwrites the row
- Stored idempotency keys and the replay (item 16), and outbox events (item 7)
- `GET /v1/providers` and `GET /v1/traits` (item 19), and kiosk sessions (item 23)
- The rest of the amount rules (item 25), and the 64 KB body limit
- `GET` and `DELETE` on one logbook, and `/v1/me`

## Status

- [x] 0. Rebase on `origin/main`, add this plan
- [x] 1. Trait names and checks
- [x] 2. The `providers` table
- [x] 3. `txs.provider_id` and `txs.origin_provider_id` replace `txs.provided_by`
- [x] 4. The new `txs` columns and indexes
- [x] 5. `POST /v1/logbooks/{logbook_id}/txs`
- [x] 6. `GET /v1/logbooks/{logbook_id}/txs`
- [x] 7. `GET /v1/txs/{tx_id}`
- [x] 8. `PATCH /v1/txs/{tx_id}`
- [x] 9. `DELETE /v1/txs/{tx_id}`
- [x] 10. Result section, after `mise run test_everything` passes

## Design

### Tx JSON

```json
{
  "id": "tx_7Q2M9X4K1B8ZP",
  "object": "tx",
  "logbook": "lb_3ZK8M1QW7T4HC",
  "provided_by": "manual",
  "original_provided_by": "manual",
  "entry_type": "spend",
  "amount": "89.99",
  "currency": "CAD",
  "occurred_at": "2026-12-01T20:30:00Z",
  "external_id": null,
  "title": "Oil change",
  "body": null,
  "traits": { "oil_change": { "viscosity": "0W-20", "filter_replaced": true }, "odometer": { "km": 85000 } },
  "meta": { "bay": "3" },
  "created_at": "2026-12-10T14:02:11Z",
  "updated_at": "2026-12-10T14:02:11Z"
}
```

- It is the `Tx` of the spec without `version`. A later pass adds `version`, which is not a breaking change.
- `external_id`, `title` and `body` are always in the JSON, as `null` when empty. `AppJson` leaves out a `null`
  field today (`explicitNulls = false`), so step 5 removes that setting. Each nullable field of `Problem` and of
  `NextServiceData` has the default `null`, so their JSON does not change.
- `amount` has at least 2 decimals: `89.99`, `5.00`, `12.3456`. The server removes zeros after the second decimal.
- A delete returns `{ "id": "tx_...", "object": "tx", "deleted": true }`.

### Fields of a create

| Field         | Rule                                                       | Error codes                            |
|---------------|------------------------------------------------------------|----------------------------------------|
| `amount`      | Required. Digits, then an optional point and digits        | `amount_invalid`, `amount_too_precise` |
| `entry_type`  | `spend` or `fund`. The default is `spend`                  | `entry_type_invalid`                   |
| `currency`    | 3 capital letters. The default is `CAD`                    | `currency_invalid`                     |
| `occurred_at` | RFC 3339 with an offset. The default is now                | `occurred_at_invalid`                  |
| `external_id` | 1 to 255 characters                                        | `field_invalid`, `too_long`            |
| `title`       | 1 to 200 characters                                        | `field_invalid`, `too_long`            |
| `body`        | Up to 5,000 characters                                     | `field_invalid`, `too_long`            |
| `traits`      | Each key is a trait of the provider, with data that fits   | `trait_unknown`, `trait_invalid`       |
| `meta`        | Up to 50 keys of 1 to 40 characters, with string values    | `field_invalid`, `meta_too_large`      |

- `amount` has at most 15 digits before the point and 4 decimals. That is what `numeric(19,4)` holds, so a larger
  amount is a 400 and not a 500.
- `field_invalid` is a new code: the value has the wrong JSON type, or is empty. The field `body` cannot use
  `body_invalid`, because that code already means "the request body is not JSON".
- A `meta` value has at most 500 characters, and a longer key or value is `too_long`. `meta_too_large` now means
  more than 50 keys. The limits are those of Stripe's `metadata`: <https://docs.stripe.com/api/metadata>.
- `meta` is a `jsonb` column, so its keys can come back in another order.
- A field that only the server sets is `field_read_only`: `id`, `object`, `logbook`, `provided_by`,
  `original_provided_by`, `created_at`, `updated_at`. Any other field is `field_unknown`.
- An error inside `traits` or `meta` has a pointer to the key: `#/traits/oil_change`, `#/meta/bay`.

### Traits

| Trait key                               | Data                                                                    |
|-----------------------------------------|-------------------------------------------------------------------------|
| `odometer`                              | `km`                                                                    |
| `receipt`                               | `invoice_number`                                                        |
| `warranty`                              | `months`                                                                |
| `next_service`                          | `km` and `date`, both optional. `date` is a date such as `2027-06-01`   |
| `oil_change`                            | `viscosity`, `filter_replaced`                                          |
| `engine_air_filter`, `cabin_air_filter` | No fields                                                               |
| `tire_purchase`                         | `size`, `quantity`                                                      |
| `tire_change`                           | `season`: `winter`, `summer` or `all_season`                            |
| `transmission_fluid_change`             | `spec`                                                                  |
| `tire_pressure`                         | `front_left_psi`, `front_right_psi`, `rear_left_psi`, `rear_right_psi`  |

- No code path outside the tests writes a tx, so the rename needs no data migration.
- The server parses a request trait strictly. An unknown field, a missing field, a wrong type or a string over
  100 characters is `trait_invalid`. It still reads a stored payload leniently, so an old row still loads.
- `manual` may write every trait key, so `trait_not_allowed` cannot occur through the API in this pass. A unit
  test covers it with the trait set of Mr. Lube.

### Providers

- `providers` has `id`, `public_id`, `key`, `name` and the timestamps. `R__seed_providers.sql` inserts `manual`,
  `toyota_dealership` and `mr_lube`.
- `txs.provider_id` is the provider of the current version. `txs.origin_provider_id` is the provider that wrote
  the tx first, and it never changes. `provided_by` and `original_provided_by` in the JSON are their keys.
- The trait set of a provider stays in the code (`TxProviders`), found by `key`. A provider row that the code
  does not know has no traits. The enum `TxProvidedBy` and the Postgres type `tx_provided_by` go away.
- The session gives the provider. Every session is a normal session, so the provider is always `manual`.
- `txs` has no rows in any environment, and no running code writes to it. Step 3 relies on that twice: it adds
  two `NOT NULL` columns with no default, and it drops `provided_by` in the same pass as the switch of the code.
  The commit body says so.

### Owner rule

- The route gets the `Logbook` from `LogbookRepository.findForUser`. Create and list take that `Logbook`, not an
  ID, so they cannot skip the owner check.
- `selectForUser` in `Txs.sq` joins `logbooks` and filters on `logbooks.user_id`. Read, edit and delete use it,
  so another user's tx is 404.
- `TxRepository.find(publicId)` takes no owner, so it goes away (future-plans item 13).

### Create

- A create needs the `Idempotency-Key` header: 1 to 255 printable ASCII characters, with or without quotes. No
  header is 400 `idempotency_key_required`, and a bad value is 400 `idempotency_key_invalid`.
- The server does not store the key yet, and the spec says so. Until item 16, `external_id` is the only guard
  against a second copy.
- `external_id` is unique for one logbook and one origin provider. A repeat is 409 `tx_already_exists` with
  `existing_tx`, and with `deleted: true` when the owner deleted that tx.

### List

- Order: `occurred_at DESC, id DESC`. A soft-deleted tx is not in the list.
- `limit`, `starting_after` and `ending_before` work as for logbooks. The cursor tx must be in the same logbook.
- The cursor read includes a soft-deleted tx, so "Next" still works after the user deletes the last tx of a page.
- `?external_id=` keeps only the txs with that value. SQLDelight has no dynamic SQL, so each of the three page
  queries has a second form with the filter.

### Edit

- Writable: `entry_type`, `amount`, `currency`, `occurred_at`, `title`, `body`, `traits`, `meta`. `external_id`
  and the server fields are `field_read_only`.
- A field that is not sent stays. `null` clears `title` or `body`. A key in `traits` replaces that trait, and
  `null` removes it. `meta` replaces the whole object. An empty object changes nothing.
- The edit reads the row with `FOR UPDATE`, merges the changes, and writes only when a value differs. Two edits at
  the same moment then cannot lose a field, and a repeated `PATCH` leaves `updated_at` as it was.
- An edit that changes a value sets `provider_id` to the provider of the session. `origin_provider_id` stays.
- Until `tx_versions` exists, an edit keeps no copy of the earlier values. Only `manual` can write a tx in this
  pass, so no record of a business is lost.

### Delete

- One `UPDATE` sets `deleted_at` and `deleted_by_user_id`, with `AND deleted_at IS NULL`. A second delete matches
  no row and is 404.
- Every read query has `deleted_at IS NULL`. The `external_id` of a deleted tx stays taken.
- The foreign key of `deleted_by_user_id` has `ON DELETE SET NULL`, so the tx stays deleted when that user is gone.
- Privacy note: a deleted tx stays in the database with its `title`, `body` and `meta`, with no time limit, until
  the purge of future-plans item 28. PIPEDA and GDPR expect a time limit for data that is kept after a delete.

## The commits

### 0. Rebase and plan

- `git fetch origin`, `git rebase origin/main`. Add this file.
- In `planning/1-planning-api.md`: the `meta` limits, the codes `field_invalid` and `meta_too_large`, the output
  rule of `amount`, and the examples with `viscosity` and with string values in `meta`.

### 1. Trait names and checks

- `Traits.kt`: the names of the table above, with a `@SerialName` for each JSON name of more than one word.
  `tire_change.season` is an enum, and `next_service.date` is a `LocalDate`.
- `TxProviders.Manual` gets every trait.
- A strict reader for the traits of a request, next to `TraitBag`. It returns the `TraitBag`, or one error for each
  bad key with `trait_unknown`, `trait_not_allowed` or `trait_invalid`. It decodes, encodes again and compares, so a
  quoted number fails, and it stores the encoded form.
- `LocalDateSerializer` turns a bad `date` into a `SerializationException`.
- The `.comment()` of `txs.payload` shows the new names. `mise run app_db_comments` writes it into
  `V4__create_txs.sql`.
- The trait examples in `planning/0-erd-plan.md` and `docs/arch-decision-record/db-money.md`.
- `TraitsTest`: each JSON name is `snake_case`, and each error code has a case. `SchemaTest` uses the new names.

### 2. The `providers` table

- `V19__create_providers.sql`: the table, the trigger `providers_set_updated_at` and the table comment. `key` is
  unique and matches `^[a-z0-9]+(_[a-z0-9]+)*$`.
- `R__seed_providers.sql`: the three rows, with `ON CONFLICT (key) DO NOTHING`.
- The Exposed table `Providers` in `slices/txs/providers`, added to `AppTables`. `CREATE TABLE providers` in
  `V1__sqldelight_final_schema.sqm`.
- `SchemaTest`: the three rows exist, a second `migrate()` adds none, and the keys match `TxProviders`.

### 3. Provider columns on `txs`

- Check first that `SELECT count(*) FROM txs` is 0 on the dev database.
- `V20__add_txs_provider_ids.sql`: `provider_id` and `origin_provider_id`, both `bigint NOT NULL`, each in its
  own `ALTER TABLE` statement, and both foreign keys to `providers (id)` as `NOT VALID`.
- `V21__validate_txs_provider_fkeys.sql` validates both.
- `V22__drop_txs_provided_by.sql` drops the column, then the type `tx_provided_by`.
- `Txs.sq`: the insert finds the provider by `key`. `selectForUser` replaces `selectByPublicId`, and joins
  `logbooks` and, two times, `providers`.
- `TxRepository.findForUser(userId, publicId)` replaces `find(publicId)`. `create` takes the `Logbook` and reads the
  new tx back through `selectForUser`, so the insert has `RETURNING public_id`.
- `TxProvider` has `key: String`, and `TxProvidedBy` goes away. `Tx` gets `providedBy`, `originalProvidedBy` and
  `logbookPublicId`.
- The mirror, the Exposed columns, both dumps, and `db-sqldelight.md`, where `TxProvidedBy` is the example of an
  enum column.
- `SchemaTest`: a tx of `mr_lube` reads back with both keys, and an insert with an unknown provider key fails.

### 4. The new `txs` columns and indexes

- `V23__add_txs_api_columns.sql`: `title text`, `body text`, `meta jsonb NOT NULL DEFAULT '{}'`,
  `external_id text`, `deleted_at timestamptz` and `deleted_by_user_id bigint`. Each column has its own
  `ALTER TABLE` statement, because `app_db_comments` finds a column by that text.
- The same file adds three constraints as `NOT VALID`: `meta` is an object, `external_id` has 1 to 255
  characters, and the foreign key of `deleted_by_user_id`. `V24__validate_txs_api_constraints.sql` validates them.
- `V25__create_txs_logbook_occurred_idx.sql`: `CREATE INDEX CONCURRENTLY` on
  `(logbook_id, occurred_at DESC, id DESC)`. `V26__drop_txs_logbook_id_occurred_at_idx.sql` drops the old index
  with `DROP INDEX CONCURRENTLY`.
- `V27__create_txs_external_id_key.sql`: `CREATE UNIQUE INDEX CONCURRENTLY` on
  `(logbook_id, external_id, origin_provider_id)`. `external_id` is the second column, so the list filter uses
  the same index.
- `V25`, `V26` and `V27` each have a `.sql.conf` with `executeInTransaction=false`.
- The mirror, the Exposed columns with a `.comment()`, `metaAdapter` and `deleted_atAdapter`, both dumps. `Tx`
  and `NewTx` get `title`, `body`, `meta` and `externalId`.
- `SchemaTest`: the new columns round trip, two providers can use one `external_id` in one logbook, one provider
  cannot, and many txs can have no `external_id`.

### 5. `POST /v1/logbooks/{logbook_id}/txs`

- `Txs.sq`: `insert` with `ON CONFLICT (logbook_id, external_id, origin_provider_id) DO NOTHING RETURNING id`,
  and `selectByExternalId` for the 409. That query reads a deleted tx too.
- `TxRepository.create(logbook, tx)` returns `TxCreateResult.Created` with the new tx, or
  `TxCreateResult.AlreadyExists` with the ID of the tx that already has the `external_id`.
  `retryOnPublicIdCollision("txs_public_id_key")` is around the whole flow.
- `slices/txs/TxRoutes.kt`: `TxResponse`, `Tx.toResponse()`, `Route.logbookTxRoutes(logbooks, txs)`, and the body
  reader that step 8 uses again. `Repositories` gets `txs`.
- `ownLogbook` moves from `TagRoutes.kt` to `LogbookRoutes.kt`, so both slices use it.
- `ProblemType`: `IDEMPOTENCY_KEY_REQUIRED` and `IDEMPOTENCY_KEY_INVALID` (400), `TX_ALREADY_EXISTS` (409).
  `Problem` gets `existing_tx` and `deleted`.
- Spec: `Tx` with no `version` in `required`, `Meta` with the new limits, `field_invalid`, the note that the key
  is not stored yet, the examples, and no `501` on `createTx`.
- `TxRoutesTest`, with no database: each rule of the field table, the header rules and the response shape.
- `TxApiTest`, on Postgres: 201 with the defaults, a full body, a repeated `external_id`, another user's logbook
  is 404, and no session is 401.
- `src/e2eTest/hurl/txs.hurl`: the same cases over HTTP, with `Idempotency-Key: {{newUuid}}`.

### 6. `GET /v1/logbooks/{logbook_id}/txs`

- `Txs.sq`: `selectFirstPage`, `selectPageAfter` and `selectPageBefore`, each with a second form
  `...ByExternalId`, and `selectCursor`, which reads a deleted tx too.
- `TxRepository.listForLogbook(logbook, limit, cursor, externalId)`. Reuse `listParams(IdPrefix.TX)`, `Page`,
  `toListResponse` and `cursorNotInList`.
- The server does not check the length of an `external_id` filter. An empty or long value matches no tx.
- Tests: an empty list, two txs with the same `occurred_at`, pages forward and back, and the filter. A cursor
  from another logbook is `cursor_invalid`, and another user's logbook is 404.

### 7. `GET /v1/txs/{tx_id}`

- `Route.txRoutes(txs)` mounts `/txs/{tx_id}`. It uses `findForUser` from step 3 and
  `pathId("tx_id", IdPrefix.TX)`. No new query.
- Tests: an own tx, another user's tx is 404, and an `lb_` ID is `id_invalid`.

### 8. `PATCH /v1/txs/{tx_id}`

- `Txs.sq`: `selectForUserForUpdate`, with `FOR UPDATE OF txs`, and `update`.
- `TxRepository.update(userId, publicId, changes)` runs in one transaction.
- Spec: `TxUpdate` with the new `meta` and no `minProperties`, the text of `updateTx` with no version yet, and no
  `501`.
- Tests: each rule of "Edit", and a repeated `PATCH` leaves `updated_at`. An edit of a `mr_lube` tx shows
  `provided_by: manual` and `original_provided_by: mr_lube`. A new `occurred_at` moves the tx in the list.

### 9. `DELETE /v1/txs/{tx_id}`

- `Txs.sq`: `softDelete`. `selectForUser` and `selectForUserForUpdate` get `deleted_at IS NULL`. Spec: no `501` on
  `deleteTx`.
- Tests and Hurl: after a delete, `GET` and a second delete are 404, and the list does not have the tx. The tx
  still works as a cursor, and its `external_id` gives 409 with `deleted: true`.

### 10. Result

- Run `mise run test_everything`. Write down the checks that passed and what changed from this plan, as in
  `6-api-impl-secondpass.md`.
- Note in `99-future-plans.md` which items this pass built: 2 and 6, and parts of 5, 13, 15, 16 and 18.

## Result

The third pass is done. A signed-in user can create, list, read, edit and soft-delete the txs of their own
logbooks. The commits are on the branch and are not pushed yet.

### Changes from the first draft

The step text above shows the final design. It changed from the first draft in these places:

- Step 1: `TxProvider.key` came in this step, because the trait reader names the provider in an error detail. The
  reader stores the form that it encodes again, so an explicit `null` inside a trait is not stored.
- Step 2: no `providersAdapter`. SQLDelight adds that parameter only when a query reads a column of `providers` with
  a Kotlin type. The queries of this pass read only `providers.key`, a `String`.
- Step 3: `TxRepository.create` took the `Logbook` in this step, not in step 5, so that it can read the new tx back
  through `selectForUser`. The insert has `RETURNING public_id`.
- Step 4: `Tx.meta` is a `Map<String, String>`. `SchemaTest` also checks that a tx stays deleted when the user who
  deleted it is gone.
- Step 5: `ProblemsTest` checks the exact keys of a problem, so it shows that the problem JSON did not change when
  `explicitNulls = false` went away. The spec text of the `Idempotency-Key` parameter and of `Amount` changed too.
- Step 6: the page queries got `deleted_at IS NULL` in this step. `selectForUser` got it in step 9.
- Step 8: an empty object is an edit that changes nothing, and the spec drops `minProperties: 1` from `TxUpdate`.
  No error code fits an empty edit. A `null` trait key that the tx does not have removes nothing and is not an error.

The open questions of the handoff have these answers:

- SQLDelight 2.4.1 parses a bare column named `key`.
- The dev database had 0 rows in `txs` before step 3.
- Hurl 8.1.0 has `{{newUuid}}`.
- SQLDelight gives `provider_key: String` to the insert with the provider subquery.
- `Unit.serializer()` decodes `{}` in a strict `Json`, and rejects an object with a field.

### Checks that passed

On 2026-12-10, after step 9, in an AI session:

- `mise run test_unit`: 162 tests passed, and none were skipped.
- `mise run lint_only`, with Redocly on the spec.
- `mise run test_hurl` against `mise run app_dev_onlocal_fs`: 5 files and 110 requests. `txs.hurl` makes 37 of them.
- `mise run app_db_comments` applied `V19` to `V27` and the seed to the dev database, and
  `mise run app_db_dump_schema dev` matched `db/test_schema.sql`.
- `intellij` `lint_files` found no errors in the changed Kotlin files.
- Each mise task ran in a Rex pane beside the session, and the pane closed when the task ended.

`mise run test_everything` passed after these checks, in a Rex pane. Every step passed: lint, compile, 162 unit
tests, 8 e2e tests, no skipped tests, the image build, and `catchall_image_smoke`, which ran the 110 Hurl requests
against the image.

### Next

- Stored idempotency keys and the replay (future-plans item 16), then `tx_versions` and `version` (item 18).
- Outbox events for tx writes wait for the outbox table (item 7).
- `GET /v1/providers` and `GET /v1/traits` (item 19), and kiosk sessions with their own provider (item 23).
- The purge of soft-deleted txs (item 28), for the privacy note in "Delete".

## Code to reuse

- `RequestBody`, `receiveRequestBody` and `pathId` in `api/Requests.kt`
- `listParams`, `toListResponse` and `cursorNotInList` in `api/Lists.kt`
- `ProblemException` and `respondProblem` in `api/response/Problem.kt`
- `retryOnPublicIdCollision` in `db/Constraints.kt`, `io` and `inTransaction` in `db/Transactions.kt`
- `LogbookRepository.findForUser` for every logbook in a path
- `Money` in `slices/txs/Tx.kt` for the amount and currency rules
- `apiTestModule`, `cookieClient` and `devLogin` in `testing/ApiTestModule.kt`
- `routeTestModule`, `signedInAs` and `sendJson` in `testing/RouteTestModule.kt`

## Checks for each commit

- `intellij` `lint_files` on the changed Kotlin files
- `mise run lint_only`, which also runs Redocly on the spec
- `mise run test_unit`
- `mise run test_hurl` against `mise run app_dev_onlocal_fs`
- After a migration: `mise run app_db_comments`, then `mise run app_db_dump_schema dev`. Commit both dumps
- After step 9: `mise run test_everything`
