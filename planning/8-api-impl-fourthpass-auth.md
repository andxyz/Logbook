# API implementation: fourth pass, auth

## The steps in short

1. Start from the latest `main`. Write this plan before any code, and tick off each step as it lands.
2. Make each commit one working change: `.sq` query, route, spec, Kotlin test, Hurl test, clean `lint_only`.
3. Accept two credentials: a browser sends the session cookie, and every other client sends a bearer token.
4. Let the browser enforce the host-only cookie: name it `__Host-LOGBOOK_SESSION` and mark it `Secure`.
5. Make the token an opaque random secret, not a JWT. The API issues and checks it, so a signature adds nothing.
6. Store only the SHA-256 hash and the last 4 characters. The API shows the token text one time, at the create.
7. Give each token an end date that the caller picks: 90 days by default, and 365 days at most.
8. Put every SQL statement in `ApiTokens.sq`. Kotlin code writes no SQL.
9. Add the `api_tokens` table in one schema step: migration, mirror, Exposed comments and both dumps.
10. Build create first, so the later steps have a token to work with.
11. Then accept the token with one provider: an `Authorization` header decides alone, and the cookie is not read.
12. Give both credentials one principal, so a handler reads the user the same way for both.
13. Send one 401 for every failure: the `unauthenticated` problem with a `WWW-Authenticate: Bearer` header.
14. Let only the cookie manage tokens. A token on those routes gets 403, so a leaked token cannot make a new one.
15. Then build list and revoke. A revoke deletes the row, so the token fails on the next request.
16. Write the kind of credential and the token ID to the request log, so a leak can be traced after a revoke.
17. Add `bearerAuth` to the spec next to `cookieAuth`, with a short text on how to authenticate.
18. Grow one Hurl file with each step: no credential, a token, a revoked token and a second user.
19. Correct the older planning docs: one host serves the pages and the API, so the API needs no CORS.
20. Leave the `Origin` check, the Google login, kiosk tokens, `last_used_at` and rate limits for later passes.

## Context

Every real `/v1` route is inside `authenticate("session")` today. Only a browser with the `LOGBOOK_SESSION` cookie can
call the API. A script, and later a kiosk or an app, has no cookie and needs a bearer token.

The front-end will be several SvelteKit apps that the Kotlin backend serves. Every app and `/v1` are under one host
name. A host-only cookie reaches the API, one login covers all the apps, and the API needs no CORS.

A staff developer, a security developer and a product engineer reviewed the first draft. This text has their fixes.

## Scope

In this pass:

- The session cookie becomes `__Host-LOGBOOK_SESSION` with `Secure`
- The `api_tokens` table
- `POST /v1/api_tokens` (`createApiToken`), `GET /v1/api_tokens` (`listApiTokens`) and
  `DELETE /v1/api_tokens/{api_token_id}` (`deleteApiToken`), with the cookie only
- Every real `/v1` route that takes the cookie today also takes a token
- The older planning docs say one host, not `app.logbook.com` and `api.logbook.com`

Not in this pass:

- The `Origin` check for cookie writes (future-plans item 10). It stays needed. Today a write from another site
  fails, because the body must be `application/json` and the app answers no preflight
- The rest of session hardening (item 9): a new session ID at each login, an absolute lifetime, the user-row check
- The Google login and the logout (item 8). `/dev/login` stays the only login, and staging and prod refuse it. So
  no token can exist there before the Google login ships
- A recent-login check on the token create. It comes with the Google login
- A kiosk token that is bound to a provider and one logbook (item 23). A token of this pass acts as its user
- `last_used_at`, a limit on tokens per user, rate limits (items 12 and 24) and outbox events (item 7)

## Status

- [x] 0. Rebase on `origin/main`, add this plan
- [x] 1. The host-only session cookie
- [x] 2. The `api_tokens` table
- [x] 3. `POST /v1/api_tokens`
- [x] 4. The API accepts a token or the cookie
- [x] 5. `GET /v1/api_tokens` and `DELETE /v1/api_tokens/{api_token_id}`
- [x] 6. The one-host planning docs and the result section, after `mise run test_everything` passes

## Design

### Two credentials

| Credential     | Who sends it                 | Where the server keeps it        | It ends                          |
|----------------|------------------------------|----------------------------------|----------------------------------|
| Session cookie | A SvelteKit app in a browser | Redis, by session ID             | 8 hours after the login          |
| API token      | A script, later a kiosk      | Postgres `api_tokens`, as a hash | At `expires_at`, or at a revoke  |

- A request with an `Authorization` header is a token request. The server does not read the cookie for it. A
  request with no such header is a cookie request.
- So a wrong, expired or revoked token is always a 401, also when the request has a good cookie. A token that
  fails can never get the rights of a session.
- A token acts as its user. It has the rights of a normal session, and it writes txs as the provider `manual`.
- Both credentials give the principal `Caller(userId, method, apiTokenId)`. `call.userId` reads it, so no handler
  changes.
- The three token routes need a session. A token on them gets 403 `session_scope`, so a leaked token cannot make a
  second token or revoke one. The check is one call in each route, not the place of the route in `Routing.kt`.
- A token keeps working after the session that made it ends.

### The session cookie

`Set-Cookie: __Host-LOGBOOK_SESSION=<id>; Max-Age=28800; Path=/; Secure; HttpOnly; SameSite=lax`

- A cookie with no `Domain` attribute is host-only: the browser sends it only to the host that set it. The cookie
  has no `Domain` today.
- A browser drops a `__Host-` cookie that is not `Secure`, has a `Domain` or has another path than `/`. Another
  site under the same domain then cannot plant a session cookie.
- We do not add a config key that turns `Secure` off, as future-plans item 9 said. Every local caller uses TLS: the
  browser calls `https://app.logbook.localhost` and Hurl calls `https://api.logbook.localhost` through nginx, and
  the Kotlin tests use the HTTPS connector of the Ktor test engine. Ktor 3.6.2 writes a `Secure` cookie on a plain
  HTTP connection without a check, so the app behind nginx needs no change.
- `SameSite` stays `lax`. With `Strict`, a user who follows a link from another site looks signed out.
- The new name signs every developer out one time. A browser on plain `http://127.0.0.1:8080` can drop the cookie,
  so a developer uses `https://app.logbook.localhost`.

### The token

`logbook_pat_` and then 64 hex characters: 32 bytes from `SecureRandom`, 76 characters in all.

- The token is opaque, not a JWT. The API is the issuer and the only verifier, so it reads its own table in each
  case. A JWT cannot be revoked before it expires without that same read, and it adds a library and a signing key.
- The prefix lets a person and a secret scanner see what the string is. It cannot be read as an ID such as `lb_...`.
  A later kind of token can get its own prefix.
- The server stores `sha256(token)` as 64 hex characters, and the last 4 characters of the token. A token has 256
  random bits, so a plain hash is enough and needs no salt. A copy of the database holds no token that works.
- The check: a header that is not `Bearer` and one token, or a token with the wrong prefix, length or characters,
  fails with no database read. Any other token is one read by `token_hash`, with `expires_at > now()` in the query.
- A database error in that read is a 500, never a 401. A 401 tells a script that its token is dead.
- The server reads the raw header and writes nothing from it to a log.

### API token JSON

```json
{
  "id": "tok_7Q2M9X4K1B8ZP",
  "object": "api_token",
  "name": "Home script",
  "token_hint": "9f2c",
  "expires_at": "2027-03-12T14:02:11Z",
  "created_at": "2026-12-12T14:02:11Z"
}
```

- The create response has one more field, `"token": "logbook_pat_..."`, and the header `Cache-Control: no-store`.
  No later response has the token text.
- `token_hint` is the last 4 characters. A user who finds a leaked token can then find its row and revoke only it.
- The JSON has no `updated_at`, because a token never changes.
- The create takes no `Idempotency-Key`, and a retry makes a second token. A stored replay would keep the token
  text in the database.
- Two tokens of one user can have the same name.
- A delete returns `{ "id": "tok_...", "object": "api_token", "deleted": true }`.
- The list sorts by `created_at DESC, id DESC`, with the cursors of the other lists. It includes expired tokens,
  so a user can see why a token stopped.

### Fields of a create

| Field        | Rule                                                              | Error codes                |
|--------------|-------------------------------------------------------------------|----------------------------|
| `name`       | Required. 1 to 100 characters, and not only spaces                | `name_invalid`, `too_long` |
| `expires_at` | RFC 3339 with an offset. In the future, and at most 365 days away | `expires_at_invalid`       |

- With no `expires_at`, the token ends 90 days after the create. A `null` is `expires_at_invalid`.
- The two lifetimes are constants in `ApiTokenRoutes.kt`, like the list limits in `api/Lists.kt`. The spec states
  both, so a config key could make the spec wrong.
- `id`, `object`, `token`, `token_hint` and `created_at` are `field_read_only`. Any other field is `field_unknown`.

### The `api_tokens` table

- Columns: `id`, `public_id`, `user_id`, `name`, `token_hash`, `token_last4`, `expires_at`, `created_at`,
  `updated_at`.
- `user_id` has `ON DELETE CASCADE`, so a deleted user leaves no token.
- `token_hash` is `text`, unique, with a check on `^[0-9a-f]{64}$`. `token_last4` has a check on `^[0-9a-f]{4}$`.
  `name` has a check on 1 to 100 characters.
- The index `api_tokens_user_created_idx` on `(user_id, created_at DESC, id DESC)` serves the list and the cascade.
- The table, its constraints and its index are in one migration, as in `V19__create_providers.sql`. The table is new
  and empty, so `NOT VALID` and `CONCURRENTLY` gain nothing. The file starts with `SET lock_timeout = '5s'`, because
  the foreign key takes a short lock on `users`.
- A revoke deletes the row. No column marks a token as revoked.
- Privacy note: an expired token stays in the table, with the name that the user typed, until the user deletes it.
  PIPEDA and GDPR expect a time limit for data that is kept. A later pass can purge expired rows.

### One 401 and one 403

| Status | `code`            | Title                                     | When                                     |
|--------|-------------------|-------------------------------------------|------------------------------------------|
| 401    | `unauthenticated` | Authentication is required                | No credential, or one that is not valid  |
| 403    | `session_scope`   | This credential may not use the operation | A token on one of the three token routes |

- Every 401 has `WWW-Authenticate: Bearer realm="logbook"`. A token request that fails also has
  `error="invalid_token"` in that header (RFC 6750, section 3), and the `detail` "The API token is not valid or has
  expired".
- An unknown, expired or revoked token gives the same 401. The response does not say which.
- The title of `unauthenticated` was "Sign in first". A script cannot sign in.
- One provider does both checks: `provider(CALLER_AUTH) { authenticate { } }`. We do not use Ktor's `bearer` and
  `session` providers as a pair. With a pair, Ktor tries the cookie after a token fails, and the `bearer` provider
  sends a 401 with no body.
- Each path of the provider that fails sets a challenge that sends the problem. Without a challenge, Ktor runs the
  handler with no caller. The getter `call.userId` still throws `unauthenticated` then.

### The request log

- The access log line of a request gets `auth.method` (`session` or `token`) and, for a token, `auth.api_token_id`
  with the `tok_...` ID.
- A create and a revoke each write one log line with `api_token.id` and `user.id`.
- A revoke deletes the row, so these lines are the only record of what a leaked token did. They hold IDs and never
  the token text.

## The commits

### 0. Rebase and plan

- `git fetch origin`, `git rebase origin/main`. Add this file.

### 1. The host-only session cookie

- `plugins/Sessions.kt`: the name `__Host-LOGBOOK_SESSION` in a constant, and `cookie.secure = true`.
- `testing/ApiTestModule.kt`: `cookieClient()` sends each request to `https://localhost`. The Ktor client sends a
  `Secure` cookie only on an https URL.
- Spec: the `name` of `cookieAuth`, and the cookie text in `dev-login.yaml`.
- `DevLoginTest`: the `Set-Cookie` of a login has the name, `Secure`, `HttpOnly`, `Path=/`, `SameSite=lax` and no
  `Domain`. `dev-login.hurl` asserts the same attributes.
- `99-future-plans.md` item 9: the first point is built, with no config key.

### 2. The `api_tokens` table

- `V28__create_api_tokens.sql`: the table, the index, the trigger `api_tokens_set_updated_at` and the table comment.
  Each column is on its own line and `);` starts a line, because `app_db_comments` finds a column by that text.
- `CREATE TABLE api_tokens` in `V1__sqldelight_final_schema.sqm`, with the columns in the same order.
- The Exposed table `ApiTokens` in `slices/apitokens/ApiToken.kt`, with a `.comment()` on each column, added to
  `AppTables` in `db/Migrations.kt`. Then `mise run app_db_comments` and both dumps.
- `SchemaTest`: a row reads back, a second row with the same hash fails, a bad hash or an empty name fails, and a
  deleted user leaves no token.

### 3. `POST /v1/api_tokens`

- `ApiTokens.sq`: `insert` with `RETURNING *`. `db/Adapters.kt` gets the adapter of the new table.
- `ApiToken.kt`: `ApiToken`, the token generator, and one function that gives the hash of a token text, or null for
  a wrong prefix, length or characters. `IssuedApiToken` and the create response hide the token in `toString()`. `ApiTokenRepository.create(userId, name, expiresAt)` returns the `ApiToken` and the
  token text, inside `retryOnPublicIdCollision("api_tokens_public_id_key")`.
- `IdPrefix.API_TOKEN` with `tok_`. `Repositories` gets `apiTokens`.
- `ApiTokenRoutes.kt`: `Route.apiTokenRoutes(apiTokens)` with the create and the log line. `Routing.kt` mounts it
  inside the `authenticate(SESSION_AUTH)` block.
- The timestamp reader of `occurred_at` moves from `TxRoutes.kt` to `RequestBody` in `api/Requests.kt`, with the
  field name and the error code as parameters.
- Spec: the tag `API tokens`, `ApiToken`, `ApiTokenId`, `ApiTokenCreate`, `ApiTokenCreated`, `createApiToken` with
  no `Idempotency-Key` parameter, and `expires_at_invalid` in the list of codes.
- `1-planning-api.md`: `tok_` in the ID table, the endpoint table, the code, and the token create as the exception
  to "optional on every other POST". The same exception in `idempotency-keys.md`.
- `ApiTokenRoutesTest`, with no database: each rule of the field table. `ApiTokenApiTest`, on Postgres: 201 with
  the default end date, the stored row has the hash and not the token, and no session is 401.
- `src/e2eTest/hurl/api-tokens.hurl`: the same cases over HTTP.

### 4. The API accepts a token or the cookie

- `ApiTokens.sq`: `selectCallerByTokenHash` returns `public_id` and `user_id`. `ApiTokenRepository.findCaller(token)`
  returns a `Caller` or null.
- `config/AuthenticationConfig.kt`: `CALLER_AUTH` replaces `SESSION_AUTH`. It gets `Caller`, `AuthMethod`, the
  provider and `call.requireSession()`. `configureAuthentication(findTokenCaller)` takes the lookup as a function of
  the type `suspend (String) -> Caller?`.
- `Problem.kt`: `SESSION_SCOPE`, the new title of `UNAUTHENTICATED`, and the `WWW-Authenticate` header on a 401.
- `Routing.kt`: one `authenticate(CALLER_AUTH)` block. The token routes call `requireSession()`. `Application.module`
  makes `Repositories` before the authentication.
- `plugins/Monitoring.kt`: the two `auth.*` fields.
- `apiTestModule`, `routeTestModule`, `OpenApiRoutesTest` and `DevLoginTest` use `CALLER_AUTH`. `routeTestModule`
  takes the lookup, with `{ null }` as the default.
- Spec: the scheme `bearerAuth`. The top `security` has two entries, one for each scheme. One entry with both
  schemes would mean that a request needs both. `cookieAuth` only is on the token operations, the logout and
  `deleteMe`, which needs a recent login. The `Unauthenticated` response gets the header and its new text, and
  `Forbidden` gets the new meaning of `session_scope`.
- Spec: a part "Authentication" in the description. It has the header, a `curl` example, the two lifetimes, the
  fact that the token text shows one time, and the fact that `tok_...` is the ID and not the token.
- `1-planning-api.md`: the section "Sessions" and the 401 and 403 rows of the code table.
- `AuthenticationTest`, with no database and a fake lookup, so it runs without Docker:
  - no credential is 401 with no `error`
  - a good token is 200 as its user
  - an unknown token is 401 with `invalid_token`
  - a good token with the cookie of another user acts as the user of the token
  - a wrong token with a good cookie is 401
  - a token with no `Bearer`, and a `Basic` header, are 401
  - a lookup that throws is 500
  - a good token on `POST /v1/api_tokens` is 403
- `ApiTokenApiTest`, on Postgres: a new token reads the logbooks of its user, an expired token is 401, and another
  user's logbook is 404.
- Hurl sends the cookie of the last login with each request. The Hurl test signs in as a second user, sends the
  token of the first user, and gets the logbooks of the first user.

### 5. `GET /v1/api_tokens` and `DELETE /v1/api_tokens/{api_token_id}`

- `ApiTokens.sq`: `selectForUser`, the three page queries in the form of `Logbooks.sq`, and `deleteForUser`, which
  returns the row count.
- `ApiTokenRepository.list(userId, limit, cursor)` and `delete(userId, publicId)`. Both routes, with
  `listParams(IdPrefix.API_TOKEN)`, `pathId("api_token_id", IdPrefix.API_TOKEN)` and the log line of the revoke.
- Spec: `listApiTokens`, `deleteApiToken`, `ApiTokenList`, `DeletedApiToken` and the `ApiTokenId` parameter.
- Tests and Hurl: the list has `token_hint`, no `token` field and no token of another user. After a delete, the
  token gives 401 and a second delete gives 404. Another user's token is 404. A token on the list and on the delete
  is 403.

### 6. Planning docs and result

- `1-planning-api.md`: one note at the top that one host serves the pages and the API. The rows "Normal" of the
  session table and `origin_not_allowed` of the code table say "the front-end", not another host.
- `idempotency-keys.md`: the front-end is on the same origin, so it reads `Retry-After` with no CORS header.
- `99-future-plans.md`:
  - item 10 has no CORS and no `allowed_origin` key. The `Origin` check stays
  - item 8 ships with a new session ID at each login and a recent-login check on the token create
  - item 9 gets HSTS and a refusal of `/v1` on port 80, where a script sends its token in clear text
  - item 11 reserves the slugs `health`, `openapi`, `swagger`, `dev` and `v1`, because pages share the host
  - item 23 can build its kiosk token on `api_tokens`
- Run `mise run test_everything`. Write down the checks that passed and what changed from this plan, as in
  `7-api-impl-thirdpass-txs.md`.

## Result

The fourth pass is done. A browser sends the `__Host-LOGBOOK_SESSION` cookie, and a script sends a bearer API token.
A signed-in user creates, lists and revokes tokens. The commits are on the branch and are not pushed yet.

### Changes from the first draft

The step text above shows the final design. It changed from the first draft in these places:

- Step 2: `app_db_comments` puts a blank line between the `COMMENT ON COLUMN` lines that it appends. They were
  removed by hand, as in the other migrations. A second `app_db_comments` run repaired the checksum of `V28` in the
  dev database.
- Step 3: `ApiTokenText.hashOf` also refuses a token that is not lowercase hex after the prefix. `IssuedApiToken` and
  `ApiTokenCreatedResponse` hide the token in `toString()`. The two lifetimes are `Duration` values, so they are
  `val`, not `const val`.
- Step 4: `call.caller` gives the whole `Caller`, and `call.userId` reads it. `respondProblem` adds the plain
  `WWW-Authenticate` header to every `unauthenticated`. The provider sets the `invalid_token` header first, so the
  plain one does not replace it. `AuthenticationTest` also checks a session alone and a lowercase `bearer`.
- Step 4: a log line that a handler writes has no `auth.*` field. `CallLogging` sets the MDC of the `Call` phase
  before the route runs the authentication. It reads the MDC again for the access log line, so that line has them.
  The create and revoke lines name the token ID and the user ID themselves.
- Step 4: the row `session_scope` in `1-planning-api.md` names an API token and a kiosk session, because item 23
  still plans the kiosk use.
- Step 5: `deleteForUser` returns the row count. The revoke takes the `tok_...` ID from the path, so it needs no
  `RETURNING`.
- Step 6: `1-planning-api.md` has one note at the top that the old host names mean one host. The front-end routes
  below it keep `app.logbook.com`, which a later pass can rename.

The open questions of the first draft have these answers:

- A test client with `https://localhost` reaches the app in `testApplication`.
- `CallLogging` reads the `auth.*` fields for the access log line, after the authentication. See step 4 above.
- Hurl 8.1.0 asserts a cookie attribute in the form `cookie "__Host-LOGBOOK_SESSION[Secure]" exists`.
- SQLDelight names the row class of `api_tokens` as `Api_tokens`.

### Checks that passed

On 2026-12-13, after step 5, in an AI session:

- `mise run test_unit`: 180 tests passed, and none were skipped.
- `mise run lint_only`, with Redocly on the spec.
- `mise run test_hurl` against `mise run app_dev_onlocal_fs`: 6 files and 130 requests. `api-tokens.hurl` makes 21
  of them.
- `mise run app_db_comments` applied `V28` to the dev database, and `mise run app_db_dump_schema dev` matched
  `db/test_schema.sql`.
- The app log had `auth.method` and `auth.api_token_id` on the access lines, and no token text.
- `intellij` `lint_files` found no errors in the changed Kotlin files.
- Each mise task ran in a Rex pane beside the session.

The Compose stack of another worktree held the ports of nginx and Postgres. The Docker tasks ran against it with
`COMPOSE_PROJECT_NAME`, so its dev database now has `V28`.

`mise run test_everything` passed after these checks, in a Rex pane. Every step passed: lint, compile, 180 unit
tests, 8 e2e tests, no skipped tests, the image build, and `catchall_image_smoke`, which ran the 130 Hurl requests
against the image.

Hurl took about 4 s for each request against `app_dev_onlocal_fs`, and less than 10 ms against the image. nginx
asked for the `A` and `AAAA` records of `app`, which has no container then. The Lima host resolver of Colima answers
every `AAAA` query with `SERVFAIL` after 2 s, and the `dnsmasq` of the VM tries twice. `ipv6=off` on the nginx
`resolver` fixed it: the 130 Hurl requests now take less than 1 s.

### Next

- The `Origin` check for cookie writes (item 10).
- The Google login with a new session ID at each login, and a recent-login check on the token create (items 8
  and 9).
- `last_used_at` on a token, a limit of tokens per user and rate limits (items 12 and 24).
- A purge of expired tokens, for the privacy note in "The `api_tokens` table".

## Code to reuse

- `RequestBody`, `receiveRequestBody` and `pathId` in `api/Requests.kt`
- `listParams`, `toListResponse` and `cursorNotInList` in `api/Lists.kt`
- `ProblemException` and `respondProblem` in `api/response/Problem.kt`
- `retryOnPublicIdCollision` in `db/Constraints.kt`, `io` and `inTransaction` in `db/Transactions.kt`
- `publicId()`, `createdAt()`, `updatedAt()` and `INTERNAL_ID` in `db/CommonColumns.kt`
- `TagRepository`, `TagRoutes.kt` and `Logbooks.sq` as the model for the new slice and its page queries
- `apiTestModule`, `cookieClient` and `devLogin` in `testing/ApiTestModule.kt`
- `routeTestModule`, `signedInAs` and `sendJson` in `testing/RouteTestModule.kt`

## Checks for each commit

- `intellij` `lint_files` on the changed Kotlin files
- `mise run lint_only`, which also runs Redocly on the spec
- `mise run test_unit`
- `mise run test_hurl` against `mise run app_dev_onlocal_fs`
- After the migration: `mise run app_db_comments`, then `mise run app_db_dump_schema dev`. Commit both dumps
- After step 5: `mise run test_everything`

## Sources

- Ktor 3.6.2 docs: <https://ktor.io/docs/server-auth.html>, <https://ktor.io/docs/server-session-auth.html>,
  <https://ktor.io/docs/server-bearer-auth.html>, <https://ktor.io/docs/server-jwt.html>,
  <https://ktor.io/docs/server-sessions.html>
- Ktor 3.6.2 source: `Authentication.kt`, `DynamicProviderConfig.kt`, `AuthenticationInterceptors.kt`,
  `AuthenticationPlan.kt`, `BearerAuth.kt`, `SessionAuth.kt`, `SessionTransportCookie.kt`, `ResponseCookies.kt`, the
  client `CookiesStorage.kt` and the test host `TestApplicationEngine.kt`
- Cookies, the host-only flag and the `__Host-` prefix:
  <https://datatracker.ietf.org/doc/draft-ietf-httpbis-rfc6265bis/> (version 22),
  <https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Set-Cookie>
- OWASP: <https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html>,
  <https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html>,
  <https://cheatsheetseries.owasp.org/cheatsheets/JSON_Web_Token_Cheat_Sheet.html>
- Bearer tokens: <https://www.rfc-editor.org/rfc/rfc6750.html>
- JWT: <https://www.rfc-editor.org/rfc/rfc8725.html>, <https://www.rfc-editor.org/rfc/rfc9068.html>
- Token formats: <https://github.blog/engineering/platform-security/behind-githubs-new-authentication-token-formats/>,
  <https://docs.stripe.com/keys>
