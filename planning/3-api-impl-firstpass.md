# API implementation: first pass

## The steps in short

1. Write this plan down first, and tick off each step as it lands.
2. Make each commit one small, working change: code, tests, spec update and a clean `mise run lint_only`.
3. Fix the migration tooling before adding any index, so new indexes follow the zero-downtime ADR.
4. Add only the schema that these endpoints need: `logbooks.is_default` and the index for the logbook list.
5. Give every logbook its public `lb_` ID, and accept only the exact form that the API sends.
6. Send every error in one `problem+json` shape, and list all bad fields in one response.
7. Parse request bodies strictly, so an unknown or misspelled field fails at once.
8. Fake the login with a dev-only route that sets the real session cookie. Google login later replaces only that route.
9. Put each real handler behind one auth check. A caller with no session gets 401.
10. Find a logbook only through its owner, so another user's logbook is always 404.
11. Build create first, so the later endpoints have data to work on.
12. Then build the list, with cursor pages, newest first.
13. Then build rename (`PATCH`), and stop there.
14. Move each route out of the stubs when it becomes real, and remove its 501 from the spec.
15. Test each endpoint over HTTP against a real Postgres, the same way the front-end calls it.
16. Leave outbox events, idempotency keys, rate limits and the real Google login for later passes.

## Scope

In this pass:

- `POST /dev/login`, only in dev and test
- `POST /v1/logbooks` (`createLogbook`)
- `GET /v1/logbooks` (`listLogbooks`)
- `PATCH /v1/logbooks/{logbook_id}` (`updateLogbook`)
- The groundwork that these three need

Not in this pass. Each item keeps its place in `planning/99-future-plans.md`:

- `GET` and `DELETE` on one logbook, `/v1/me`, txs, providers and traits
- Outbox events (item 7). Logbook writes add them when the outbox table exists
- The `Idempotency-Key` on `POST /v1/logbooks`. The header is accepted and not stored yet
- The 64 KB body limit, rate limits, CORS and the `Origin` check
- Google login and session hardening (items 8 and 9)

## Status

- [x] 0. Add this plan
- [x] 1. Flyway lock setting for index migrations
- [x] 2. `logbooks.is_default` and the list index
- [x] 3. Prefixed `lb_` IDs with a strict parse
- [x] 4. Problem errors and strict request parsing
- [x] 5. Dev login and the session auth check
- [x] 6. `POST /v1/logbooks`
- [x] 7. `GET /v1/logbooks`
- [x] 8. `PATCH /v1/logbooks/{logbook_id}`

## Result

The first pass is done. A signed-in user can create, list and rename logbooks. The commits are on the branch and are
not pushed yet.

### Changes from the first draft

The step text below shows the final design. It changed from the first draft in four places:

- Step 2: `V8` and `V9` each build one index, so a failed build cannot leave a migration half done.
- Step 5: dev login takes the query parameter `?user=`, not a JSON body.
- Step 7: an error in a query parameter has the `pointer` `?limit` or `?starting_after`. The spec text for `pointer`
  says so.
- Step 6: a name that is only spaces is `name_invalid`.

### Checks that passed

A developer ran `mise run app_services_only` and `mise run test_everything` in a terminal on 2026-12-06. Every step
passed, including `catchall_image_smoke`. The test results show 56 unit tests and 8 e2e tests passed, and none were
skipped.

### Hurl tests

The manual curl check became the `test_hurl` task, so it runs the same way each time:

- `src/e2eTest/hurl/*.hurl` make 24 requests against a running app on `127.0.0.1:8080`, with the session cookie
  that `POST /dev/login` sets.
- Each run signs in as new dev users named `hurl-<epoch seconds>`, so each run starts with no logbooks. The users
  and their logbooks stay in the dev database.
- `catchall_image_smoke` runs `test_hurl` against the app image, so `test_everything` runs the Hurl tests too. The
  image runs with `APP_KTOR_ENV=dev`, where dev login is on.
- On 2026-12-06 `test_hurl` passed against `mise run app_dev` and in `catchall_image_smoke`. A copy with one assert
  turned round failed, so the asserts do check the responses.
- `intellij` `lint_files` did not run in this pass. `catchall_compile` and `ktfmt` did the same job.

### Known problem: `go-vet` in a shell where Homebrew Go comes first

`lint_only` runs `go vet` on `bin/osx-setup-docker.go`. In a shell where `/opt/homebrew/bin` comes before the mise
Go in `PATH`, `go` is Homebrew's `go1.27.4`, but mise sets `GOROOT` to its own `go1.26.5`. `go vet` then fails with
`compile: version "go1.26.5" does not match go tool version "go1.27.4"`. On 2026-12-06 this happened once, and later
runs passed. The code is not at fault: `go vet` passes with the mise Go.

### Next

The rest of the logbook endpoints are `GET` and `DELETE` on one logbook. `planning/99-future-plans.md` puts the
outbox table (item 7) and the Google login (items 8 to 12) before the logbook endpoints (item 14). This pass used the
dev login and skipped the outbox, so the next pass must choose which of those to build first.

## The commits

### 1. Flyway lock setting

- Set `flyway.postgresql.transactional.lock=false` in `db/Migrations.kt`, and in the `app_db_comments` and
  `docs_erd` tasks in `mise.toml`.
- Add the setting to `docs/arch-decision-record/db-zero-downtime.md`.
- Why first: a `CREATE INDEX CONCURRENTLY` migration hangs without it. Step 2 has one.

### 2. Schema for logbooks

- `V7__add_logbooks_is_default.sql`: `is_default boolean NOT NULL DEFAULT false`, with a column comment.
- One index for each migration. Each has a `.sql.conf` that sets `executeInTransaction=false`. A failed concurrent
  build then leaves no half-done migration:
  - `V8`: `CREATE UNIQUE INDEX CONCURRENTLY logbooks_one_default_per_user ON logbooks (user_id) WHERE is_default`
  - `V9`: `CREATE INDEX CONCURRENTLY logbooks_user_created_idx ON logbooks (user_id, created_at DESC, id DESC)`
- Add `isDefault` to `Logbooks` and `Logbook` in `logbooks/Logbook.kt`.
- `SchemaTest`: one user cannot have two default logbooks. Keep the column comments in step with the code, as
  `columnCommentStatements` expects.

### 3. Prefixed IDs

- Extend `db/PublicId.kt` with a prefix per resource: `usr_`, `lb_`, `tx_`, `prv_`. Only `lb_` is used in this pass.
- A strict parse for API input: the text must have the right prefix and be the exact form that `encode()` makes.
  Lower case, `O`, `I` and `L` fail. Today `PublicId.decode` accepts them, and the database code can keep that.
- `PublicId.parseApiId` returns `null` for a bad ID. Step 4 turns that into 400 `id_invalid`.
- `PublicIdTest` covers the prefix, the wrong prefix and each non-canonical spelling.

### 4. Problem errors and strict request parsing

- `plugins/Http.kt`: `StatusPages` sends every error through `respondProblem` in `plugins/Problem.kt`.
  `ErrorResponse` goes away. Unknown paths stay 404 `not_found`, and a wrong method is 405 `method_not_allowed`.
- `Problem` gets an optional `errors` list of `{ code, detail, pointer }`.
- A small request reader for JSON bodies:
  - not `application/json`: 415 `media_type_unsupported`
  - not a JSON object: 400 `body_invalid`
  - collects every field error and then sends one 400 `validation_failed`, with `field_unknown`, `field_required`,
    `too_long` and the other codes in `1-planning-api.md`
- It reads the body as a `JsonObject` and checks each key, so it can give a JSON Pointer for every bad field.
  `AppJson` stays lenient for reading stored JSON.
- Tests for each error code with a minimal test module, in the style of `OpenApiRoutesTest.apiModule`.

### 5. Dev login and the session auth check

- Add `ktor-server-auth` to `gradle/libs.versions.toml` and `build.gradle.kts`.
- `plugins/Authentication.kt`: a `session<UserSession>("session")` provider. The challenge sends 401
  `unauthenticated` as a problem. A handler reads the user ID from the principal.
- Config: `[auth] dev_login_enabled = "${APP_AUTH_DEV_LOGIN:-false}"`. It is `true` only in `application-dev.toml`
  and `application-test.toml`. Add the setting to `AppConfig` and the env var to
  `gradle/run-env.allowlist`. `AppConfig.load` stops in staging and prod when the key is on.
- `POST /dev/login` exists only when the key is on. The optional query parameter `?user=alice` picks a dev user, and
  the default is `dev`. The route finds the user by the `google_subject` `dev:<user>`, or creates the user. It sets
  `UserSession(userId)` and returns 204. Two dev users let a test check that one user cannot see the other's logbook.
- `/dev/login` is not under `/v1` and is not in the spec. `OpenApiRoutesTest` must still pass:
  - its test module does not turn on dev login
  - routes inside `authenticate { }` get an extra selector, so the test builds each path from the path selectors only
- A test: dev login is on in dev and test, and off in staging and prod. It follows the docs test in
  `OpenApiRoutesTest`.
- Stubs that are not real yet stay outside `authenticate`. They still return 501.

### 6. `POST /v1/logbooks`

- `logbooks/LogbookRoutes.kt` with `Route.logbookRoutes(repository)`. `configureRouting` mounts it inside
  `authenticate("session")`, and the stub for this operation goes away.
- The body is `{ "name": "..." }`. Name rules: `field_required`, `name_invalid` when empty, `too_long` over 100.
- `LogbookRepository.create` sets `is_default` when the user has no default yet: `NOT EXISTS (...)` in the insert.
  Two creates at the same moment can both see no default. The unique index then rejects one, and the insert runs
  once more, in the same way as `retryOnPublicIdCollision` in `db/Constraints.kt`.
- The response is 201 with the `Logbook` JSON of the spec: `id` (`lb_...`), `object`, `name`, `is_default`,
  `created_at` and `updated_at` in UTC with `Z`. A `LogbookResponse` DTO keeps the API shape apart from the row.
- Remove the `501` response from `createLogbook` in the spec.
- `LogbookApiTest` with Testcontainers Postgres:
  - no session gives 401
  - the first logbook is the default, and the second is not
  - an unknown field and a long name give 400 with `errors`

### 7. `GET /v1/logbooks`

- Query parameters: `limit` (1 to 100, default 25), `starting_after`, `ending_before`.
- Order: `created_at DESC, id DESC`. The repository reads `limit + 1` rows to know `has_more`.
- The cursor row is read through the owner. A cursor from another user's list, a bad cursor, or both cursors at once
  is 400 `cursor_invalid`. A bad `limit` is `limit_invalid`.
- The `pointer` of a query parameter error is `?limit` or `?starting_after`. The spec text for `pointer` says so.
- `ending_before` reads in the opposite order and turns the page round, so the page is still newest first.
- The response is `{ "object": "list", "data": [...], "has_more": ... }`.
- Remove the `501` from `listLogbooks` in the spec.
- Tests: an empty list, paging forward and back across three pages, two logbooks with the same `created_at`, and
  another user's logbooks that never show.

### 8. `PATCH /v1/logbooks/{logbook_id}`

- Change `LogbookRepository.find` to `findForUser(userId, publicId)` (future-plans item 13), so a lookup without the
  owner cannot be written.
- `LogbookRepository.rename(userId, publicId, name)` updates by owner and ID together.
- A bad ID is 400 `id_invalid`. A logbook that does not exist or belongs to another user is 404 `not_found`.
- `is_default` and every other field except `name` is `field_read_only`.
- A `PATCH` that does not change the name writes nothing and returns the logbook as it is.
- The response is 200 with the logbook. Remove the `501` from `updateLogbook` in the spec.
- Tests: a rename, another user's logbook gives 404, a wrong prefix gives `id_invalid`, and the same name twice
  leaves `updated_at` as it was.

## Files that change

- `src/main/kotlin/com/andxyz/logbook/plugins/`: `Http.kt`, `Problem.kt`, `Routing.kt`, `ApiV1Stubs.kt`, a new
  `Authentication.kt` and a new dev login route
- `src/main/kotlin/com/andxyz/logbook/logbooks/`: `Logbook.kt`, `LogbookRepository.kt`, a new `LogbookRoutes.kt`
- `src/main/kotlin/com/andxyz/logbook/db/PublicId.kt`, `db/Migrations.kt`
- `src/main/kotlin/com/andxyz/logbook/config/AppConfig.kt` and the `application-*.toml` files
- `src/main/resources/db/migration/V7__...` to `V9__...`
- `src/main/resources/openapi/documentation.yaml`: the removed `501` responses and the `pointer` text
- `src/test/kotlin/com/andxyz/logbook/`: `OpenApiRoutesTest.kt`, `SchemaTest.kt`, `db/PublicIdTest.kt`, a new
  `logbooks/LogbookApiTest.kt`

## Code to reuse

- `respondProblem` in `plugins/Problem.kt` for every error
- `retryOnPublicIdCollision` and `isUniqueViolation` in `db/Constraints.kt` for the default-logbook race
- `UserSession` and the session store in `plugins/Sessions.kt`. The test store is `memory`
- `UserRepository.findByGoogleSubject` and `create` for the dev login
- `testPostgres()` and `migratedDatabase()` from the test fixtures, in the same way as `SchemaTest`

## Checks for each commit

- `mise run lint_only`, which also runs Redocly on the spec
- `mise run test_unit`
- `intellij` `lint_files` on the changed Kotlin files
- After step 8: `mise run test_everything`
- `mise run test_hurl` against `mise run app_dev`. It runs the Hurl files in `src/e2eTest/hurl`: the calls that a
  front-end makes, from dev login to create, list and rename, with the error cases and a second user
