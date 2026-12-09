# API implementation: second pass

## The steps in short

1. Start from the merged first pass. Fetch, rebase, and write this plan before any code.
2. Make each commit one working endpoint: `.sq` query, route, spec, Kotlin test, Hurl test, clean `lint_only`.
3. Every tag has an owner. `tags.user_id` is `NOT NULL`, so a tag with no owner cannot exist.
4. A seeded system user with `id = 999`, "System Seed User", owns the global tags that every user can apply.
5. No person can sign in as the system user. Its Google subject and email can never come from a real login.
6. The seed moves the `users.id` sequence past 999, so a real user can never get the ID 999.
7. Give tags a public `tag_` ID, so a rename never breaks a stored URL or cursor.
8. Make tag names unique per owner. A user cannot take the name of a global tag.
9. Seed the system user once, and the global tag list in a repeatable migration that can grow.
10. Change the schema in small migration steps, as the zero-downtime ADR says.
11. Put every SQL statement that the app runs in a SQLDelight `.sq` file. Kotlin code writes no SQL.
12. Build tag create first, then list, read, rename and delete.
13. Then apply tags to logbooks: attach, list a logbook's tags, detach.
14. Find every tag and logbook through the caller, so another user's tag or logbook is always 404.
15. A user can read a global tag but cannot rename or delete it. That is 403 `tag_read_only`.
16. Grow one Hurl file with each endpoint: the happy path, the bad input, a global tag and a second user.
17. Leave outbox events, tags in the logbook JSON, and a filter of logbooks by tag for later passes.

## Scope

In this pass, all inside `authenticate("session")`:

- `POST /v1/tags` (`createTag`)
- `GET /v1/tags` (`listTags`)
- `GET /v1/tags/{tag_id}` (`getTag`)
- `PATCH /v1/tags/{tag_id}` (`updateTag`)
- `DELETE /v1/tags/{tag_id}` (`deleteTag`)
- `PUT /v1/logbooks/{logbook_id}/tags/{tag_id}` (`attachLogbookTag`)
- `GET /v1/logbooks/{logbook_id}/tags` (`listLogbookTags`)
- `DELETE /v1/logbooks/{logbook_id}/tags/{tag_id}` (`detachLogbookTag`)
- The groundwork: the tag columns, the system user, the global tag seed

Not in this pass:

- `GET` and `DELETE` on one logbook, `/v1/me`, txs, providers and traits
- An API to add or change global tags. A migration changes them
- Tags inside the `Logbook` JSON, and `GET /v1/logbooks?tag=...`
- Outbox events for tag changes (future-plans item 7)

## Status

- [x] 0. Fetch, rebase on `origin/main`, add this plan
- [x] 1. Seed the system user "System Seed User"
- [x] 2. Schema: `tags.public_id`, `tags.user_id`, unique name per owner
- [x] 3. Seed the global tags
- [x] 4. `POST /v1/tags`
- [x] 5. `GET /v1/tags`
- [x] 6. `GET /v1/tags/{tag_id}`
- [x] 7. `PATCH /v1/tags/{tag_id}`
- [x] 8. `DELETE /v1/tags/{tag_id}`
- [x] 9. `PUT /v1/logbooks/{logbook_id}/tags/{tag_id}`
- [x] 10. `GET /v1/logbooks/{logbook_id}/tags`
- [x] 11. `DELETE /v1/logbooks/{logbook_id}/tags/{tag_id}`
- [x] 12. Result section

## Design

### The system user

One row in `users`, the same in every environment:

| Column            | Value                         | Why                                                         |
|-------------------|-------------------------------|-------------------------------------------------------------|
| `id`              | `999`                         | Inserted with `OVERRIDING SYSTEM VALUE`. Fixed everywhere    |
| `google_subject`  | `system:seed`                 | A Google `sub` is digits only, and dev login makes `dev:...` |
| `email`           | `system-seed@logbook.invalid` | RFC 2606 keeps `.invalid` for names that never resolve      |
| `display_name`    | `System Seed User`            | A reader of the database sees at once what the row is       |
| `public_url_slug` | `system`                      | `system` goes into the reserved slug list                   |

- `users` has no first name column. `display_name` holds the name.
- No login can make a session for this user, so no request can change or delete its tags, or delete the user.
- The Kotlin constant `SYSTEM_SEED_USER_ID = 999L` in `slices/users` names the ID. The `.sq` queries take it as the
  parameter `:system_seed_user_id`, so no query holds a bare `999`.
- `users.id` is `GENERATED ALWAYS AS IDENTITY`, and its sequence does not know about a row inserted with
  `OVERRIDING SYSTEM VALUE`. Without a fix, the 999th signup fails with a duplicate key. The seed migration moves
  the sequence to `GREATEST(1000, max(id) + 1)`, so real users get 1000 and up.
- A later query that lists or counts users must skip `id = 999`.

### Owners and global tags

- `tags.user_id` is the owner. It is `NOT NULL`.
- `tags.is_global_tag boolean NOT NULL DEFAULT false` marks a global tag, so a query reads `WHERE is_global_tag`.
- `CHECK (is_global_tag = (user_id = 999))` keeps the flag and the owner in step. A global tag always belongs to the
  System Seed User, and a tag of the System Seed User is always global.
- A user sees the global tags and their own tags. Another user's tag is 404.
- A user may rename or delete only their own tags. A global tag gives 403 `tag_read_only`.
- A user can apply a global tag or their own tag to their own logbook.
- When a user is deleted, the FK cascade deletes their tags, and the links from their logbooks.

### Names

- 1 to 50 characters. Blank is `name_invalid`. Over 50 is `too_long`.
- `tags.name` is `citext`, so `car` and `Car` are the same name.
- Unique index `tags_user_id_name_key ON tags (user_id, name)`. Two users can each have a tag named `Boat`.
- A user cannot create or rename a tag to the name of a global tag. The insert and the rename check this in SQL.
- A name that is taken is 409 `tag_name_taken`.
- A new global tag in a later seed can have the same name as an older user tag. Both stay. The user can rename theirs.

### Tag JSON

```json
{
  "id": "tag_3ZK8M1QW7T4HC",
  "object": "tag",
  "name": "Car",
  "is_global_tag": true,
  "created_at": "2026-12-09T14:00:00Z",
  "updated_at": "2026-12-09T14:00:00Z"
}
```

- `is_global_tag` is the column of the same name. The owner's ID is not in the JSON.
- A delete returns `{ "id": "tag_...", "object": "tag", "deleted": true }`. A second delete is 404.

### The seeds

- `V9__seed_system_seed_user.sql` inserts the system user. It is a versioned migration, because the code
  depends on the row and the row never changes.
- `R__seed_global_tags.sql` inserts the global tag list for the system user, with `ON CONFLICT DO NOTHING`. The first
  list: `Car`, `Truck`, `Motorcycle`, `Boat`, `RV`, `House`, `Cottage`.
- Flyway runs a repeatable migration after the versioned ones, and again each time its checksum changes. To add a
  global tag, add it to the list.
- A name that leaves the list stays in the database, because logbooks can use it. A versioned migration removes or
  renames a global tag.
- The seeds run in `dev`, `test`, `staging` and `prod` in the same way, before the app serves its first request.
  Every Testcontainers database has them too.

### Logbook links

- The logbook is found with `LogbookRepository.findForUser`. Another user's logbook is 404.
- `PUT` attaches. It returns 204, and a second `PUT` is also 204 (`ON CONFLICT DO NOTHING`).
- `DELETE` detaches and returns 204. A tag that is not on the logbook is 404, the same as a second logbook delete.
- A wrong prefix is 400 `id_invalid`.
- The logbook tag list is ordered by name and has no pages yet. It uses the list shape with `has_more: false`.

### Tag list

- Global and own tags together, ordered by `name ASC, id ASC`. A later seed can make one name appear twice, so `id`
  is the tiebreak.
- `limit`, `starting_after` and `ending_before` work as for logbooks. The cursor tag must be one the user can see,
  or the result is `cursor_invalid`.

## The commits

### 0. Rebase and plan

- `git fetch origin`, `git rebase origin/main`.
- Add this file. In `planning/1-planning-api.md`, add the tag endpoints, the `tag_` ID row, the error codes
  `tag_name_taken` and `tag_read_only`, and `system` in the reserved slugs. In `planning/0-erd-plan.md`, replace
  "Admins and automation add tags" with the owner and global rules.

### 1. Seed the system user

- `V9__seed_system_seed_user.sql`: `INSERT INTO users (id, ...) OVERRIDING SYSTEM VALUE VALUES (999, ...)`,
  then `SELECT setval(pg_get_serial_sequence('users', 'id'), GREATEST(1000, (SELECT max(id) FROM users) + 1),
  false)`.
- `SchemaTest`: after `migrate()`, a new user gets an ID above 999.
- `SchemaTest`: the row exists after `migrate()`, with the values in the table above.
- `DevLoginTest`: `?user=` cannot make the subject `system:seed`.

### 2. Schema for tags

One migration for each step, so each follows the zero-downtime ADR. `tags` has no rows in any environment, and no
running code writes to it. The commit body says so, because two steps rely on it:

- `V10__add_tags_public_id.sql`: `public_id bigint NOT NULL DEFAULT random_public_id()`, with `SET lock_timeout`. The
  volatile default rewrites the table, which is safe when it is empty.
- `V11__create_tags_public_id_key.sql` with `.sql.conf` (`executeInTransaction=false`):
  `CREATE UNIQUE INDEX CONCURRENTLY tags_public_id_key ON tags (public_id)`.
- `V12__add_tags_user_id.sql`: `user_id bigint NOT NULL`. A `NOT NULL` column with no default fails on a table
  with rows, so this needs the empty table too.
- `V13__add_tags_user_id_fkey.sql`: `REFERENCES users (id) ON DELETE CASCADE NOT VALID`, then
  `V14__validate_tags_user_id_fkey.sql`.
- `V15__create_tags_user_id_name_key.sql` with `.sql.conf`: `CREATE UNIQUE INDEX CONCURRENTLY ... (user_id, name)`.
- `V16__drop_tags_name_key.sql`: drop the old unique constraint on `name` alone.
- `V17__add_tags_is_global_tag.sql`: `is_global_tag boolean NOT NULL DEFAULT false`, and the `CHECK` on the owner as
  `NOT VALID`. `V18__validate_tags_is_global_tag_check.sql` validates it.
- `publicId()`, `userId` and `isGlobalTag` on `Tags` in `Tag.kt`, then `mise run app_db_comments`.
- The new columns in `V1__sqldelight_final_schema.sqm`. `mise run app_db_dump_schema test` updates
  `db/test_schema.sql`.
- `IdPrefix.TAG("tag_")` in `db/PublicId.kt`.
- `SchemaTest`: two users can each have `Boat`, one user cannot have `Boat` and `boat`, a tag with no owner fails,
  and `is_global_tag` that does not match the owner fails.

### 3. Global tag seed

- `R__seed_global_tags.sql`: `INSERT INTO tags (user_id, is_global_tag, name) VALUES (999, true, 'Car'), ...
  ON CONFLICT (user_id, name) DO NOTHING`.
- `SchemaTest`: each seed name is a tag with `is_global_tag`, and a second `migrate()` adds no rows.
- One line in `docs/arch-decision-record/db-migrations.md`: reference data goes in a repeatable `R__` file.
- Check that `mise run docs_erd` and `app_db_dump_schema` still pass. `pg_dump --schema-only` leaves out the rows.

### 4. `POST /v1/tags`

- `Tags.sq`: `insertForUser`, an `INSERT ... SELECT ... WHERE NOT EXISTS (...) RETURNING *`. The `NOT EXISTS`
  looks for a tag with `is_global_tag` and the same name. No row back means a global tag has the name.
- `TagRepository.create(userId, name)` wraps it in `retryOnPublicIdCollision("tags_public_id_key")`, and turns
  `tags_user_id_name_key` or no row into `tag_name_taken`. It replaces `create(name)`. Update `SchemaTest`.
- The `NOT EXISTS` casts the name to `citext`. JDBC sends a `varchar`, and `citext = varchar` compares as
  case-sensitive text.
- `ProblemType.TAG_NAME_TAKEN` (409).
- `slices/tags/TagRoutes.kt` with `Route.tagRoutes(tags)`, `TagResponse` and `Tag.toResponse()`, in the style of
  `LogbookRoutes.kt`. `Tag` gets `publicId` and `userId`. `Repositories` gets `tags`.
- Spec: the path, `Tag`, `TagCreate`, the 409.
- `TagApiTest`: 201, the same name in another case is 409, a global name is 409, no session is 401.
- `src/e2eTest/hurl/tags.hurl`: a new dev user creates `Boat trailer`, a duplicate is 409, `Car` is 409.

### 5. `GET /v1/tags`

- `Tags.sq`: `selectVisibleFirstPage`, `selectVisiblePageAfter`, `selectVisiblePageBefore`, and `selectVisible`
  for the cursor. Each has `WHERE (user_id = :user_id OR is_global_tag)`.
- Reuse `listParams(IdPrefix.TAG)`, `Page`, `toListResponse` and `cursorNotInList` from `api/Lists.kt`.
- Spec: `TagList`. Tests: a new user sees only the global tags, paging forward and back, another user's tags never
  show, and another user's tag as a cursor is `cursor_invalid`.
- Hurl: right after the first login, the list has `Car` with `is_global_tag: true`.

### 6. `GET /v1/tags/{tag_id}`

- `TagRepository.findVisible(userId, publicId)` on `selectVisible`. Reuse `pathId("tag_id", IdPrefix.TAG)`.
- Tests: own tag, global tag, another user's tag is 404, an `lb_` ID is `id_invalid`.

### 7. `PATCH /v1/tags/{tag_id}`

- `Tags.sq`: `renameOwn` with `WHERE user_id = :user_id AND public_id = :public_id`, and the same global name check
  as the insert.
- `TagRepository.rename` reads the tag first and returns a `TagChange`: global is 403 `tag_read_only`, not visible
  is 404, and a taken name is 409. It compares the old and new name as Kotlin strings, so the exact same name writes
  nothing and a change of case only (`boat` to `Boat`) saves.
- `ProblemType.TAG_READ_ONLY` (403).
- Only `name` is writable. `id`, `object`, `is_global_tag`, `created_at` and `updated_at` are `field_read_only`.
- Tests: rename, same name leaves `updated_at`, case-only rename saves, a taken name is 409, a global tag is 403.

### 8. `DELETE /v1/tags/{tag_id}`

- `Tags.sq`: `deleteOwn` by owner and ID. The FK cascade removes the tag from every logbook.
- `TagRepository.delete` reads the tag first: a global tag is 403, a tag the user cannot see is 404.
- Spec: `DeletedTag`. Tests: delete, then `GET` and a second delete are 404, a global tag is 403.

### 9. `PUT /v1/logbooks/{logbook_id}/tags/{tag_id}`

- `Tags.sq`: the existing `tag` query. `TagRepository.tag(logbookId, tagId)` takes the internal IDs of a logbook
  from `findForUser` and a tag from `findVisible`.
- `logbookTagRoutes` in `TagRoutes.kt` mounts next to `logbookRoutes`. The `/{logbook_id}` stubs are unchanged.
- Tests and Hurl: attach a global tag and an own tag, a second `PUT` is 204, another user's tag or logbook is 404.

### 10. `GET /v1/logbooks/{logbook_id}/tags`

- Reuse `selectForLogbook`, with `is_global_tag` from its column. `TagRepository.tagsFor` stays on the internal ID.
- Spec: `TagList`. Tests: the attached tags are in the list by name, and a deleted own tag is gone from it.

### 11. `DELETE /v1/logbooks/{logbook_id}/tags/{tag_id}`

- `TagRepository.untag` stays. `false` means 404.
- Tests and Hurl: detach is 204, a second detach is 404, the logbook list no longer has the tag.

### 12. Result

- Fill in the checks that passed and what changed from this plan, as in `3-api-impl-firstpass.md`.

## Result

The second pass is done. A signed-in user can create, list, read, rename and delete their own tags, use the seven
global tags, and put tags on their own logbooks and take them off. The commits are on the branch and are not pushed
yet.

### Changes from the first draft

The step text above shows the final design. It changed from the first draft in these places:

- Step 2: `TagRepository.create` took the owner in this step, not in step 4. Once `tags.user_id` was `NOT NULL`,
  an insert without an owner failed.
- Step 4: the global name check casts the name to `citext`. Without the cast, `car` passed the check for `Car`.
  `SchemaTest` and `TagApiTest` found it.
- Step 5: the page queries cast the cursor name to `citext` for the same reason, so the pages follow the
  case-insensitive order of the list.
- Step 7: `ProblemType.TAG_READ_ONLY` came with its first use, in step 7, not in step 4. The rename compares names in
  Kotlin and returns a `TagChange`. The `name::text <> :name` in SQL was not needed.
- Step 8: the delete reuses `TagChange`.
- Step 10: `selectForLogbook` orders by `name, id`, the same order as `GET /v1/tags`.

### Checks that passed

On 2026-12-09, after step 11, in an AI session:

- `mise run test_unit`: 86 tests passed, and none were skipped.
- `mise run lint_only`, with Redocly on the spec.
- `mise run test_hurl` against `mise run app_dev`: 4 files and 73 requests. `tags.hurl` makes 49 of them.
- `mise run app_db_migrate` applied `V9` to `V18` and the seed to the dev database, and
  `mise run app_db_dump_schema dev` matched `db/test_schema.sql`.
- Each mise task ran in a Rex pane beside the session, and the pane closed when the task ended.

`mise run test_everything` passed after these checks, in a Rex pane. Every step passed: lint, compile, 86 unit tests,
8 e2e tests, no skipped tests, the image build, and `catchall_image_smoke`, which ran the 73 Hurl requests against
the image.

### Known problem: the spec description

`info.description` in `documentation.yaml` still says that every operation under `/v1` is a stub. That has been
wrong since the first pass. The next spec change should fix it.

### Next

The logbook endpoints still to build are `GET` and `DELETE` on one logbook. Tags could also appear in the
`Logbook` JSON, and `GET /v1/logbooks?tag=...` could filter by tag. Outbox events for tag changes wait for the outbox
table (future-plans item 7).

## Code to reuse

- `RequestBody`, `receiveRequestBody` and `pathId` in `api/Requests.kt`
- `listParams`, `toListResponse` and `cursorNotInList` in `api/Lists.kt`
- `ProblemException` and `respondProblem` in `api/response/Problem.kt`
- `retryOnPublicIdCollision` and `isUniqueViolation` in `db/Constraints.kt`
- `io` and `inTransaction` in `db/Transactions.kt`
- `LogbookRepository.findForUser` for every logbook in a path
- `apiTestModule`, `cookieClient` and `devLogin` in `testing/ApiTestModule.kt`

## Checks for each commit

- `intellij` `lint_files` on the changed Kotlin files
- `mise run lint_only`, which also runs Redocly on the spec
- `mise run test_unit`
- `mise run test_hurl` against `mise run app_dev`
- After step 11, the user runs `mise run test_everything`
