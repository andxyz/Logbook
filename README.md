# Logbook

The purpose of this application is to provide a way for an end-user to manage "logbooks".

- See [`docs/application-purpose.md`](docs/application-purpose.md) for more information, if interested.
- See [`docs/application-architecture.md`](docs/application-architecture.md) (pending)
- See [`docs/application-feature-log.md`](docs/application-feature-log.md) (pending)

## 1a. Docker Setup (macOS, Apple Silicon)

See [`support/osx_m4/README.md`](support/osx_m4/README.md) to set up Docker on Colima with [`bin/osx-setup-docker.go`](bin/osx-setup-docker.go).

## 1b. Local develop docker cert setup

For first time devs (We also need certs, however the cert stuff did not make it into `bin/osx-setup-docker.go` yet it's a WIP)

```shell
mise install
## cert dance
mise exec -- mkcert -install   # once per machine: trusts the mkcert CA in the macOS keychain and the mise Java
mise run setup_local_tls       # makes or renews the shared certificate in LOGBOOK_TLS_DIR
```

`app_dev_onlocal_fs` connects to the Compose services over TLS at `*.logbook.localhost`, for example
`https://vault.logbook.localhost` and `postgres.logbook.localhost:5432`. macOS resolves these names to `127.0.0.1`, so
`/etc/hosts` needs no change.

`https://app.logbook.localhost` and `https://api.logbook.localhost` reach the app from `app_stack`, `app_dev_incontainer`
or `app_dev_onlocal_fs`. Use `app.` in the browser and `api.` for Hurl and scripts. The session cookie is for one host only.
nginx first tries the `app` container. When that container does not run, nginx sends the request to
`app_dev_onlocal_fs` at `host.docker.internal:8080`. A linked worktree uses other ports, see
[Ports in a worktree](#ports-in-a-worktree).

- `mkcert -install` asks for your password, because it adds the CA to the System keychain. Firefox also needs
  `brew install nss`.
- All worktrees share one certificate in `LOGBOOK_TLS_DIR`, which defaults to `~/.local/share/logbook/tls`. The tasks
  that start Compose run `setup_local_tls` first.
- When mise installs a new Java, a `postinstall` hook adds the mkcert CA to its truststore.
- Keep worktrees under `$HOME`. Colima mounts only `$HOME` into the VM.

### Ports in a worktree

A linked git worktree has its own Compose stack on its own host ports, so the stacks of several worktrees run at the
same time. The main checkout keeps the default ports. `mise run app_urls` prints the addresses of the current checkout
or worktree.

| Service | Variable | Main checkout | Worktree with slot 11 |
|---|---|---|---|
| nginx HTTPS | `LOGBOOK_PORT_HTTPS` | 443 | 11443 |
| nginx HTTP redirect | `LOGBOOK_PORT_HTTP` | 80 | 11800 |
| Postgres through nginx | `LOGBOOK_PORT_DB` | 5432 | 11432 |
| Redis through nginx | `LOGBOOK_PORT_REDIS` | 6379 | 11379 |
| Vault direct | `LOGBOOK_PORT_VAULT` | 8200 | 11200 |
| App, container or host | `LOGBOOK_PORT_APP` | 8080 | 11080 |

- [`bin/setup_worktree_ports.sh`](bin/setup_worktree_ports.sh) gives a worktree the lowest free slot from 11 to 15. It
  writes the slot and the ports to the untracked `.env` of the worktree. mise and Compose read that file.
- The worktrunk `pre-start` hook runs the script. In a worktree from plain `git worktree add`, the first mise task that
  needs the ports writes the slot and stops with "Run the command again".
- The hostnames and the certificate are the same in each worktree. Only the port is different, for example
  `https://api.logbook.localhost:11443`.
- At most 5 worktrees have a slot at the same time. Remove a worktree, or its `.env`, to free its slot.

## 2. Application Runtime Notes, Ktor+Kotlin: Ktor 3.6+ / Kotlin 2.4+ web app on Gradle 9.4+ / Java 25+ JVM

```sh
## Entire app
mise run app_stack                      # deps + app image (linux/arm64 + linux/amd64)
mise run app_stop                       # stop local compose app and backing services

## Dev pieces
mise run app_services_only              # postgres, redis, vault, nginx (docker compose up -d)
mise run app_dev_onlocal_fs             # dev mode with auto-reload
## OR
mise run app_dev_incontainer            # build and start only the app container (start services first)
mise run app_urls                       # addresses and ports of this checkout or worktree

## Useful admin
mise run app_db_migrate                 # run Flyway migrations against compose Postgres
mise run app_db_shell                   # pgcli in docker-compose Postgres
mise run app_db_demo_reset              # delete the demo users, so the next app boot seeds them again

## Schema comments (A small sample of task wrappers to keep the kotlin in sync with flyway, annotating the columns in the db)
mise run app_db_comments                # Exposed .comment() texts into the Flyway migrations
mise run app_db_dump_schema test        # pg_dump of the Flyway schema to db/test_schema.sql (dev, staging, prod: diff with it)

## Linting
mise run lint_only                      # run hk full lint
mise run lint_fix                       # run hk full fix

## List all possible tasks (Some are more for DevUsers, some are more for Agents, some we both use)
mise tasks --all                        # list all tasks

## Testing (These probably need further breakdown, but right now they are big one shots)
mise run test_e2e_all                   # once per env: dev, test, staging, prod
mise run test_hurl                      # Hurl API tests in src/e2eTest/hurl against https://api.logbook.localhost

# Testing AI. Live in fear of changes. Every test check we can think of, in order: lint, compile, tests, e2e, image build, image smoke, hurl_e2e
mise run test_everything
```

- Demo users: the app seeds 7 users with data at boot in `dev`. See [`docs/demo-users.md`](docs/demo-users.md)
- Health: [`https://api.logbook.localhost/health`](https://api.logbook.localhost/health) (`mise run app_health`)
- Swagger UI: [`https://api.logbook.localhost/swagger`](https://api.logbook.localhost/swagger), spec at
  [`/openapi`](https://api.logbook.localhost/openapi). Swagger links are available only in dev (`APP_OPENAPI_DOCS=true`)
- Config: [`src/main/resources/application.toml`](src/main/resources/application.toml), with per-environment overrides in:
  - [`application-dev.toml`](src/main/resources/application-dev.toml),
  - [`application-test.toml`](src/main/resources/application-test.toml),
  - [`application-staging.toml`](src/main/resources/application-staging.toml) and
  - [`application-prod.toml`](src/main/resources/application-prod.toml)

## 4. Install these plugins in IntelliJ IDEA

- [ktfmt](https://plugins.jetbrains.com/plugin/14912-ktfmt): [`.idea/ktfmt.xml`](.idea/ktfmt.xml) sets it to match `mise run lint_fix`
- [IDE Index MCP Server](https://plugins.jetbrains.com/plugin/29174-ide-index-mcp-server)
- [mise](https://plugins.jetbrains.com/plugin/24904-mise)
- [SQLDelight](https://plugins.jetbrains.com/plugin/8191-sqldelight)
