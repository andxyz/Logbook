# Logbook API plan

Goal: a first OpenAPI spec for `users`, `logbooks` and `txs`. This ticket writes the spec and stub routes. It does not
write the real handlers.

- One host serves the front-end pages and the API under `/v1`. The `app.logbook.com` and `api.logbook.com` names
  below are from before that choice: read them as one host. The API needs no CORS. See
  `planning/8-api-impl-fourthpass-auth.md`.
- Later work is in `planning/99-future-plans.md`.
- The idempotency design and its sources are in `planning/idempotency-keys.md`.
- The expert review and the owner's answers are in `planning/2-outdated-api-review.md`.

## Design rules

### The slug stays out of API paths

`app.logbook.com/andy` is a front-end route. The API does not copy it. Logbooks and txs use only their own IDs.

- A slug can change. If `andy` becomes `andrew`, every stored `/v1/andy/...` URL breaks. A logbook ID never changes.
- The slug adds nothing to auth. The session already says who is calling.
- Stripe does the same. It uses `/v1/customers/cus_123`, and the API key identifies the account.

### Slug rules

App pages and user slugs share `app.logbook.com/{slug}`.

- Format: `^[a-z0-9]+(-[a-z0-9]+)*$`, 3 to 30 characters. `andy-` and `a--b` do not pass, so no slug looks like
  another one. The random 16-character default passes.
- Reserved names: `login`, `logout`, `signup`, `auth`, `settings`, `welcome`, `api`, `admin`, `me`, `new`, `help`,
  `support`, `security`, `docs`, `status`, `pricing`, `privacy`, `terms`, `static`, `assets`, `www`, `logbook`,
  `system`, and the `key` of every provider. The pages share the host with the API, so `dev`, `health`, `openapi`,
  `swagger` and `v1` are reserved too.
- The API checks both when a user sets a slug.
- `users.slug_chosen_at` is `NULL` until the user picks a slug. The front-end sends such a user to `/welcome`.

### Prefixed public IDs

| Resource | Example                 |
|----------|-------------------------|
| User     | `usr_5T2H8K0QW3N7C`     |
| Logbook  | `lb_3ZK8M1QW7T4HC`      |
| Tx       | `tx_7Q2M9X4K1B8ZP`      |
| Provider | `prv_1B6D4R9XK2M0A`     |
| Tag      | `tag_3ZK8M1QW7T4HC`     |
| API token | `tok_7Q2M9X4K1B8ZP`    |

- A tx ID in a logbook parameter gets 400 `id_invalid`, not a confusing 404.
- A reader can search logs and support tickets for an ID.
- An ID is an opaque string of up to 64 characters. The API accepts only the form that it sends, in capital letters.
  Any other spelling of the same ID is 400 `id_invalid`.
- `users` gets a `public_id` column. `public_url_slug` stays.

### JSON shape

- Every user, logbook, tx and provider has `id` and `object`. A list has `object: "list"` and no `id`.
- All keys are `snake_case`, including the fields inside `traits`.
- Timestamps are RFC 3339 strings. A request must give an offset (`Z` or `-05:00`). A response is always UTC with `Z`.
- Money is a decimal string: `"amount": "89.99"`. A JSON number is a double in JavaScript, and a decimal string keeps
  every digit.
- `amount` in a request: digits, then an optional point and digits. Up to 15 digits before the point and 4 decimals.
- `amount` in a response has at least 2 decimals: `89.99`, `5.00`, `12.3456`. The server removes zeros after the
  second decimal.
- `amount` maps to `txs.total_amount`. `currency` maps to `txs.currency_code`.
- A request with a field that the API does not know is rejected with `field_unknown`. A typo such as `occured_at`
  then fails at once and does not create a tx with today's date.

### Limits

| Field or part                 | Limit                                   |
|-------------------------------|-----------------------------------------|
| Request body                  | 64 KB. More is 413 `body_too_large`     |
| Logbook `name`                | 1 to 100 characters                     |
| Tx `title`                    | 1 to 200 characters                     |
| Tx `body`                     | Up to 5,000 characters                  |
| Tx `external_id`              | 1 to 255 characters                     |
| Tx `meta`                     | Up to 50 keys of 1 to 40 characters     |
| A `meta` value                | A string of up to 500 characters        |
| A string inside a trait       | Up to 100 characters                    |
| `Idempotency-Key`             | 1 to 255 printable ASCII characters     |
| List `limit`                  | 1 to 100. The default is 25             |

A request body must be `application/json`. Anything else is 415 `media_type_unsupported`.

### Compatibility

These are not breaking changes, and a client must ignore what it does not know:

- a new field in a response
- a new value of `provided_by`, a new error `code`, a new trait key, a new outbox event type
- a new optional field or query parameter in a request

The spec lists `provided_by` and `code` as strings with known values, not as closed enums. A closed enum breaks a
generated client each time a provider registers.

### Sessions

Every caller is a signed-in user. There are two kinds of session.

| Session | Where                                   | What it may do                                                    |
|---------|-----------------------------------------|-------------------------------------------------------------------|
| Normal  | The front-end, on the host of the API   | Everything in this plan                                           |
| Kiosk   | A kiosk in a provider's place of business | Add txs to one logbook, and read that logbook and its txs       |

- A kiosk is hardware and software that the provider owns. We do not control it. We provide the login and the API.
- The user scans a key or a card at the kiosk. The kiosk then sends the user through our login with one logbook
  selected.
- A business registers with us as a provider before its kiosks can start a login.
- A kiosk session holds the user, the provider and the one logbook.
- A kiosk session that calls any other operation gets 403 `session_scope`. Another logbook is 404.
- The session sets `provided_by`. The request body never does. A normal session creates `manual` txs. A kiosk session
  at Mr. Lube creates `mr_lube` txs.
- The kiosk login flow is later work.
- A script sends an API token in place of the cookie: `Authorization: Bearer logbook_pat_...`. The token acts as its
  user, like a normal session. A request with an `Authorization` header is a token request, and the server does not
  read the cookie for it.
- The spec has two security schemes: `cookieAuth` for the `__Host-LOGBOOK_SESSION` cookie and `bearerAuth` for a
  token. The token routes, the logout and the account delete take the cookie only.
- The design of the token is in `planning/8-api-impl-fourthpass-auth.md`.

### Providers

- A provider is a registered business, for example Mr. Lube. `providers` is a table, not a fixed list in the code.
- Each provider has an `id` (`prv_...`), a `key` (`mr_lube`) and a `name` (`Mr. Lube`).
- `manual` is a provider that always exists. It stands for a record that the user wrote.
- `provided_by` on a tx is the provider's `key`.

### Errors

Errors are RFC 9457 `application/problem+json`.

```json
{
  "type": "https://api.logbook.com/problems/validation_failed",
  "title": "The request has invalid fields",
  "status": 400,
  "detail": "2 fields are invalid",
  "code": "validation_failed",
  "request_id": "0d4f6c1e-7a52-4c1b-9d3e-2b8a5f0c9e11",
  "errors": [
    { "code": "amount_too_precise", "detail": "amount has more than 4 decimals", "pointer": "#/amount" },
    { "code": "trait_not_allowed", "detail": "mr_lube may not write tire_purchase", "pointer": "#/traits/tire_purchase" }
  ]
}
```

- `type` is `https://api.logbook.com/problems/<code>`. It never changes for a code. It does not have to be a page.
- `title` is the same text for every error of one type. The text about this one request is in `detail`.
- `code` is stable and safe to match in client code.
- `request_id` comes from the CallId plugin. It is also the `X-Request-Id` response header.
- `errors` is present on `validation_failed`. It lists every bad field, so a form with three bad fields needs one
  round trip. `pointer` is a JSON Pointer to the field in the request body.
- A resource that belongs to another user returns 404, never 403. The API does not confirm that it exists.
- A 409 `idempotency_key_in_use`, a 429 and a 503 have a `Retry-After` header.

Codes for a whole request:

| Status | `code`                       | When                                                              |
|--------|------------------------------|-------------------------------------------------------------------|
| 400    | `body_invalid`               | The body is not JSON                                              |
| 400    | `validation_failed`          | One or more fields are wrong. See `errors`                        |
| 400    | `id_invalid`                 | An ID in the path has the wrong prefix or form                    |
| 400    | `idempotency_key_required`   | A tx create has no `Idempotency-Key`                              |
| 400    | `idempotency_key_invalid`    | The key is empty, too long or not printable ASCII                 |
| 401    | `unauthenticated`            | No credential, or one that is not valid. Has `WWW-Authenticate`   |
| 403    | `session_scope`              | An API token or a kiosk session on an operation it may not use    |
| 403    | `origin_not_allowed`         | A cookie write from an `Origin` that is not the front-end         |
| 403    | `reauthentication_required`  | A token create or an account delete without a recent login        |
| 403    | `tag_read_only`              | A rename or delete of a global tag                                |
| 404    | `not_found`                  | No such resource for this user                                    |
| 405    | `method_not_allowed`         | The path exists, the method does not                              |
| 409    | `slug_taken`                 | Another user has that slug                                        |
| 409    | `tx_already_exists`          | A tx with that `external_id` exists                               |
| 409    | `tag_name_taken`             | The user or a global tag has that tag name                        |
| 409    | `idempotency_key_in_use`     | A request with that key is still running                          |
| 413    | `body_too_large`             | The body is over 64 KB                                            |
| 415    | `media_type_unsupported`     | The body is not `application/json`                                |
| 422    | `idempotency_key_reused`     | The key was used with a different body                            |
| 429    | `rate_limited`               | Too many requests                                                 |
| 500    | `internal_error`             | A fault in the server                                             |
| 501    | `not_implemented`            | A stub route                                                      |
| 503    | `unavailable`                | The server cannot answer now. Retry later                         |

Codes inside `errors`:

| `code`                 | When                                                             |
|------------------------|------------------------------------------------------------------|
| `field_required`       | A required field is missing                                      |
| `field_unknown`        | The API does not know that field                                 |
| `field_read_only`      | The field cannot be set or changed                               |
| `field_invalid`        | The value has the wrong JSON type, or is empty                   |
| `too_long`             | A string is over its limit                                       |
| `amount_invalid`       | Not a decimal string, or negative. Money in uses `entry_type: fund` |
| `amount_too_precise`   | More than 4 decimals                                             |
| `currency_invalid`     | Not 3 capital letters                                            |
| `entry_type_invalid`   | Not `spend` or `fund`                                            |
| `occurred_at_invalid`  | Not an RFC 3339 timestamp with an offset                         |
| `expires_at_invalid`   | Not an RFC 3339 timestamp with an offset, in the past, or over 365 days away |
| `trait_unknown`        | No such trait key                                                |
| `trait_not_allowed`    | The provider may not write that trait key                        |
| `trait_invalid`        | The data does not fit the trait                                  |
| `meta_too_large`       | `meta` has more than 50 keys                                     |
| `name_invalid`         | A logbook, tag or API token name is empty                        |
| `slug_invalid`         | The slug does not fit the format                                 |
| `slug_reserved`        | The slug is a reserved name                                      |
| `limit_invalid`        | `limit` is not 1 to 100                                          |
| `cursor_invalid`       | The cursor ID is not in this list, or both cursors were sent     |

### Lists

Lists use cursor pagination in the Stripe style.

- Request: `?limit=25&starting_after=tx_7Q2M9X4K1B8ZP`. `ending_before` gives the previous page. A request sends one
  cursor, not both.
- Response: `{ "object": "list", "data": [...], "has_more": true }`. Each item is the full object.
- Why not offsets: a new tx moves every offset page.
- The server reads the cursor row to find the position. That read includes a soft-deleted tx, so "Next" still works
  after the user deletes the last tx on the page. The cursor row must be in the same list, or the result is
  `cursor_invalid`.
- Txs sort by `occurred_at DESC, id DESC`. Logbooks sort by `created_at DESC, id DESC`.
- An edit that changes `occurred_at` moves the tx. A page that is open at that moment can then show a tx twice or
  miss it. Stripe's lists behave the same way.
- The tx list has one filter now: `external_id`. A kiosk uses it to ask "do you already have ML-44812?".
- These filter names are reserved for later: `occurred_at_gte`, `occurred_at_lt`, `entry_type`, `provided_by`.

### Versioning

Every API path starts with `/v1`. Three paths are outside this rule:

- `/health`. Load balancers call it, and it has no contract to version.
- `/openapi` and `/swagger`. They are the docs pages, and they are on only in local development.

## Endpoints

### Auth

These are browser redirects, not JSON calls.

| Method | Path                                      | What it does                                                                |
|--------|-------------------------------------------|-----------------------------------------------------------------------------|
| GET    | `/v1/auth/google/start?return_to=/andy`   | 302 to Google                                                               |
| GET    | `/v1/auth/google/callback`                | Finds or creates the user, sets the session, then 302 to the front-end      |
| POST   | `/v1/auth/logout`                         | Ends the session. Returns 204                                               |

- `app.logbook.com/login` is a front-end page. Its button opens `/v1/auth/google/start`. A client that knows the
  email can send it as `login_hint`.
- The callback redirects to `return_to`. Without it, the callback redirects to `/` for now. After item 11 of
  `99-future-plans.md`, it redirects to `app.logbook.com/{slug}`, and a user who has not picked a slug goes to
  `/welcome`.
- A login that fails redirects to `/login` with an `error` code and the `return_to` of that login. The code is
  `account_not_allowed` or `login_failed`. The app log has the reason.
- `return_to` must match `^/(?!/)[A-Za-z0-9/_-]{0,200}$`. The server always builds the redirect from the configured
  front-end address. `//evil.com` is a "relative path" to a browser and does not pass this pattern.
- Logout is a POST. Any page can fire a GET with an `<img>` tag.
- The login provider is in the path. A second one gets `/v1/auth/{provider}/start` and
  `/v1/auth/{provider}/callback`, and both can run at the same time.
- Google stores the exact callback URL. A later `/v2` callback is a second redirect URI in the Google console.
- During the beta, sign-in stays limited to one Google Workspace domain.

### Me

| Method | Path     | What it does                                                             |
|--------|----------|--------------------------------------------------------------------------|
| GET    | `/v1/me` | The current user. 401 without a session                                  |
| PATCH  | `/v1/me` | Sets `public_url_slug` or `default_logbook`                              |
| DELETE | `/v1/me` | Deletes the account, its logbooks and its txs. Returns 204               |

```json
{
  "id": "usr_5T2H8K0QW3N7C",
  "object": "user",
  "public_url_slug": "andy",
  "slug_chosen_at": "2026-12-04T14:00:00Z",
  "email": "sam@example.com",
  "display_name": "Sam",
  "default_logbook": "lb_3ZK8M1QW7T4HC",
  "created_at": "2026-12-04T13:58:02Z",
  "updated_at": "2026-12-04T14:00:00Z"
}
```

- `default_logbook` is the ID of one of the user's own logbooks, or `null`. Any other ID is 404.
- The first logbook a user creates becomes the default.
- When the default logbook is deleted, `default_logbook` is `null` until the user picks another.

### Logbooks

| Method | Path                         | What it does                                  |
|--------|------------------------------|-----------------------------------------------|
| GET    | `/v1/logbooks`               | Lists the caller's logbooks, newest first     |
| POST   | `/v1/logbooks`               | Creates a logbook                             |
| GET    | `/v1/logbooks/{logbook_id}`  | Reads one logbook                             |
| PATCH  | `/v1/logbooks/{logbook_id}`  | Renames it                                    |
| DELETE | `/v1/logbooks/{logbook_id}`  | Deletes it and its txs                        |

- A logbook has `id`, `object`, `name`, `is_default`, `created_at` and `updated_at`.
- `is_default` is read-only here. `PATCH /v1/me` changes the default.
- A delete returns `{ "id": "lb_...", "object": "logbook", "deleted": true }`. A second delete returns 404.
- The front-end asks the user to confirm a delete. The API does not.

### Txs

| Method | Path                              | What it does                                     |
|--------|-----------------------------------|--------------------------------------------------|
| GET    | `/v1/logbooks/{logbook_id}/txs`   | Lists txs, newest `occurred_at` first            |
| POST   | `/v1/logbooks/{logbook_id}/txs`   | Creates a tx. Needs `Idempotency-Key`            |
| GET    | `/v1/txs/{tx_id}`                 | Reads one tx                                     |
| PATCH  | `/v1/txs/{tx_id}`                 | Edits a tx. The earlier version is kept          |
| DELETE | `/v1/txs/{tx_id}`                 | Soft-deletes a tx                                |
| GET    | `/v1/txs/{tx_id}/versions`        | Lists the earlier versions of a tx, newest first |

List and create need the parent logbook. The others do not, because a `tx_id` is unique in the whole system.

### Providers and traits

| Method | Path            | What it does                                              |
|--------|-----------------|-----------------------------------------------------------|
| GET    | `/v1/providers` | Lists the providers, each with the trait keys it may write |
| GET    | `/v1/traits`    | Lists each trait key with the schema of its data          |

- The front-end form and a kiosk build their fields from these two.
- A trait schema is an OpenAPI 3.0 schema object, the same dialect as the spec.

### Tags

| Method | Path                                          | What it does                                     |
|--------|-----------------------------------------------|--------------------------------------------------|
| GET    | `/v1/tags`                                    | Lists the global tags and the caller's own tags  |
| POST   | `/v1/tags`                                    | Creates a tag that the caller owns               |
| GET    | `/v1/tags/{tag_id}`                           | Reads one tag                                    |
| PATCH  | `/v1/tags/{tag_id}`                           | Renames an own tag                               |
| DELETE | `/v1/tags/{tag_id}`                           | Deletes an own tag, and removes it from logbooks |
| GET    | `/v1/logbooks/{logbook_id}/tags`              | Lists the tags on a logbook                      |
| PUT    | `/v1/logbooks/{logbook_id}/tags/{tag_id}`     | Puts a tag on a logbook                          |
| DELETE | `/v1/logbooks/{logbook_id}/tags/{tag_id}`     | Takes a tag off a logbook                        |

- The "System Seed User" (`users.id = 999`) owns the global tags. A migration seeds the user and the tags.
- A tag has `id`, `object`, `name`, `is_global_tag`, `created_at` and `updated_at`.
- The design is in `planning/6-api-impl-secondpass.md`.

### API tokens

| Method | Path                            | What it does                                               |
|--------|---------------------------------|------------------------------------------------------------|
| GET    | `/v1/api_tokens`                | Lists the caller's tokens, with expired ones               |
| POST   | `/v1/api_tokens`                | Creates a bearer token. The response has its text one time |
| DELETE | `/v1/api_tokens/{api_token_id}` | Revokes a token. It fails on the next request              |

- The three routes take the session cookie only. A token on them gets 403 `session_scope`.
- The create needs a login that is at most 10 minutes old, or it is 403 `reauthentication_required`. A stolen session
  must not make a token that outlives the session.

- The design is in `planning/8-api-impl-fourthpass-auth.md`.

## Front-end routes

| Front-end route                         | API calls                                                                  |
|-----------------------------------------|----------------------------------------------------------------------------|
| `app.logbook.com/login`                 | None. The button opens `/v1/auth/google/start`                             |
| `app.logbook.com/andy`                  | `GET /v1/me`, `GET /v1/logbooks?limit=10`, `GET /v1/logbooks/{id}/txs?limit=5` |
| `app.logbook.com/andy/lb_...`           | `GET /v1/logbooks/{id}`, `GET /v1/logbooks/{id}/txs`                       |
| `app.logbook.com/andy/lb_.../tx_...`    | `GET /v1/txs/{id}`, `GET /v1/txs/{id}/versions`                            |
| `app.logbook.com/settings`              | `GET`, `PATCH` or `DELETE` on `/v1/me`                                     |

The customer app (`app`) of `frontend/` has these routes. `admin` has the paths under `/admin`, and `www` has the `www.` host.
See `planning/10-frontend-impl-firstpass.md`.

### The dashboard at `app.logbook.com/andy`

1. `GET /v1/me` gives the slug and `default_logbook`.
2. `GET /v1/logbooks?limit=10` gives the first page. Each logbook has `is_default`, and the front-end marks the
   default.
3. `GET /v1/logbooks/{default_logbook}/txs?limit=5` gives the short summary of recent txs under the list. The
   front-end skips this step when `default_logbook` is `null`.
4. "Next" on the list calls `GET /v1/logbooks?limit=10&starting_after={last id}`. The page does not reload.

If the slug in the URL is not the slug from `/v1/me`, the front-end shows a 404 for now.

## Creating a tx

The smallest valid request, from a normal session:

```http
POST /v1/logbooks/lb_3ZK8M1QW7T4HC/txs
Idempotency-Key: 0b8c6c55-5d0e-4c4e-9a1f-2f5b0d3c7e11
Content-Type: application/json

{ "amount": "89.99" }
```

A normal session gets these defaults: `entry_type` is `spend`, `currency` is `CAD`, `occurred_at` is now.

A kiosk session gets no defaults. It must send `entry_type`, `currency`, `occurred_at` and `external_id`. A kiosk
that forgets `entry_type` on a refund would record a second spend, and a kiosk with no `external_id` can double
every record when it sends a batch again.

A full request from a kiosk:

```json
{
  "entry_type": "spend",
  "amount": "89.99",
  "currency": "CAD",
  "occurred_at": "2026-12-01T15:30:00-05:00",
  "external_id": "ML-44812",
  "title": "Oil change",
  "body": "Synthetic oil. Rear wiper blade is worn.",
  "traits": {
    "oil_change": { "viscosity": "0W-20", "filter_replaced": true },
    "engine_air_filter": {},
    "odometer": { "km": 85000 }
  },
  "meta": { "bay": "3", "technician": "T-118" }
}
```

The response is 201:

```json
{
  "id": "tx_7Q2M9X4K1B8ZP",
  "object": "tx",
  "logbook": "lb_3ZK8M1QW7T4HC",
  "provided_by": "mr_lube",
  "original_provided_by": "mr_lube",
  "version": 1,
  "entry_type": "spend",
  "amount": "89.99",
  "currency": "CAD",
  "occurred_at": "2026-12-01T20:30:00Z",
  "external_id": "ML-44812",
  "title": "Oil change",
  "body": "Synthetic oil. Rear wiper blade is worn.",
  "traits": {
    "oil_change": { "viscosity": "0W-20", "filter_replaced": true },
    "engine_air_filter": {},
    "odometer": { "km": 85000 }
  },
  "meta": { "bay": "3", "technician": "T-118" },
  "created_at": "2026-12-04T14:02:11Z",
  "updated_at": "2026-12-04T14:02:11Z"
}
```

### The fields

- `title` and `body` say what the tx was for, like a blog post. Both are optional.
- `traits` holds the structured data. The provider's trait set limits the keys.
- `meta` is a flat JSON object that the caller wants to keep with the tx. Each value is a string. The API stores it
  and returns it in every response, but its keys can come back in another order. The API never reads it. The limits
  are those of Stripe's `metadata`: <https://docs.stripe.com/api/metadata>.
- `external_id` is the provider's own number for the record. It is the duplicate check. A trait such as `receipt`
  can show the same number, but only `external_id` is checked.
- `provided_by` is the provider that wrote the current version. `original_provided_by` is the provider that wrote
  version 1.

### Idempotency

The rules follow Stripe and the IETF `Idempotency-Key` draft. The full design is in `planning/idempotency-keys.md`.

| Case                                              | Result                                                    |
|---------------------------------------------------|-----------------------------------------------------------|
| No key on a tx create                             | 400 `idempotency_key_required`                            |
| New key                                           | Creates the tx, stores the response, returns 201          |
| Same key, same body, first request finished       | Replays the stored response with `Idempotent-Replayed: true` |
| Same key, different body                          | 422 `idempotency_key_reused`                              |
| Same key, first request still running             | 409 `idempotency_key_in_use` at once, with `Retry-After: 1` |
| Key older than 24 hours                           | A new key                                                 |

- The key is required on a tx create. It is optional on every other POST, except the API token create, which takes
  no key. A stored replay would keep the token text in the database.
- A key is unique per user. Two users with the same key do not clash.
- The API accepts the key with or without quotes around it, and it removes the quotes.
- A request that arrives while the first is still running does not wait. It gets the 409, and its retry gets the
  stored response. Stripe does the same.
- The front-end makes one UUID each time the form opens. A double click on submit creates one tx.

The fingerprint decides what "same body" means. It is the SHA-256 of:

- the method
- the route template, `/v1/logbooks/{logbook_id}/txs`
- the internal ID of the logbook
- the body as the client sent it, written in the canonical form of RFC 8785

The server makes the fingerprint before it fills in a default. If it used the filled-in request, `occurred_at` would
be "now" on every try, and an honest retry would get 422. Key order and whitespace do not change the fingerprint.
`"89.99"` and `"89.990"` are different bodies.

#### Client retry rules

A key protects against a user mistake, such as a double click, and against a network failure. The retry rules protect
the server from its own callers: an internal system that replays traffic, a worker that retries a batch, or a
front-end bug in a loop. The front-end, every internal caller and every kiosk follow the same rules.

- Retry on a network error, a 409 `idempotency_key_in_use`, a 429, a 500, a 502, a 503 and a 504. Send the same key
  and the same body.
- Do not retry anything else. A 501 from a stub route is not a reason to retry.
- Wait longer after each failure: 500 ms, then 1 s, 2 s, 4 s. Stop after 4 retries.
- Make each wait a random time between 0 and that value. Callers that fail together then do not retry together.
- When the response has `Retry-After`, wait at least that long.
- Keep the key until the form closes, so a retry that the user starts by hand uses the same key.

The wait values are first values. Tune them with real traffic.

### `external_id`

The idempotency key covers retries for 24 hours. It does not stop a kiosk that sends invoice `ML-44812` again next
week.

- `UNIQUE (logbook_id, origin_provider_id, external_id)` rejects a repeat. The origin provider never changes, so an
  edit by the owner does not open the door to a second copy.
- A repeat returns 409 `tx_already_exists`. The error body has `"existing_tx": "tx_..."`.
- When the owner deleted that tx, the error body also has `"deleted": true`, and a `GET` on the ID returns 404.

## Editing a tx

`PATCH /v1/txs/{tx_id}` does not overwrite. It keeps the earlier version.

- The tx keeps its ID. `tx_7Q2M9X4K1B8ZP` always means the current version, so saved links and list cursors keep
  working.
- The server copies the current row to `tx_versions`, then writes the new values to `txs` and adds 1 to `version`.
- `GET /v1/txs/{tx_id}/versions` lists the earlier versions, newest first.
- Only a normal session of the owner can edit. A kiosk session gets 403 `session_scope`.
- The new version always has `provided_by: manual`. When the owner edits a Mr. Lube record, the tx then shows
  `provided_by: manual` and `original_provided_by: mr_lube`, and version 1 in the list is what Mr. Lube wrote. A
  reader can tell what the shop wrote from what the owner changed.
- `manual` may write every trait key, so an edit never has to drop a trait that the shop wrote.

What a `PATCH` body means:

| In the body                          | Result                                             |
|--------------------------------------|----------------------------------------------------|
| A field that is not sent             | Stays as it is                                     |
| `title` or `body` set to `null`      | Cleared                                            |
| A key inside `traits`                | Replaces that whole trait                          |
| A key inside `traits` set to `null`  | Removes that trait                                 |
| `meta`                               | Replaces the whole object                          |

- The fields that can change: `entry_type`, `amount`, `currency`, `occurred_at`, `title`, `body`, `traits`, `meta`.
- Every other field is `field_read_only`: `id`, `logbook`, `external_id`, `provided_by`, `original_provided_by`,
  `version`, `created_at`, `updated_at`.
- A `PATCH` that changes nothing makes no version and no outbox row. It returns the tx as it is. A repeated `PATCH`
  is then safe.

## Deleting

### A tx: soft delete

`DELETE /v1/txs/{tx_id}` sets `txs.deleted_at` and `txs.deleted_by_user_id`. The row and its versions stay.

- The owner can delete any tx, including one from a provider. A kiosk session cannot delete.
- A deleted tx is not in lists, and `GET /v1/txs/{tx_id}` returns 404.
- The response is `{ "id": "tx_...", "object": "tx", "deleted": true }`.
- The update has `AND deleted_at IS NULL`. A second delete matches no row, returns 404 and writes no outbox row.
- The delete writes a `tx_deleted` outbox row with the user and the request ID. This is the note of who deleted what.
- The `external_id` of a deleted tx stays reserved, so a kiosk that sends the same record again does not bring back a
  tx the user removed.
- A refund is not a delete. A refund is a new tx with `entry_type: fund`.

### A logbook: hard delete

`DELETE /v1/logbooks/{logbook_id}` removes the row. The FK cascade removes its txs and their versions, including the
soft-deleted ones. The `logbook_deleted` outbox row lists the IDs of those txs.

### An account: hard delete

`DELETE /v1/me` removes the user. The FK cascade removes the logbooks, the txs and the idempotency keys.

- It needs a recent login. `UserSession` gets `authenticatedAt`. A login older than 10 minutes returns 403
  `reauthentication_required`, and the front-end sends the user through Google again. The Google account that comes
  back must be the one in the session.
- It ends all of the user's sessions in Redis and clears the cookie.
- The user's rows in `outbox_events` stay, and the delete adds a `user_deleted` row that lists the IDs of the deleted
  logbooks. The audit trail must outlive the account.

## Outbox: tracing and audit

Every change to a user, a logbook or a tx writes one row to `outbox_events`, in the same transaction as the change.
A worker sends each row to the audit trail system.

```sql
CREATE TABLE outbox_events
(
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_type   text        NOT NULL CHECK (event_type ~ '^[a-z]+(_[a-z]+)+$'),
    event_data   jsonb       NOT NULL CHECK (jsonb_typeof(event_data) = 'object'),
    user_id      bigint      NOT NULL,
    ktor_req_id  text        NOT NULL,
    x_trace_id   text CHECK (x_trace_id ~ '^[0-9a-f]{1,32}$'),
    published_at timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX outbox_events_unpublished_idx ON outbox_events (id) WHERE published_at IS NULL;

CREATE TRIGGER outbox_events_set_updated_at
    BEFORE UPDATE ON outbox_events
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE FUNCTION outbox_events_guard() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'outbox_events rows cannot be deleted';
    END IF;
    IF (to_jsonb(NEW) - 'published_at' - 'updated_at')
           IS DISTINCT FROM (to_jsonb(OLD) - 'published_at' - 'updated_at') THEN
        RAISE EXCEPTION 'only published_at can change on outbox_events';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER outbox_events_guard
    BEFORE UPDATE OR DELETE ON outbox_events
    FOR EACH ROW EXECUTE FUNCTION outbox_events_guard();

COMMENT ON TABLE outbox_events IS 'One row per change to a user, logbook or tx, written in the same transaction as the change';
```

### The event types

| Events                                                  | `event_data`                                    |
|---------------------------------------------------------|-------------------------------------------------|
| `user_created`, `logbook_created`, `tx_created`         | `{ "before": null, "after": { ... } }`          |
| `user_updated`, `logbook_updated`, `tx_updated`         | `{ "before": { ... }, "after": { ... } }`       |
| `user_deleted`, `logbook_deleted`, `tx_deleted`         | `{ "before": { ... }, "after": null }`          |
| `user_logged_in`, `user_logged_out`                     | `{ "session": { "kind": "kiosk", ... } }`       |

- `before` and `after` are the same JSON as the API object.
- A `logbook_deleted` row also has `deleted_txs`, the IDs of the txs that the cascade removed. A `user_deleted` row
  also has `deleted_logbooks`. The cascaded rows get no event of their own.
- A login at a kiosk records the provider and the logbook in `session`.

### The columns

- `event_type`: text with a format check, not a Postgres enum. The `pgEnum` helper throws on a label that the running
  code does not know. After a rollback, the earlier release would crash on rows that the later release wrote.
- `user_id`: who made the change. Every caller is a signed-in user. The column has no foreign key, so the row stays
  after the user row is gone.
- `ktor_req_id`: the ID that the Ktor `CallId` plugin makes for the request. It is the `X-Request-Id` response
  header, the `requestId` field in every log line of the request, and `request_id` in an error body.
- `x_trace_id`: the trace ID from the `x-datadog-trace-id` request header. The trace is the larger piece of work,
  across services, that led to this change. The caller chooses this value. The app stores `NULL` when the header is
  missing or does not fit the format.
- `published_at`: `NULL` until the worker has sent the row to the audit trail system. The partial index holds only
  the rows that the worker still has to send.

### Rules

- The row and the change commit together.
- A handler changes the row first and writes the event second, so the events for one object stay in order.
- A replayed request writes no row, because nothing changed.
- An account delete deletes no outbox rows. A user cannot remove the record of what they did by deleting their
  account.
- The guard trigger rejects every `DELETE`, and every `UPDATE` that changes a column other than `published_at`. The
  app cannot rewrite its own audit rows.
- The worker reads the rows where `published_at IS NULL`. It never reads "rows after the last ID I sent". A row gets
  its `id` at insert and becomes visible at commit, so row 2 can be visible before row 1.
- The audit trail system decides how long it keeps an event and when it deletes it.
- The app makes `ktor_req_id` itself. Today `CallId` accepts an `X-Request-Id` that the caller sends. That must
  change, or a caller chooses the value in the audit row.

## Schema changes this design needs

Each one is a new migration, `V7` or later. `V1` to `V6` stay as they are.

| Change                                                                   | Why                                                  |
|--------------------------------------------------------------------------|------------------------------------------------------|
| `users.public_id` and `users.slug_chosen_at`                             | A stable user ID, and "has the user picked a slug"   |
| `logbooks.is_default boolean` with a unique index on `(user_id) WHERE is_default` | One default logbook per user, always the user's own |
| Table `providers`. `txs.provider_id` and `txs.origin_provider_id` replace the enum column `txs.provided_by` | Businesses register as providers |
| `txs.title`, `txs.body`, `txs.meta jsonb`                                | Free text and the caller's own data                  |
| `txs.version` and table `tx_versions`                                    | An edit keeps the earlier version                    |
| `txs.deleted_at`, `txs.deleted_by_user_id`                               | Soft delete of a tx                                  |
| `txs.external_id` with a length check and its unique constraint          | Permanent duplicate check                            |
| Index `(logbook_id, occurred_at DESC, id DESC)` on `txs`                 | Two txs can share an `occurred_at`. The cursor needs a tiebreak |
| Table `idempotency_keys`                                                 | Safe retries of a tx create                          |
| Table `outbox_events`                                                    | Tracing and audit of every change                    |

`tx_versions` has one row per earlier version: `tx_id`, `version`, `provider_id`, the money fields, `occurred_at`,
`title`, `body`, `payload`, `meta`, the user who replaced it, and the timestamps. `UNIQUE (tx_id, version)`.

`logbooks.is_default` replaces the earlier idea of `users.default_logbook_id`. That column could point at another
user's logbook, and each logbook delete had to search the whole `users` table.

## What this ticket delivers

1. `src/main/resources/openapi/documentation.yaml` replaces `documentation.json`. It stays on OpenAPI 3.0.3. The copy
   that `OpenApi.kt` writes to the output directory becomes `openapi.yaml`.
2. The spec has:
   - every path above, each with an `operationId` such as `createTx` and `listLogbookTxs`
   - the `cookieAuth` scheme
   - the response schemas `User`, `Logbook`, `Tx`, `TxVersion`, `Provider`, `Trait`, one per trait in `Traits.kt`,
     `LogbookList`, `TxList`, `TxVersionList`, `ProviderList`, `TraitList`, `DeletedLogbook`, `DeletedTx` and
     `Problem`
   - the request schemas `MeUpdate`, `LogbookCreate`, `LogbookUpdate`, `TxCreate` and `TxUpdate`, each with
     `additionalProperties: false`
   - `maxLength` on every string, and a 429 on every operation
   - the shared parameters, and the `Idempotent-Replayed`, `X-Request-Id` and `Retry-After` headers
   - the "Compatibility" rules in `info.description`
3. A stub Ktor route for every path. Each one returns 501 `not_implemented`, so front-end work can start on the real
   URLs.
4. `OpenApiRoutesTest`. It fails when the spec and the Ktor routes do not list the same paths. It skips `/openapi`
   and `/swagger`.
5. A config key `openapi.docs_enabled = "${APP_OPENAPI_DOCS:-false}"`. It is `true` only in `application-dev.toml`.
   When it is `false`, the app does not serve `/openapi` or `/swagger`. The Swagger page loads its script from
   `unpkg.com`, and a script on the API's own address can act with a signed-in user's cookie.
6. A `redocly` step in `.config/hk.pkl`, so `mise run lint_only` runs Redocly CLI at an exact version through `npx`.
   The rules are in `.config/redocly.yaml`, and the three intended exceptions are in
   `.config/.redocly.lint-ignore.yaml`. Redocly is not in the `[tools]` of `mise.toml` yet: on 2026-12-04 `mise install`
   could not reach the signature service to verify the package, and a tool that fails to install stops every mise task.
