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
docker compose up -d            # postgres, redis, vault
docker compose --profile app up -d --build    # deps + app image (linux/arm64 + linux/amd64)
./gradlew run --console=auto            # dev mode with auto-reload (or `mise run dev`)
mise run test                           # APP_KTOR_ENV=test; Testcontainers tests are skipped when Docker is unavailable
mise run e2e                            # boots the fat jar as the test env and checks the logs are JSON
mise run e2e-all                        # same, once per env: dev, test, staging, prod
mise run test_everything                # every check in order: lint, compile, tests, e2e, image build, image smoke test
mise run db-comments                    # after a .comment() change: writes the next Flyway migration with the comments
mise run db-docs                        # build-docs/erd/README.md: tables, column comments and a Mermaid ERD
./gradlew buildFatJar --console=auto    # build/libs/logbook-all.jar
```

- Swagger UI: `http://localhost:8080/swagger`, spec at `/openapi`. Both are on only in dev (`APP_OPENAPI_DOCS`)
- `mise run openapi-lint` checks `src/main/resources/openapi/documentation.yaml` with Redocly CLI
- Config: `src/main/resources/application.toml`, with per-environment overrides in `application-{dev,test,staging,prod}.toml`

## 3. Local develop mise setup

```shell
mise install
mise run mcp-setup   # build the Serena index of the Kotlin and TOML files for the serena MCP server
mise run selfheal_fix_serena   # stop stale Serena processes that block this worktree's Serena
mise run lint_only   # check every tracked file with hk, change nothing
mise run lint_fix    # apply the hk fixes, then report what is left
```

## 4. Install these plugins in IntelliJ IDEA

- [ktfmt](https://plugins.jetbrains.com/plugin/14912-ktfmt): `.idea/ktfmt.xml` sets it to match `mise run lint_fix`
- [IDE Index MCP Server](https://plugins.jetbrains.com/plugin/29174-ide-index-mcp-server)
- [mise](https://plugins.jetbrains.com/plugin/24904-mise)
- [SQLDelight](https://plugins.jetbrains.com/plugin/8191-sqldelight)
