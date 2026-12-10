# Review of the API plans

Four reviewers read `1-planning-api.md`, `idempotency-keys.md` and `99-future-plans.md`, each from one specialty.
They worked alone and did not see each other's reports. This document merges their findings.

| Short name | Specialty                                                                  |
|------------|----------------------------------------------------------------------------|
| API        | REST and OpenAPI contracts, and the experience of a third-party integrator |
| SEC        | Login, sessions, CSRF, CORS, and who may read or change what                |
| PG         | Postgres, transactions, locking, idempotency and the outbox                 |
| FIN        | Money in APIs, record integrity, audit trails and privacy                   |

"Verified" means the reviewer ran it or read it in the code or in a standard. "Judgment" means a professional
opinion.

## Verdict

- The core promise holds. PG could not make one key create two txs, under concurrent requests, a crash at any step,
  or a lost reply. PG ran this on a throwaway PostgreSQL 18 container.
- The plan is not ready to become a spec. Several things that a spec must state are not decided yet.
- Nothing needs a redesign. Every fix is a decision, a change to the plan text, or a few lines of SQL.

## Part 1: decide before the spec is written

These change URLs, field names or error codes. They are expensive to change after a third party integrates.

### 1. The third-party caller is not defined

Raised by all four. Verified in the plan's SQL.

- The plan says an API key belongs to a provider such as Mr. Lube. A provider is not a user.
- `GET /v1/me` and `GET /v1/logbooks` have no meaning for a Mr. Lube key.
- Mr. Lube has no way to learn a customer's `logbook_id`.
- `idempotency_keys.user_id` and `outbox_events.user_id` are `NOT NULL` and mean "the caller". A provider call has
  no user to put there. If the code puts the logbook owner there, the audit row says the owner made a change that
  Mr. Lube made.
- Logbook IDs are not secret. Without a permission check, one leaked provider key can write into any logbook.

Fix:

- Choose the model. API recommends a token per connection: the user connects one logbook to a provider, and the
  token is bound to the provider, the user and the logbook. Every planned URL then works with no change.
- In the spec for this ticket, define `bearerAuth` but put only `cookieAuth` on the operations.
- Replace `user_id` in both tables with `actor_type` (`user`, `api_key`, `system`) and `actor_id`. The outbox also
  gets `owner_user_id`, for whose data changed. Do this before the first migration of either table.

### 2. `PATCH` on a tx has no rules

Raised by API, SEC and FIN. The gap is verified. The rules are judgment.

- Example: Mr. Lube writes "oil change, 89.99 CAD, 185,000 km". The owner changes the odometer to 85,000. The record
  still says `provided_by: mr_lube`. A car buyer sees a "Mr. Lube" record that Mr. Lube never wrote.
- This breaks the plan's sentence "Nobody can fake a dealership record".
- The plan also does not say whether `traits` in a `PATCH` replaces the whole trait bag or merges into it. The
  front-end and the back-end will guess, and one guess deletes data.

Fix:

- A tx that a provider wrote can be deleted by the owner but not edited: 403 `tx_read_only`.
- `provided_by`, `external_id`, `created_at` and the parent logbook never change.
- Use JSON Merge Patch (RFC 7396): a field that is not sent stays as it is, each trait key that is sent replaces that
  whole trait, and `null` removes it.

### 3. "Deletes the account and all of its data" is not true

Raised by FIN, SEC and PG. FIN verified the PIPEDA clauses on the Justice Laws site.

- Each outbox event stores the whole tx. The `user_deleted` event stores the whole user.
- Example: Sam logs 200 txs, then deletes the account. The outbox still holds all 200 amounts, vendors and invoice
  numbers, plus Sam's email and name.
- The worker that moves events out is the last item in the build order, with no date. Until then the copy stays in
  the main database with no time limit.
- PIPEDA Principle 5 says personal information is kept "only as long as necessary". An audit trail after an account
  delete can be legitimate, but it needs a stated purpose and a time limit.

Fix:

- Split each event into an envelope (event type, actor, time, resource ID, request ID) and a payload (the object).
  Keep the envelope. Erase the payload after a set period.
- Reword the endpoint description to say what stays and for how long.
- This needs a lawyer: the retention period, and Quebec's Law 25 if any user lives in Quebec.

### 4. A user has no stable `id`

Raised by API and SEC. Verified in `V2__create_users.sql`.

- The plan says every object has an `id`. `users` has no `public_id` column.
- The only public handle is the slug, and the slug can change.

Fix: add `users.public_id` and send it as `usr_...`. Name the API field `slug`, since the error codes already say
`slug_taken`.

### 5. The `amount` rules are loose

Raised by FIN, API and PG. FIN ran the `Money` class in `jshell`.

- `Money` accepts `"1e3"`, `"+5"`, `".5"` and `"5."`.
- There is no upper limit. `"1E+20"` passes `Money`, overflows `NUMERIC(19,4)` and returns a 500.
- The plan's response example shows `"89.99"`. The column returns `89.9900`.
- Four decimals are allowed for every currency, so `"1000.50"` yen is stored although yen has no decimals.
- `currency_invalid` only checks for three capital letters. `"CDN"`, a common mistake for `CAD`, passes.

Fix:

- Input pattern `^(0|[1-9][0-9]{0,14})(\.[0-9]{1,4})?$`. Add the error code `amount_too_large`.
- Check `currency` against the ISO 4217 list. `java.util.Currency` has it and gives the decimals of each currency.
- Always output the currency's own decimals: `"89.99"`, `"90.00"`.
- State what `amount` means: the total paid, taxes included, as on the receipt.

### 6. The request fingerprint is not defined

Raised by PG. Partly verified.

- If the code hashes the request after the server fills in defaults, `occurred_at` is "now" and differs on every
  retry. An honest retry of `{ "amount": "89.99" }` then gets 422.
- `PublicId.decode` accepts lower case, so `lb_3ZK8...` and `lb_3zk8...` are one logbook with two path texts and two
  hashes.

Fix: hash the method, the route template, the internal ID of the logbook, and the body as the client sent it, written
in canonical form by RFC 8785, before any default is applied.

### 7. The error body does not follow RFC 9457

Raised by API. Verified against the RFC text.

- Every error uses `"type": "about:blank"`. The RFC says clients must use `type` as the main identifier, so a standard
  client sees every Logbook error as the same problem.
- One `param` means that a form with three bad fields needs three round trips.

Fix:

- `type` becomes `https://api.logbook.com/problems/<code>`.
- A validation failure returns `code: "validation_failed"` and a list:
  `errors: [{ "code": "amount_too_precise", "detail": "...", "pointer": "#/amount" }]`.
- Write the full list of error codes before the spec. API listed 16 that are missing, such as `unauthenticated`,
  `not_found`, `id_invalid` and `cursor_invalid`.

### 8. A tx cannot say what it was for

Raised by API. Verified in `V4__create_txs.sql` and `Traits.kt`.

- The smallest request, `{ "amount": "89.99" }`, creates a record with no meaning. No free-text field exists.
- All 11 traits are about vehicles. "New furnace" and "Dell monitor" from `application-purpose.md` cannot be recorded.
- A browser session writes as `manual`, and `manual` may not write the `receipt` or `warranty` traits.

Fix: add a top-level `description`, 1 to 500 characters, and a `txs.description` column.

### 9. Defaults that suit a web form are dangerous for a provider

Raised by FIN. Judgment.

- A provider posts a refund of 89.99 and leaves out `entry_type`. It is stored as a second spend. The year total says
  179.98 spent. The truth is 0.00.
- A dealership imports five years of history with no `occurred_at`. Every record is dated today.

Fix: for an API-key caller, `entry_type`, `currency`, `occurred_at` and `external_id` are required. The defaults stay
for the browser session.

### 10. Unknown fields are silently dropped

Raised by API. Verified: `Serialization.kt` has `ignoreUnknownKeys = true`.

- A typo such as `"occured_at"` returns 201, and the tx is dated today.
- Making this strict later is a breaking change. Making it loose later is not.

Fix: reject an unknown request field with 400 `field_unknown`.

### 11. List cursors and ordering

Raised by PG and API. PG verified the query on 200,000 rows.

- The cursor is a tx ID. If the user deletes that tx and clicks "Next", the lookup fails.
- "Default logbook first" cannot be paged. If the default changes between two pages, rows repeat or go missing.
- One shared `List` schema gives generated clients an untyped `data` field, because OpenAPI has no generics.

Fix:

- The cursor lookup ignores `deleted_at` and requires the same logbook. Anything else is 400 `cursor_invalid`.
- `GET /v1/logbooks` returns a fixed order with `is_default` on each item. The front-end puts the default first.
- Use `LogbookList` and `TxList` in the spec.
- Reserve filter names now: `external_id`, `occurred_at_gte`, `occurred_at_lt`, `entry_type`.

### 12. `external_id` and soft delete contradict each other

Raised by API, PG and FIN. PG verified the constraint behaviour.

- The owner deletes a Mr. Lube tx. Mr. Lube sends it again and gets 409 with a `tx_id`. A `GET` on that ID returns
  404. The API has also told the provider about a record the owner removed.
- The planned purge frees the `external_id`, so a later import does bring the tx back. The plan says it does not.
- The 409 has no field name for the existing tx.
- `external_id` and `receipt.invoice_no` hold the same value in the plan's own examples.

Fix: name the field `existing_tx`. State which of the two invoice fields is the duplicate check. Decide whether a
provider may learn that the owner deleted its record.

### 13. No size limits and no compatibility rule

Raised by API and SEC. Judgment.

- No string has a maximum length. Adding one later is a breaking change. A provider can store megabytes in one tx.
- If the spec lists `provided_by` as a closed set, every new partner breaks generated clients.

Fix: put `maxLength` on every string. Add a "Compatibility" section that says new fields, new enum values and new
error codes are not breaking changes, and clients must ignore what they do not know.

### 14. Trait field names are about to become permanent

Raised by API. Verified in `Traits.kt`.

- `tire_pressure` has `fl`, `fr`, `rl`, `rr` with no unit. Canada uses both psi and kPa.
- `invoice_no` is an abbreviation. `oil_change.spec` is vague. `tire_change.season` is a free string.

Fix: rename them in the same change as the `snake_case` rename, which is item 1 of the build order.

### 15. Timestamps put records in the wrong year

Raised by FIN. The conversion is verified.

- A receipt from 31 December 2026, 9:00 pm in Toronto is stored as `2027-01-01T02:00:00Z`. A 2026 report misses it.
- A typo of `2036` stays at the top of "newest first" for ten years.

Fix: keep the instant, and also store the local date or the original offset. Reject an `occurred_at` more than one day
in the future.

## Part 2: fix before the feature is built

These do not change the contract. They change how the handlers and migrations are written.

### 16. One failed insert ends the whole transaction

Raised by PG. Verified by running it.

- In Postgres, after one statement fails, every later statement in that transaction is refused.
- When the tx insert hits the `external_id` constraint, the handler cannot then look up the first tx. The caller
  gets a 500, not the 409 `tx_already_exists`.
- Exposed re-runs a failed transaction block 3 times by default, so the failure happens 3 times.

Fix: `INSERT ... ON CONFLICT (logbook_id, provided_by, external_id) DO NOTHING RETURNING *`, then read the first tx
when no row comes back. Set `maxAttempts = 1` for this transaction.

### 17. The lock can stay held, and a deadlock is possible

Raised by PG. Verified by running it.

- The plan says the lock "ends with the connection". Postgres frees it only when it learns the connection ended. If
  the app freezes, the lock stays, and every retry with that key gets 409.
- A tx create and an account delete for the same user can each wait for a lock that the other holds.

Fix: set `transaction_timeout` to 10 seconds in the first step. Lock the user row with `FOR KEY SHARE` right after
the advisory lock, so both sides take their locks in the same order.

### 18. A waiting request holds a database connection

Raised by PG and SEC. The pool size of 10 is verified in `application.toml`.

- A front-end bug sends 10 copies of one key. One works and nine wait, each holding a connection. Every other user
  waits.
- `lock_timeout` lasts for the whole transaction, so a wait at a later step is reported as `idempotency_key_in_use`
  although the key is not in use.

Fix: use `pg_try_advisory_xact_lock`, which answers at once, and return 409 with `Retry-After: 1`. Parse and check
the body before the transaction starts.

### 19. "One outbox row per change" is not true

Raised by PG and FIN. PG verified the double delete.

- A logbook delete removes 200 txs by cascade and writes one event. The audit system never hears about the txs.
- Two `DELETE` calls for one tx at the same time write two `tx_deleted` events.

Fix: add `AND deleted_at IS NULL` to the soft-delete update. State that a `logbook_deleted` event covers all of its
txs, or list their IDs in the event.

### 20. The repo's rule for index migrations makes Flyway hang

Raised by PG. Verified with the repo's Flyway 13.13.0. This is a problem in the existing repo, not in the new plan.

- `db-zero-downtime.md` says to create indexes with `CREATE INDEX CONCURRENTLY`.
- Flyway holds its own transaction open while it runs the migration. The index build waits for that transaction to
  end. Neither moves, and the app never starts.

Fix: set `flyway.postgresql.transactional.lock=false` and add it to the ADR.

### 21. `users.default_logbook_id` has two problems

Raised by PG and SEC. PG verified the timings.

- Nothing in the database stops a user's default from pointing at another user's logbook.
- With no index, each logbook delete searches the whole `users` table.

Fix: drop the column. Add `logbooks.is_default boolean` with a unique index on `(user_id) WHERE is_default`. The
default then always belongs to its user.

### 22. The outbox table

Raised by PG, FIN and SEC.

- **Enum.** The `pgEnum` helper throws on a label that the running code does not know. After a rollback to the
  previous release, the old code crashes on rows the new release wrote. Use `event_type text` with a `CHECK`. Verified
  in `CommonColumns.kt`.
- **Order.** A row gets its `id` at insert but becomes visible at commit, so a reader can see row 2 before row 1. The
  worker must never read "rows after the last ID I sent". Verified.
- **Before and after.** An update stores only the new object. If the earlier event is gone, nobody can show the old
  value. Store both, or the list of changed fields.
- **Tamper.** The app's database user can change and delete outbox rows. Add a trigger that rejects every `DELETE`,
  and every `UPDATE` that changes a column other than `published_at`.
- **Missing events.** Login, failed login and API-key changes are not recorded.
- **Build order.** Item 8 says the outbox comes before the first handler that writes, but it sits after items 5 and
  7, which create and change users.

### 23. Smaller database points

Raised by PG. Verified where noted.

- `SET LOCAL lock_timeout = $1` is a syntax error with a bind parameter. Use `set_config('lock_timeout', $1, true)`.
  Verified.
- The replay depends on `READ COMMITTED`. Pin the isolation level in the code. Verified.
- `response_body jsonb` reorders keys and rewrites numbers, so a replay is not byte for byte the first response. Use
  `text`. Verified.
- The cleanup job needs an index on `idempotency_keys (created_at)`.

## Part 3: fix before login ships

All from SEC, verified in the Ktor 3.6.2 source unless noted.

### 24. The login flow leaves out the checks that stop account mix-ups

- Ktor's OAuth plugin does not check the `state` value by default. It has no PKCE and no ID-token handling.
- Attack: the attacker starts a login with their own Google account, stops before the last step, and sends the victim
  that link. The victim is now logged in to the attacker's account. The victim enters records, and the attacker
  reads them.
- "`return_to` must be a relative path" lets `//evil.com` through.

Fix: a single-use `state` bound to the browser, a `nonce`, PKCE, and checks of `iss`, `aud`, `exp` and `hd` on the ID
token. Check `return_to` against a strict pattern.

### 25. The session cookie

- It is not marked `Secure`.
- Any other site under `logbook.com` can plant a cookie with the same name. Ktor keeps the same session ID across a
  login, so an attacker who planted an ID holds a working session after the victim logs in.
- The Redis lifetime is extended on every read with no upper limit, so a stolen session lives while it is used.

Fix: name the cookie `__Host-LOGBOOK_SESSION` and mark it `Secure`. Issue a new session ID at every login. Add an
absolute maximum lifetime.

### 26. Swagger UI loads outside script on the API's own address

- `/swagger` loads its script from `unpkg.com` with no integrity check. Script on the API's own address can call
  `/v1/...` with the user's cookie.
- `/openapi` and `/swagger` also break the plan's rule that every path except `/health` starts with `/v1`, and the
  planned `OpenApiRoutesTest` will fail on them.

Fix: turn both off in staging and prod with a config key, or serve the docs from a separate host.

### 27. CSRF, CORS, slugs and rate limits

- **Headers.** The browser cannot read `Retry-After`, `Idempotent-Replayed` or `X-Request-Id` across origins unless
  the API lists them in `Access-Control-Expose-Headers`. Without that, the front-end cannot follow the retry rules.
  Raised by API and SEC, verified on MDN.
- **Origin check.** The plan does not say what happens when the `Origin` header is missing. Reject the request. An
  empty `APP_HTTP_ORIGIN` must stop the app at start, not switch the check off.
- **Slugs.** The reserved list is short. A user who takes `support` can pose as staff. The pattern allows `andy-`,
  which looks like `andy`. A slug that a user gives up is free at once.
- **Rate limits.** They are the last item of Phase 4. Until then nothing limits the login endpoints or slug probing.
- **Recent login.** If Google still has a live session, the round trip needs no click, so it does not prove the owner
  is present. Add a typed confirmation, such as the slug, to the account delete.

## Part 4: consider

- **Retry rule and the stubs.** "Retry on any 5xx" includes 501, and every stub returns 501. The front-end would send
  each stub call 5 times. Retry only on 500, 502, 503 and 504. Raised by API.
- **Totals.** The API cannot answer "how much did I spend on this car this year". A client must page through every
  tx and add the amounts in JavaScript, which brings back the rounding error the decimal string prevents. Add a
  summary endpoint that returns one total per currency. Raised by FIN.
- **Refunds.** Put a nullable `refund_of` field in the `Tx` schema now. Adding a field later is cheap. Changing the
  meaning of `fund` later is not. Raised by FIN.
- **The three deletes.** Deleting one tx keeps the row for ever. Deleting a logbook erases 200 txs at once with no
  undo. The smallest loss has the most protection. A grace period with a restore endpoint would cover all three.
  Raised by FIN and SEC.
- **OpenAPI version.** Ktor accepts YAML, so the fallback to JSON in the plan can go. Ktor's generated HTML page
  supports only OpenAPI 3.0. `OpenApi.kt` writes the copy to a file named `openapi.json`, which is wrong for YAML.
  Raised by API, verified in the Ktor docs.

## What the plan gets right

Each of these was named by at least two reviewers as something to keep:

- The slug stays out of API paths, and IDs are prefixed.
- Money is a decimal string with a separate `entry_type`.
- The credential sets `provided_by`.
- Another user's resource returns 404, not 403.
- The idempotency key, the tx and the outbox event commit in one transaction, and the key is required on a tx create.
- A validation error and a 500 are not stored under the key.
- The unique index on `(user_id, key)` is the real guarantee. The advisory lock only makes the answer nicer.
- `external_id` is a permanent duplicate check next to the short-lived key.
- Logout is a POST, and users are found by Google `sub`, not by email.

## Claims in the plans that were wrong

| Claim                                                    | What the reviewers found                                            |
|----------------------------------------------------------|---------------------------------------------------------------------|
| The lock is freed when the server dies                   | Only when Postgres learns the connection ended. See finding 17      |
| A decimal string maps 1:1 to `NUMERIC(19,4)`             | The database returns `89.9900`. See finding 5                       |
| Nobody can fake a dealership record                      | True at create, false at `PATCH`. See finding 2                     |
| No change exists without its event                       | False for cascades. See finding 19                                  |
| A Postgres enum is the right type for `event_type`       | It crashes the previous release after a rollback. See finding 22    |
| The Datadog agent makes `x_trace_id` trustworthy         | The agent continues a trace from the caller's headers. SEC did not re-check this |
| Retry on any 5xx                                         | That includes the 501 from every stub. See Part 4                   |

## Questions for the owner

1. Does a third party act for one user with a token per connection, or with one key for the whole provider? May a
   provider read, or only write?
2. Is a provider's record meant to be proof for other people, such as a car buyer? If yes, the owner must not edit it.
3. What is the audit trail for? Name the bad act it must prove and who would ask for the proof. The answer sets how
   much to keep and for how long.
4. Who may sign up? `erd-plan.md` says one Google Workspace domain. The product description suggests the public.
5. Does `amount` include tax? Is "I do not know the cost" a real case?
6. Is version 1 only CAD? If yes, limit `currency` to `CAD` now. Widening it later is not a breaking change.
7. Is `description` required on a tx, or optional? Optional can become required only with a breaking change.
8. Should `occurred_at` accept a plain date? Most users know the day of an oil change but not the time.
9. On a double click, should the second request wait and replay, or get 409 at once and let the client retry?
10. Must Swagger UI be reachable in production?

## Questions and answers

The owner answered these on 2026-12-04, after the review. The text of each question, each option and each answer is
verbatim.

### Answers given while the last review was still running

These answer the findings in the first summary of the review, before the numbered questions.

> - The third-party caller will come from kiosks inside the third-parties place of business. User's will scan their
>   keys "for a vehicle" or scan a card with an internal rfid chip with their logbook item that needs maintenance like
>   a "furnace"
>
> - PATCH on a tx can be allowed because we can simply create a new tx and reference the old one. (Marking one as
>   modified and one as the original)
>
> - Ignore the PIPEDA requirements you keep referring to, they dont apply to us, but continue to keep me informed of
>   your PIPEDA concerns, along with GDPR concerns. They are important to me but dont necessarily guide all of our
>   implementation details.
>
> - Let's add public_id to users also, it should be there. Still keep public_url_slug on user.
>
> - We will develop better amount rules in time, not yet.
>
> - We should mark the session cookie as Secure
>
> - I dont understand the ktor Oauth issue you mentioned from the security reviewer.

### Question 1

> Question 1 of 12. A user scans a car key or an RFID card at a kiosk so the shop can add a record to the right
> logbook. What should the key or card hold?

Options offered:

- **A random code we issue (Recommended):** We write a random code to the card. The code points to one logbook. If a
  card is lost, the user cancels that code and gets a new one, and the logbook keeps its ID. One logbook can have
  several cards.
- **The chip's factory serial:** We write nothing. The user registers the serial number that is already in their car
  key or card. Works with keys we cannot write to, but these serials can be copied and are not secret.
- **Both kinds:** Support a registered factory serial for car keys, and a random code we issue for cards. More to
  build, but covers keys we cannot write to.
- **The logbook's own ID:** Simplest to build. But anyone who reads the card once can name that logbook forever, and a
  lost card cannot be cancelled without changing the logbook ID.

Answer:

> We dont need to care what the card holds. The point is the user is prompted to login at the kiosk after scanning
> their card and they they are logged in with the appropriate logbook preselected. We dont control the Kiosk, we
> provide the login and the api to create txs.

### Question 2

> Question 2 of 12. A user signs in at a Mr. Lube kiosk and the kiosk creates a tx. How should the API know the tx
> came from Mr. Lube, so it can set provided_by?

Options offered:

- **Each kiosk maker registers (Recommended):** A shop registers its kiosk app with us once and gets an app ID. The
  kiosk sends the user to our login with that ID, like 'Sign in with Google' does. We then know both the user and the
  shop, and the shop cannot be faked.
- **The kiosk says who it is:** The kiosk sends provided_by in the request. Nothing to register, but any signed-in
  user could claim to be Mr. Lube, so provided_by cannot be trusted as proof.
- **Do not record the shop:** A tx made at a kiosk is recorded as manual, the same as one typed at home. Simplest, but
  the logbook cannot show which records a shop wrote.

Answer:

> The kiosk has hardware that has it locked to the location provider. It's not our concern, but the Kiosk Makers have
> the end-user business pre-register with us online as valid providers.

### Question 3

> Question 3 of 12. After a user signs in at a shop's kiosk, what should that kiosk session be allowed to do?

Options offered:

- **One logbook, add and read (Recommended):** The session works only on the preselected logbook. The kiosk can add
  txs and read that logbook's history, for example to show the last oil change. It cannot delete anything, see other
  logbooks or change the account.
- **One logbook, add only:** The kiosk can add txs to the preselected logbook and nothing else. The shop never sees
  the user's history.
- **Everything the user can do:** The kiosk session is a normal login. Simplest to build, but a user who walks away
  from a shared shop screen leaves their whole account open to the next person.

Answer:

> One logbook, add and read (Recommended)

### Question 4

> Question 4 of 12. You said an edit creates a new tx that points at the old one. When an owner edits a record that
> Mr. Lube wrote, who should the new, modified tx say it is from?

Options offered:

- **From the owner (Recommended):** The modified tx is marked as the owner's own (manual), and the Mr. Lube original
  stays visible behind it. Anyone reading the logbook can tell what Mr. Lube wrote and what the owner changed.
- **Still from Mr. Lube:** The modified tx keeps provided_by: mr_lube and is flagged as modified. The original is
  kept, but a reader must notice the flag to know Mr. Lube did not write these values.
- **Owners cannot edit shop records:** Only the shop can change a record it wrote. The owner can delete it or add a
  separate record of their own.

Answer:

> From the owner (Recommended)

### Question 5

> Question 5 of 12. When a tx is edited, should its ID stay the same?

Options offered:

- **Same ID, history behind it (Recommended):** tx_ABC always means the current version of that record. Older
  versions are kept as its history and can be listed. Saved links, the kiosk's reference and list paging keep working
  after an edit.
- **New ID for each edit:** The edit gets a new ID and points back at the old one. Closest to how you described it,
  but any saved link or reference to the old ID now shows an out-of-date record, and lists must hide the old ones.

Answer:

> Same ID, history behind it (Recommended)

### Question 6

> Question 6 of 12. Who may sign up for Logbook? The existing design doc (erd-plan.md) limits login to one Google
> Workspace domain, but car owners at a Mr. Lube kiosk would be members of the public.

Options offered:

- **Anyone with a Google account:** Any Google account can sign up, including personal Gmail. This fits kiosks and
  car owners. Rate limits and slug rules become more urgent, and the one-domain check in erd-plan.md is dropped.
- **One Workspace domain for now:** Only accounts from one company's Google Workspace can sign in, as erd-plan.md
  says. Good for a private first version. The public kiosk flow cannot work until this is opened.
- **A list of allowed domains:** Sign-in is limited to a configured list of Google Workspace domains. A middle step:
  several organizations, but not the general public.

Answer:

> Ignore this question for now, we will open up signups after we finish a year long beta test.

### Question 7

> Question 7 of 12. Today a tx has no free-text field, so a record like 'new furnace' or 'Dell monitor' cannot say
> what it was for. Should a tx get a description field?

Options offered:

- **Yes, optional (Recommended):** Add a short text field, up to 500 characters. Callers may leave it out. It can be
  made required later only with a breaking change, but optional keeps the smallest request as small as { amount }.
- **Yes, required:** Every tx must say what it was for. Records are always meaningful, but the smallest request grows
  to { amount, description } and kiosks must always send text.
- **No, use traits only:** Keep txs structured. A house or office record then needs new trait types before it can be
  recorded at all.

Answer:

> Yes, but I would prefer title and body (like a blog post)

### Question 8

> Question 8 of 12. A tx records when the work was done (occurred_at). Most people know the day of an oil change but
> not the time. What should the API accept?

Options offered:

- **A date, or a date and time (Recommended):** Accept either '2026-12-01' or a full timestamp. A record entered with
  only a day stays on that day in every time zone, so a 31 December receipt never slides into next year.
- **A full timestamp only:** As planned today. Simpler to store and sort, but a caller who only knows the day must
  make up a time, and late-evening records can land on the next day or year when shown in UTC.
- **A date only:** Records hold a day and no time. Simplest for users, but a kiosk cannot record the exact time of a
  visit, and two records on one day have no order between them.

Answer:

> A full timestamp only

### Question 9

> Question 9 of 12. The plan fills in defaults when a field is left out: entry_type = spend, currency = CAD,
> occurred_at = now. That suits a person typing in a web form. Should a kiosk be allowed to leave those fields out
> too?

Options offered:

- **Kiosks must send them (Recommended):** A kiosk must send entry_type, currency, occurred_at and its own record
  number (external_id). A kiosk that forgets entry_type on a refund would otherwise record a second spend, and a
  missing record number lets a re-sent batch double every record.
- **Same defaults for everyone:** One rule for the web form and for kiosks. The simplest request works everywhere,
  but a kiosk software bug can silently record wrong dates, wrong currency or refunds as spends.
- **Only the record number is required:** A kiosk must send external_id so repeats are caught, but may rely on the
  other defaults.

Answer:

> Kiosks must send them (Recommended)

### Question 10

> Question 10 of 12. What should the API do when a request contains a field it does not know, for example a typo like
> 'occured_at'? Today the app silently ignores unknown fields.

Options offered:

- **Reject the request (Recommended):** Return a 400 error that names the unknown field. A typo is caught at once.
  Starting strict and loosening later is safe; starting loose and tightening later breaks existing callers.
- **Ignore unknown fields:** As today. More forgiving, but a misspelled occurred_at returns success and the tx is
  silently dated today.

Answer:

> Reject the request. However that is a good point, let us add a "Meta" section to the tx create endpoint so that
> end-users can add a json object they want to send along with the required payload ("so they can record some extra
> things") We can mirror/parrot it back to them in our response payload.

### Question 11

> Question 11 of 12. A user double-clicks Save, so two identical create requests with the same idempotency key arrive
> at the same moment. The first one creates the tx. What should the second one get?

Options offered:

- **Wait briefly, then the same answer (Recommended):** The second request waits up to about a quarter of a second
  for the first to finish, then gets the same success response. The user sees one clean result. Only if the first is
  unusually slow does the second get a 'try again' answer.
- **An immediate 'try again':** The second request gets a 409 at once and the client retries a second later, when it
  then gets the success response. Safest for the server under a flood of duplicates, but every double click costs an
  extra round trip.
- **Wait up to 2 seconds:** As planned today. The reviewer found that each waiting request holds one of only 10
  database connections, so a burst of duplicates can stall every other user.

Answer:

> Look online for what stripe does. I found: According to the Stripe API Reference, concurrent conflicts behave like
> this:
> • One request runs: The request that wins the lock begins executing the endpoint.
> • Concurrent duplicates conflict: Requests arriving with the same key while the first is still executing encounter
> a concurrency conflict and do not execute the operation again.
> • No saved result for the conflicting attempt: Stripe does not save an idempotent result for the conflicting
> request itself because no endpoint execution started for it.
> • Safe to retry: You can retry the conflicting request using the same idempotency key and parameters—once the
> first request finishes, a retry returns its saved result (or completes unfinished work in API v2)

Outcome: follow Stripe. The second request gets 409 `idempotency_key_in_use` at once, and the retry returns the
saved response.

### Question 12

> Question 12 of 12. The app serves an interactive API docs page (Swagger UI) at /swagger on the same address as the
> API. The security reviewer found it loads its script from an outside site (unpkg.com), and a script on the API's
> own address can act with a signed-in user's cookie. Where should the docs page be available?

Options offered:

- **Dev only, off in staging and prod (Recommended):** A config switch turns /swagger and /openapi off outside local
  development. Kiosk makers get the spec file itself, or docs hosted on a separate address that has no login cookie.
- **On everywhere, self-hosted script:** Keep the page in production but bundle a fixed copy of the Swagger script
  into the app, so nothing loads from an outside site. More convenient for integrators, with a smaller remaining
  risk.
- **Leave it as it is:** No change. The docs page stays on in every environment and keeps loading its script from
  unpkg.com.

Answer:

> Dev only, off in staging and prod (Recommended)
