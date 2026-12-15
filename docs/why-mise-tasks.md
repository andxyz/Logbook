# Mise Tasks

Tasks in [`tasks/backend-tasks.toml`](../tasks/backend-tasks.toml) and [`tasks/frontend-tasks.toml`](../tasks/frontend-tasks.toml)
start with an underscore prefix, so shell autocomplete groups them.
The task should answer **"What am I trying to do?"**.
It names the goal, not the tool (no `docker_` or `gradle_`).
Better names are "app_build", "test_everything", "docs_erd", "setup_"

| Prefix | Goal |
|---|---|
| `app_` | Build, run and inspect the app and its local Compose stack |
| `catchall_` | Run one step of `test_everything`. Only `test_everything` uses these tasks |
| `cleanup_` | Free local disk space. Human developers run these tasks |
| `docs_` | Write generated docs |
| `ez_` | Do a common job in one step. Only human developers run these tasks, never AI agents |
| `lint_` | Check or fix the format of tracked files |
| `selfheal_` | Unblock an AI agent that is stuck, for example on a stale Serena process |
| `setup_` | Set up local tools |
| `test_` | Run tests. Every task that runs tests starts with `test_`, except the `catchall_` steps |

## Mise descriptions

Each `description` is beside the task in `tasks/backend-tasks.toml` or `tasks/frontend-tasks.toml`.
Maintaining the table below will be annoying, but at least it shows the current thinking.

```shell
# The contents of the following table comes from formatting the output of
mise tasks --all
```

| Task | Purpose |
|---|---|
| `app_build` | Builds the fat jar to run the app with plain `java -jar` |
| `app_clean` | Removes build outputs and generated OpenAPI docs for a fresh build |
| `app_db_comments` | Writes the Exposed `.comment()` texts into the Flyway migrations, then updates `db/test_schema.sql` and the Compose Postgres |
| `app_db_dump_schema` | Dumps the schema of one environment to `db/<env>_schema.sql` and diffs it with `db/test_schema.sql` |
| `app_db_migrate` | Applies new Flyway migrations to the local Compose Postgres |
| `app_db_shell` | Opens a `pgcli` shell on the local Compose Postgres |
| `app_dev_frontend` | Starts the Vite dev server of one front-end app in the foreground: `app` (default), `admin`, `www` or `all` |
| `app_dev_incontainer` | Builds and starts only the app container, against the services from `app_services_only` |
| `app_dev_onlocal_fs` | Runs the app on the host with auto-reload for fast local edits |
| `app_frontend_build` | Builds every front-end app to `frontend/dist` |
| `app_health` | Checks that the local app is up through its `/health` endpoint |
| `app_image_build` | Builds the multi-platform app image without starting services |
| `app_logs` | Follows the logs of the local Compose stack |
| `app_services_only` | Starts only the backing services, for `app_dev_onlocal_fs` or `app_dev_incontainer` |
| `app_stack` | Builds and starts the backing services and the app container |
| `app_stop` | Stops the local app container and backing services |
| `app_urls` | Prints the addresses of the local Compose stack of this checkout or worktree |
| `catchall_compile` | Catchall task for `test_everything`: finds compile errors before any test runs |
| `catchall_image_build` | Catchall task for `test_everything`: builds the multi-platform app image |
| `catchall_image_smoke` | Catchall task for `test_everything`: checks the built image answers `/health` and passes `test_hurl` and `test_browser` |
| `catchall_test_no_skips` | Catchall task for `test_everything`: fails if the last test run skipped tests |
| `cleanup_disk` | Cleanup task to free Colima disk space |
| `docs_erd` | Generates ERD documentation in `build-docs/erd` |
| `ez_git_commit` | Ez task for humans: Claude commits the staged changes per `AGENTS.md` |
| `lint_fix` | Fixes what `hk` can fix, then reports what is left |
| `lint_only` | Checks every tracked file before a commit, without changes |
| `selfheal_fix_serena` | Selfheal task to unblock Serena when stale processes hold this worktree |
| `setup_frontend_browser` | Setup task to download the Chromium of Playwright for `test_browser` |
| `setup_frontend_deps` | Setup task to install the front-end packages from `frontend/pnpm-lock.yaml` |
| `setup_frontend_lockfile` | Setup task to update `frontend/pnpm-lock.yaml` after a change of a `package.json` |
| `setup_serena_index` | Setup task to build the Serena symbol index for the `serena` MCP server |
| `setup_worktree_ports` | Setup task to give a linked worktree its own block of host ports in `.env` |
| `test_browser` | Runs the Playwright smoke test of the front-end apps through nginx. Start the Kotlin app first, as for `test_hurl` |
| `test_e2e` | Boots the fat jar as the test environment and checks every log line is JSON |
| `test_e2e_all` | Runs `test_e2e` once for each environment: `dev`, `test`, `staging`, `prod` |
| `test_frontend_bundle_size` | Fails when the JS and CSS of a front-end app are over the gzip budget in `frontend/bundle-budget.json` |
| `test_frontend_types` | Checks the types of the front-end with svelte-check |
| `test_hurl` | Runs the Hurl tests of the API and of the front-end pages against the app through nginx |
| `test_everything` | Runs every check in order and stops at the first failure |
| `test_unit` | Runs unit and integration tests as the test environment |
