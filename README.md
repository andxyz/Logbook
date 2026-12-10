# Logbook

The purpose of this application is to provide a way for an end-user to manage "logbooks"

See `docs/application-purpose.md` for more information, if interested.

## 1. Docker Setup (macOS, Apple Silicon)

See [`support/osx_m4/README.md`](support/osx_m4/README.md) to set up Docker on Colima with `bin/osx-setup-docker.go`.

## 2. Application Runtime Notes, Ktor+Kotlin: Ktor 3.6+ / Kotlin 2.4+ web app on Gradle 9.4+ / Java 25+ JVM

```sh
mise run app_services_only              # postgres, redis, vault, nginx (docker compose up -d)
mise run app_stack                      # deps + app image (linux/arm64 + linux/amd64)
mise run app_stop                       # stop local compose app and backing services
mise run app_dev_onlocal_fs             # dev mode with auto-reload
mise run app_dev_incontainer            # build and start only the app container (start services first)
mise run app_db_migrate                 # run Flyway migrations against compose Postgres
mise run app_db_shell                   # pgcli in docker-compose Postgres
mise run app_db_comments                # Exposed .comment() texts into the Flyway migrations
mise run app_db_dump_schema test        # pg_dump of the Flyway schema to db/test_schema.sql (dev, staging, prod: diff with it)
mise run test_e2e_all                   # once per env: dev, test, staging, prod
mise run test_hurl                      # Hurl API tests in src/e2eTest/hurl against the app on 127.0.0.1:8080
mise run test_everything                # every check in order: lint, compile, tests, e2e, image build, image smoke + Hurl
```

- Health: `http://localhost:8080/health` (`mise run app_health`)
- Swagger UI: `http://localhost:8080/swagger`, spec at `/openapi`. Both are on only in dev (`APP_OPENAPI_DOCS`)
- Config: `src/main/resources/application.toml`, with per-environment overrides in `application-{dev,test,staging,prod}.toml`

## 3. Local develop mise setup

```shell
mise install
mise exec -- mkcert -install   # once per machine: trusts the mkcert CA in the macOS keychain and the mise Java
mise run setup_local_tls       # makes or renews the shared certificate in LOGBOOK_TLS_DIR
mise run setup_serena_index    # builds index of Kotlin code for the serena MCP server (currently local wt cli fires the hook for this)
mise run lint_only             # run hk full lint
mise run lint_fix              # run hk full fix
mise tasks --all               # list all tasks
```

`app_dev_onlocal_fs` connects to the Compose services over TLS at `*.logbook.localhost`, for example
`https://vault.logbook.localhost` and `postgres.logbook.localhost:5432`. macOS resolves these names to `127.0.0.1`, so
`/etc/hosts` needs no change.

`https://backend.logbook.localhost` reaches the app from `app_stack`, `app_dev_incontainer` or `app_dev_onlocal_fs`.
nginx first tries the `app` container. When that container does not run, nginx sends the request to
`app_dev_onlocal_fs` at `host.docker.internal:8080`.

- `mkcert -install` asks for your password, because it adds the CA to the System keychain. Firefox also needs
  `brew install nss`.
- All worktrees share one certificate in `LOGBOOK_TLS_DIR`, which defaults to `~/.local/share/logbook/tls`. The tasks
  that start Compose run `setup_local_tls` first.
- When mise installs a new Java, a `postinstall` hook adds the mkcert CA to its truststore.
- Keep worktrees under `$HOME`. Colima mounts only `$HOME` into the VM.

## 4. Install these plugins in IntelliJ IDEA

- [ktfmt](https://plugins.jetbrains.com/plugin/14912-ktfmt): `.idea/ktfmt.xml` sets it to match `mise run lint_fix`
- [IDE Index MCP Server](https://plugins.jetbrains.com/plugin/29174-ide-index-mcp-server)
- [mise](https://plugins.jetbrains.com/plugin/24904-mise)
- [SQLDelight](https://plugins.jetbrains.com/plugin/8191-sqldelight)
