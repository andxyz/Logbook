# Idempotency keys

Goal: a caller can send "create a tx" again after any failure, and the logbook gets one tx, never two.

A key protects against two things:

- A user mistake: a double click, a form sent twice, a script that runs twice.
- A network failure: the request or the response is lost, and the caller cannot know which.

This document describes our design and compares it with two articles by Brandur Leach:

- [Designing robust and predictable APIs with idempotency](https://stripe.com/blog/idempotency), Stripe blog,
  February 2017. It explains why keys exist and what a client must do.
- [Implementing Stripe-like Idempotency Keys in Postgres](https://brandur.org/idempotency-keys), October 2017. It
  shows a full server design for a request that also charges a card.

The API contract is in `planning/1-planning-api.md`. The build order is in `planning/99-future-plans.md`, items 7, 16
and 17.

## Short answer

- Our design is the simple case that Brandur's article itself recommends: the whole request fits in one database
  transaction, so the database does the hard work.
- We do not need his recovery points, his `locked_at` column or his completer process. A tx create calls no outside
  service, so a request is never half done.
- A reviewer tried to make one key create two txs on PostgreSQL 18: concurrent requests, a crash at each step, and a
  lost reply to the commit. None of them did.
- The comparison with the articles and the expert review each changed the design. Both lists are near the end.

## Our design

### The contract

| Case                                          | Result                                                        |
|-----------------------------------------------|---------------------------------------------------------------|
| No key on a tx create                         | 400 `idempotency_key_required`                                |
| New key                                       | Creates the tx, stores the response, returns 201              |
| Same key, same body, first request finished   | Replays the stored response with `Idempotent-Replayed: true`  |
| Same key, different body                      | 422 `idempotency_key_reused`                                  |
| Same key, first request still running         | 409 `idempotency_key_in_use` at once, with `Retry-After: 1`   |
| Key older than 24 hours                       | A new key                                                     |

- The header is `Idempotency-Key`. The value is 1 to 255 printable ASCII characters. A UUID is the normal value.
- The IETF draft writes the value in quotes, and Stripe sends it bare. The API accepts both and removes the quotes.
- The key is required on `POST /v1/logbooks/{logbook_id}/txs`. It is optional on every other POST, except
  `POST /v1/api_tokens`, which takes no key. A stored replay would keep the token text in the database.
- A key is unique per user: `UNIQUE (user_id, key)`. Every caller is a signed-in user, also at a kiosk.

### The fingerprint

"Same body" means the same fingerprint. The fingerprint is the SHA-256 of:

- the method
- the route template, `/v1/logbooks/{logbook_id}/txs`
- the internal ID of the logbook
- the body as the client sent it, parsed and written again in the canonical form of RFC 8785

Rules:

- The server makes the fingerprint before it fills in a default. If it used the filled-in request, `occurred_at`
  would be "now" on every try, and an honest retry of `{ "amount": "89.99" }` would get 422.
- The route template and the internal ID stand in for the path text, so two spellings of one logbook ID cannot give
  two fingerprints.
- Key order and whitespace do not change the fingerprint.
- Strings are compared exactly. `"89.99"` and `"89.990"` are different bodies. A client must send the same bytes on a
  retry.

### Storage

```sql
CREATE TABLE idempotency_keys
(
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id             bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    key                 text        NOT NULL CHECK (length(key) BETWEEN 1 AND 255),
    request_fingerprint bytea       NOT NULL,
    response_status     smallint    NOT NULL,
    response_body       text        NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    UNIQUE (user_id, key)
);

CREATE INDEX idempotency_keys_created_at_idx ON idempotency_keys (created_at);

CREATE TRIGGER idempotency_keys_set_updated_at
    BEFORE UPDATE ON idempotency_keys
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
```

- The keys are in Postgres, not Redis. The key row and the tx row commit together or not at all.
- `response_body` is `text`. A `jsonb` column puts the keys in a new order and writes numbers again, so a replay
  would not be the same bytes as the first response.
- The index on `created_at` is for the cleanup job.

### The flow

Before the transaction, the handler does everything that needs no lock:

1. Check the session, and check that it may write to this logbook.
2. Read the body with the size limit. Parse it, reject unknown fields and validate it.
3. Make the fingerprint.

A waiting request holds one of the 10 database connections. This order keeps bad requests out of the pool.

Then one database transaction, at `READ COMMITTED`, with one attempt:

1. `SELECT set_config('lock_timeout', $1, true), set_config('transaction_timeout', $2, true)`.
2. `SELECT pg_try_advisory_xact_lock($class, hashtext($user_id || ':' || $key))`. On `false`, return 409
   `idempotency_key_in_use` with `Retry-After: 1`.
3. `SELECT 1 FROM users WHERE id = $user_id FOR KEY SHARE`. No row means the account is gone: return 401.
4. Look up `(user_id, key)`. If the row is older than the retention, delete it. If the row exists, compare the
   fingerprint, then replay the response or return 422.
5. Insert the tx with `ON CONFLICT (logbook_id, origin_provider_id, external_id) DO NOTHING RETURNING *`. If no row
   comes back, read the first tx and return 409 `tx_already_exists`.
6. Insert the outbox row `tx_created`.
7. Insert the key row with the response.
8. Commit. The lock ends with the transaction.

Why each step is written this way:

- **Step 1.** `SET LOCAL lock_timeout = $1` is a syntax error with a bind parameter. `set_config` takes one.
  `transaction_timeout` ends a transaction that is too old. Without it, a frozen app keeps the lock, because
  Postgres frees a lock only when it learns that the connection ended.
- **Step 2.** The lock is a try-lock, so a second request with the same key gets its 409 at once and holds no
  connection. The two-number form keeps our locks apart from the single-number lock that Flyway takes. Two different
  keys with the same hash give one early 409, and the retry works.
- **Step 3.** An account delete locks the user row first, then the logbooks. A tx create without this step locks the
  logbook first, then the user. The two can then wait for each other, and Postgres stops one with a deadlock error.
  With this step, both lock the user row first.
- **Step 4.** The lock and the lookup are two statements. At `READ COMMITTED`, each statement sees the rows that were
  committed before it started, so the lookup sees the row of a request that has just finished. The code sets this
  isolation level and does not rely on the default.
- **Step 5.** In Postgres, after one statement fails, every later statement in that transaction is refused. A plain
  insert that hits the `external_id` constraint would end the transaction, and the read of the first tx would fail
  with a 500. `ON CONFLICT DO NOTHING` does not fail.
- **One attempt.** The transaction block runs one time. SQLDelight does not run a failed block again. The retry for a
  `public_id` collision is around the whole flow, not around the insert.

Errors from the database:

| Error                               | Where                     | Result                                      |
|-------------------------------------|---------------------------|---------------------------------------------|
| Lock timeout (`55P03`)              | Any step after the lock   | 503 `unavailable` with `Retry-After`        |
| Deadlock (`40P01`)                  | Any step                  | 503 `unavailable` with `Retry-After`        |
| `transaction_timeout`               | Any step                  | 503 `unavailable` with `Retry-After`        |
| Unique violation on `(user_id, key)` | Step 7                   | 503 `unavailable`. The retry replays        |

All four roll back the whole transaction, so each one is safe to retry.

### What a key row means

A key row exists only for a request that finished with success.

- A 400 validation error stores nothing. The caller fixes the body and sends the same key again.
- A 404 or a 409 `tx_already_exists` stores nothing. A retry gets the same answer while the data is the same.
- A 500 or a 503 rolls back the transaction. No tx, no outbox row and no key row stay. A retry runs as new.
- A replay returns the tx as it was when it was created, even if someone changed or deleted the tx after that.

### Retention

- Keys stay for 24 hours.
- A scheduled job deletes older rows in batches of 1,000, with `FOR UPDATE SKIP LOCKED`. Every app instance can run
  it at the same time.
- The unique index does not know about the 24 hours. So the lookup in step 4 deletes an expired row that the job has
  not reached yet. Without this, the old row blocks the insert of the new one.
- `txs.external_id` with `UNIQUE (logbook_id, origin_provider_id, external_id)` covers the time after 24 hours. A
  kiosk that sends invoice `ML-44812` again next week gets 409 `tx_already_exists`.

### Config

| Key                               | Environment variable        | Default |
|-----------------------------------|-----------------------------|---------|
| `idempotency.key_retention`       | `APP_IDEMPOTENCY_TTL`       | `24h`   |
| `idempotency.lock_timeout`        | `APP_IDEMPOTENCY_LOCK_WAIT` | `2s`    |
| `idempotency.transaction_timeout` | `APP_IDEMPOTENCY_TIMEOUT`   | `10s`   |

### The outbox row

Step 6 writes one row to `outbox_events` in the same transaction as the tx. The outbox is for tracing and audit. A
worker sends each row to the audit trail system after the commit, so the request itself calls no other service.

- The row has the user, the `ktor_req_id`, the `x_trace_id` and the tx data.
- A created tx has exactly one `tx_created` row. A replay writes none, because nothing changed.
- If a tx create must call another service later, the call starts from the outbox row after the commit. The request
  still fits in one transaction, so this design does not change.

### Client retry rules

A key makes a retry safe. These rules stop retries from becoming a flood. They matter most when our own systems send
the traffic: an internal system that replays requests, a worker that retries a batch, or a front-end bug in a loop.

The front-end, every internal caller and every kiosk follow the same rules:

- Retry on a network error, a 409 `idempotency_key_in_use`, a 429, a 500, a 502, a 503 and a 504. Send the same key
  and the same body.
- Do not retry anything else. A 400, a 404 and a 422 need a change to the request. A 501 comes from a stub route.
- Wait longer after each failure: 500 ms, then 1 s, 2 s, 4 s. Stop after 4 retries.
- Make each wait a random time between 0 and that value. Callers that fail together then do not retry together.
- When the response has `Retry-After`, wait at least that long.
- Keep the key until the form closes, so a retry that the user starts by hand uses the same key.

The wait values are first values. Tune them with real traffic.

### `Retry-After`

The server sends `Retry-After` on a 409 `idempotency_key_in_use`, a 429 and a 503. The header lets a server in
trouble tell its callers how long to stay away.

The front-end is on another origin than the API. A browser lets a script read `Retry-After`, `Idempotent-Replayed`
and `X-Request-Id` only when the API names them in `Access-Control-Expose-Headers`.

## Compared with the Stripe blog post

The post is about the problem and the client. It does not say how a server stores keys, how long keys live, or what
counts as the same request. Those rules come from Stripe's API reference, which our contract follows.

### The three failures

The post lists three places where a call can fail. This is what our design does in each one:

| Failure in the post                                        | What the client knows   | Our server on the retry                                 |
|------------------------------------------------------------|-------------------------|---------------------------------------------------------|
| The connection fails before the server gets the request    | Nothing happened        | Sees the key for the first time and creates the tx      |
| The call fails while the server does the work              | Nothing, it must guess  | The transaction rolled back, so it creates the tx       |
| The work succeeds but the response is lost                 | Nothing, it must guess  | Finds the key row and replays the stored 201            |

For the second failure the post says that a full retry is safe when an ACID database rolled back the first try. That
is our case. The post's other option, "recover the state and continue", is the hard case that Brandur's second
article solves.

### HTTP methods

| The post                                                     | Our API                                                              |
|--------------------------------------------------------------|----------------------------------------------------------------------|
| `PUT` and `DELETE` are idempotent by definition (RFC 7231)   | `DELETE` is safe to repeat. A second `DELETE` returns 404            |
| Keys make `POST` safe to repeat                              | Same. Required on a tx create, optional on other POSTs               |
| A change to part of a resource is a `PATCH`                  | A `PATCH` that changes nothing makes no new version, so a repeat is safe |

A client that repeats a `DELETE` after a lost response gets 404. It must read that as "already deleted". Stripe's API
does the same.

### Two requests at the same moment

Stripe's API reference says that a request that arrives while another with the same key is still running gets a
409 Conflict. Stripe does not save a result for it, and the caller sends it again. We do the same: the second request
gets 409 `idempotency_key_in_use` at once, and its retry gets the stored response.

### Client behaviour

This is the largest part of the post.

| The post                                                             | Ours                                                          |
|----------------------------------------------------------------------|---------------------------------------------------------------|
| Retry on any error until the call verifiably succeeds                | Retry on a network error, 409 in use, 429, 500, 502, 503 and 504. Stop after 4 retries |
| Wait longer after each failure, in proportion to `2^n`               | 500 ms, 1 s, 2 s, 4 s                                         |
| Add random jitter so many clients do not retry at the same moment    | A random wait between 0 and the value                         |
| The client library does all of this for the caller                   | The front-end fetch wrapper does it. No library for kiosks yet |
| Be considerate of a server in a degraded state                       | The server sends `Retry-After`, and the client obeys it       |

Two differences:

- The post gives no limit on retries and no wait values. We set both.
- The post retries on any error. We name the errors to retry, because the same request gets the same answer for the
  others.

## Compared with Brandur's Postgres design

### When his design is needed

His example request creates a ride, charges a card through Stripe, and sends an email. The card charge is a "foreign
state mutation": a change on another system that a local rollback cannot undo. So he splits the request into "atomic
phases" (one local transaction each) with a foreign call between them. A "recovery point" on the key row records the
last finished phase, and a retry continues from that point.

His article also says that a request that fits in one ACID transaction is far simpler, and that this is the better
choice when it is possible. A tx create fits in one transaction. Our design is his design with one atomic phase.

### Concepts

| His concept                                     | In our design                                                             |
|-------------------------------------------------|---------------------------------------------------------------------------|
| Foreign state mutation                          | None. A tx create writes only to our Postgres                             |
| Atomic phases (four in his example)             | One: lock, lookup, tx insert, outbox insert and key insert                |
| Key upsert as the first phase                   | The advisory try-lock as the first step                                   |
| Recovery points `started` ... `finished`        | Not needed. A committed key row means `finished`. No row means not started |
| `locked_at` and a lock timeout                  | A database lock with `transaction_timeout` as the upper limit             |
| `audit_records`, written with the ride          | The `tx_created` row in `outbox_events`, written with the tx              |
| `staged_jobs` and the enqueuer                  | `outbox_events` now. The worker that sends events is later work           |
| Completer: finishes requests clients gave up on | Not needed. No request can stop halfway                                   |
| Reaper: deletes old keys                        | Our scheduled cleanup job                                                 |

Both designs need a time limit on a lock. If his server dies in a phase, the key stays locked until his lock timeout
passes, and the article gives no value for it. Ours is `transaction_timeout`, 10 seconds.

### Schema

| His column                                      | Ours                                   | Why we differ                                                  |
|-------------------------------------------------|----------------------------------------|----------------------------------------------------------------|
| `idempotency_key TEXT`, max 100                 | `key text`, max 255                    | 255 is Stripe's published limit                                |
| `request_method`, `request_path`, `request_params JSONB` | `request_fingerprint bytea`   | He must store the params so the completer can run the request again. We only compare, so a hash is enough |
| `locked_at`, `last_run_at`                      | none                                   | The database lock replaces them                                |
| `recovery_point TEXT`                           | none                                   | One phase                                                      |
| `response_code INT NULL`, `response_body JSONB NULL` | `NOT NULL`, and the body is `text` | His row exists before the work is done. Ours exists only after |
| `user_id` with `ON DELETE RESTRICT`             | `user_id` with `ON DELETE CASCADE`     | An account delete must remove every row of the user            |
| `UNIQUE (user_id, idempotency_key)`             | `UNIQUE (user_id, key)`                | The same                                                       |
| `rides.idempotency_key_id` with `ON DELETE SET NULL` | none                              | He needs it to find the ride when a retry continues. We never continue |

A cost of the hash: when a caller gets 422, we cannot show which field was different. His stored params can.

### Behaviour

| Topic                           | Brandur                                                         | Ours                                                         |
|---------------------------------|-----------------------------------------------------------------|--------------------------------------------------------------|
| Same key, different params      | 409                                                             | 422                                                          |
| Same key, request in progress   | 409                                                             | 409 at once, with `Retry-After`                              |
| How one key runs one at a time  | A key row with `locked_at`, written at `SERIALIZABLE`           | An advisory try-lock for the length of the transaction       |
| Isolation level                 | `SERIALIZABLE` for every phase                                  | `READ COMMITTED`. The lock gives the order                   |
| Serialization failure           | 409, and the client retries                                     | Cannot happen at `READ COMMITTED`. A deadlock or a lock timeout can, and gives 503 |
| Unexpected error                | 500, key unlocked, not stored                                   | 500, transaction rolled back, nothing stored                 |
| Errors that are stored          | 402 card declined and 503 from Stripe, because the phase returned a response | None. Only a success is stored                  |
| Key retention                   | "24 hours or so" in the intro, "about 72 hours" for the reaper  | 24 hours, set in config                                      |
| Calls to other services         | Sends its own key, built from the key row `id`, to Stripe       | None in the request. The later outbox worker sends a key built from the outbox row `id` |
| Browser forms                   | A hidden form input holds the key                               | The front-end makes one UUID each time the form opens        |

Three notes on this table:

- We use 422 for a mismatch so that a client can tell "wait and send again" (409) from "your code has a bug" (422).
  The IETF `Idempotency-Key` draft recommends the same two codes.
- His code stores a 503 from Stripe as the final response, but his text says the client keeps retrying until the
  charge succeeds. The two do not agree. Our rule is simpler: no error is final.
- His 72 hours exist so that a bug deployed on a Friday can be fixed on Monday and the completer can then finish the
  stuck requests. We have no stuck requests, so 24 hours is enough.

## What our design has that neither article covers

- `external_id`: a permanent duplicate check that does not expire with the key.
- A required key on the endpoint that records money. Both articles treat the key as optional.
- A canonical fingerprint, so the same JSON with a different key order is still the same request.
- The `Idempotent-Replayed: true` response header. It comes from Stripe's API reference, not from the articles.
- A limit on retries and a list of the errors that a client retries.

## What the comparison changed

| # | Found                                                                                   | Change                                                        |
|---|-----------------------------------------------------------------------------------------|---------------------------------------------------------------|
| 1 | The first flow inserted the tx before the key row. Two requests at the same time with the same key and the same `external_id` gave 409 `tx_already_exists`, not a replay | The advisory lock on the key is the first step |
| 2 | No retry rules for clients                                                              | The "Client retry rules" section. Backoff and jitter guard against a flood from our own systems |
| 3 | No `Retry-After` header                                                                 | Sent on 409 in use, 429 and 503                               |
| 4 | An expired key row that the cleanup job has not deleted blocks a new insert             | The lookup deletes an expired row                             |
| 5 | The design depends on a tx create that calls no other service                           | The outbox row is in the flow from the start, for tracing and audit. A later call starts from the outbox |

## What the expert review changed

The review is in `planning/2-outdated-api-review.md`. The Postgres reviewer ran each of these on PostgreSQL 18.

| # | Found                                                                                   | Change                                                        |
|---|-----------------------------------------------------------------------------------------|---------------------------------------------------------------|
| 1 | The fingerprint was not defined. A hash of the filled-in request gives 422 on an honest retry | "The fingerprint" section                               |
| 2 | A failed tx insert ended the transaction, so `tx_already_exists` came back as a 500     | `ON CONFLICT DO NOTHING`, and one attempt per transaction     |
| 3 | A frozen app kept the lock, and a tx create could deadlock with an account delete       | `transaction_timeout`, and the lock on the user row           |
| 4 | A request that waited on the lock held a database connection for up to 2 seconds        | A try-lock and an immediate 409, as Stripe does               |
| 5 | `lock_timeout` also covered later steps, and a wait there was reported as "key in use"  | A lock timeout after the lock is a 503                        |
| 6 | "Retry on any 5xx" included the 501 of every stub route                                 | The retry rules name each status                              |
| 7 | `response_body jsonb` did not give the same bytes on a replay                           | `response_body text`                                          |
| 8 | `SET LOCAL lock_timeout = $1` is a syntax error                                         | `set_config`                                                  |

## Tests that must pass

Testcontainers tests against real Postgres, one per row of the contract, plus these:

- Two requests with the same key at the same time create one tx. One returns 201 and the other 409, and the retry of
  the second returns the same body as the first.
- Two requests with different keys and the same `external_id` at the same time: one 201 and one 409
  `tx_already_exists` with `existing_tx`, never a 500.
- A handler that throws after the tx insert leaves no tx, no outbox row and no key row.
- A transaction that is older than `transaction_timeout` is ended, and the next request with that key works.
- A tx create and an account delete for the same user at the same time: no deadlock error.
- A key older than the retention runs as a new request, with the cleanup job stopped.
- The same body with a different key order replays. A changed `amount` returns 422.
- A request with no `occurred_at`, sent twice, replays. It does not return 422.
- A replay is the same bytes as the first response.
- A created tx has exactly one `tx_created` outbox row. A replay adds none.
- An account delete removes the user's key rows.
