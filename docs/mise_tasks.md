# Mise Tasks

Tasks in [`mise.toml`](../mise.toml) use underscore prefixes (`app_`, `docs_`, `test_`) for shell autocomplete. Each prefix answers **"What am I trying to do?"** (the user's goal, not the underlying tool such as `docker_` or `gradle_`), and any task involving tests starts with `test_` (except `catchall_` steps reserved for `test_everything`).

| Task | Purpose |
|---|---|
| `app_build` | Build the runnable fat jar (`build/libs/logbook-all.jar`) |
| `app_clean` | Remove build and generated OpenAPI doc outputs |
| `app_db_migrate` | Run Flyway migrations against the local Compose Postgres database |
| `app_db_shell` | Open a `pgcli` shell on the local Compose Postgres database |
| `app_dev` | Run the app in dev mode with auto-reload |
| `app_health` | Check the local app `/health` endpoint |
| `app_image_build` | Build the multi-platform container image without starting services |
| `app_logs` | Follow logs from the local Compose stack |
| `app_services_only` | Start local backing services only (postgres, redis, vault) |
| `app_stack` | Build and start the full app stack (backing services + app container) |
| `app_stop` | Stop the local Compose app and backing services |
| `test_unit` | Run unit and integration tests as the `test` environment |
| `test_e2e` | Boot the fat jar as `test` and assert every log line is JSON |
| `test_e2e_all` | Boot the fat jar once per environment (`dev`, `test`, `staging`, `prod`) |
| `test_everything` | Run every check in order: lint, OpenAPI lint, compile, tests, e2e, image build, smoke |
| `db-comments` | Write and apply the next Flyway migration for Exposed `.comment()` updates |
| `db-docs` | Migrate Postgres with Flyway and generate `build-docs/erd` docs via `tbls` |
| `docker-clean` | Prune Colima containers, images, volumes, and build cache |
| `git_commit` | Have Claude write and make a commit following `AGENTS.md` |
| `lint_fix` | Apply `hk` auto-fixes across tracked files |
| `lint_only` | Check every tracked file with `hk` without modifying files |
| `mcp-setup` | Build the Serena symbol index for the `serena` MCP server |
| `openapi-lint` | Lint `src/main/resources/openapi/documentation.yaml` with Redocly CLI |
| `selfheal_fix_serena` | Stop stale Serena processes blocking this worktree and rebuild the index |
