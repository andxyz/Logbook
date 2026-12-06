# Logbook

The purpose of this application is to provide a way for an end-user to manage "logbooks"

see `docs/application_purpose.md` for more information if interested.

## 1. Docker Setup (macOS, Apple Silicon)

Docker runs on Colima (vz + virtiofs) with a buildx `multi` builder. Config files live in `support/osx_m4/`; see [`support/osx_m4/docker-setup.md`](support/osx_m4/docker-setup.md).

```sh
mise x -- go run bin/osx-setup-docker.go --dry-run   # suggested: preview every action, change nothing
mise x -- go run bin/osx-setup-docker.go --help      # lists steps; --skip a,b skips them
mise x -- go run bin/osx-setup-docker.go             # prompts yes/no (y/n) per step
```

## 2. Application Runtime: Ktor 3.6 / Kotlin 2.4 web app on Java 25

```sh
mise run app_services_only              # postgres, redis, vault (docker compose up -d)
mise run app_stack                      # deps + app image (linux/arm64 + linux/amd64)
mise run app_stop                       # stop local compose app and backing services
mise run app_dev                        # dev mode with auto-reload (./gradlew run --console=auto)
mise run app_db_migrate                 # run Flyway migrations against compose Postgres
mise run app_db_shell                   # open pgcli against local compose Postgres
mise run test_unit                      # APP_KTOR_ENV=test; Testcontainers tests skip when Docker is unavailable
mise run test_e2e                       # boots the fat jar as the test env and checks logs are JSON
mise run test_e2e_all                   # same, once per env: dev, test, staging, prod
mise run test_everything                # every check in order: lint, compile, tests, e2e, image build, image smoke test
mise run app_db_comments                # after a .comment() change: writes the next Flyway migration with the comments
mise run docs_erd                       # build-docs/erd/README.md: tables, column comments and a Mermaid ERD
mise run app_build                      # build/libs/logbook-all.jar (./gradlew buildFatJar --console=auto)
```

- Health: `http://localhost:8080/health` (`mise run app_health`)
- Swagger UI: `http://localhost:8080/swagger`, spec at `/openapi`. Both are on only in dev (`APP_OPENAPI_DOCS`)
- `mise run lint_only` also checks `src/main/resources/openapi/documentation.yaml` with Redocly CLI
- Config: `src/main/resources/application.toml`, with per-environment overrides in `application-{dev,test,staging,prod}.toml`

## 3. Local develop mise setup

```shell
mise install
mise run setup_serena_index    # build the Serena index of the Kotlin and TOML files for the serena MCP server
mise run selfheal_fix_serena   # stop stale Serena processes that block this worktree's Serena
mise run lint_only             # check every tracked file with hk, change nothing
mise run lint_fix              # apply the hk fixes, then report what is left
mise tasks                     # list all tasks
```

Tasks in `mise.toml` use underscore prefixes (`app_`, `docs_`, `test_`) where the prefix answers **"What am I trying to do?"** (the user's goal, not the underlying tool such as `docker_` or `gradle_`), so shell autocomplete groups tasks functionally. See [`docs/mise_tasks.md`](docs/mise_tasks.md) for the full list.

## 4. Install these plugins in IntelliJ IDEA

- [ktfmt](https://plugins.jetbrains.com/plugin/14912-ktfmt): `.idea/ktfmt.xml` sets it to match `mise run lint_fix`
- [IDE Index MCP Server](https://plugins.jetbrains.com/plugin/29174-ide-index-mcp-server)
- [mise](https://plugins.jetbrains.com/plugin/24904-mise)
- [SQLDelight](https://plugins.jetbrains.com/plugin/8191-sqldelight)
