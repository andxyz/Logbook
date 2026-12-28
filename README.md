# Logbook

## Timeline

Loosey Goosey Timeline for mere mortals

```mermaid
timeline
    title Logbook features and architectural decisions, 2026
    section Foundation
        Nov 19 : Kotlin and Ktor backend with Postgres, Redis and Vault
        Nov 22 : Docker runs on Colima, without Docker Desktop
        Nov 27 : Structured JSON logs in each environment
        Dec 1 to 2 : Vault secrets and typed TOML config, checked at boot
    section Schema and checks
        Dec 3 : Core schema of users, logbooks, txs and tags
              : Flyway owns every schema change
              : Money is NUMERIC(19,4) with a currency code
              : Zero-downtime migration rules
        Dec 4 : One task, test_everything, runs every check
              : The OpenAPI spec is the contract for /v1
    section API
        Dec 6 : Prefixed public IDs, such as lb_3ZK8M1QW7T4HC
              : Every error is problem+json (RFC 9457)
              : Logbooks API
              : SQLDelight replaces Exposed for all queries
        Dec 8 : Vertical slices hold the business code
        Dec 9 : Tags API with global tags
              : nginx and mkcert give local TLS
        Dec 10 : Providers are rows, not enum values
               : Txs API with soft delete
    section Demo, auth and front-end
        Dec 12 : Demo seed data with 7 users
        Dec 13 : /v1 accepts a bearer API token or the session cookie
               : Each worktree has its own host ports
        Dec 14 : Three SvelteKit apps, served by the Kotlin app
               : The production image holds the front-end, without Node
        Dec 25 : Design system, shown in Storybook
```

## Architecture and decision records

- [Database migrations with Flyway](docs/arch-decision-record/db-migrations.md)
- [Money in Postgres](docs/arch-decision-record/db-money.md)
- [Zero-downtime database migrations](docs/arch-decision-record/db-zero-downtime.md)
- [SQL with SQLDelight](docs/arch-decision-record/db-sqldelight.md)
- [Front-end as three SvelteKit apps in a pnpm workspace](docs/arch-decision-record/frontend-sveltekit-apps.md)
- [Design system with Tailwind CSS and Storybook](docs/arch-decision-record/frontend-design-system.md)
- [Diagrams as Mermaid fences, checked with agentic-mermaid](docs/arch-decision-record/docs-mermaid-diagrams.md)

## Outline

The purpose of this application is to provide a way for an end-user to manage "logbooks".

- See [`docs/application-purpose.md`](docs/application-purpose.md) for more information, if interested.
- See [`docs/application-feature-listing.md`](docs/application-feature-listing.md) (pending)

## 1a. Docker Setup (macOS, Apple Silicon)

See [`support/osx_m4/README.md`](support/osx_m4/README.md) to set up Docker on Colima with [`bin/osx-setup-docker.go`](bin/osx-setup-docker.go).

## 1b. Local develop docker cert setup (TODO: AI messy, human needs to merge 1a and 1b)

For first time devs, we also need certs.
However, the cert magic did not make it into `bin/osx-setup-docker.go` yet, it is a WIP as we iron out multi work tree and multi docker compose with 3 new SvelteKitApps (and their dev reload vite servers)

```shell
mise install
## cert dance
mise exec -- mkcert -install   # once per machine: trusts the mkcert CA in the macOS keychain and the mise Java
mise run setup_local_tls       # makes or renews the shared certificate in LOGBOOK_TLS_DIR
```

See [`support/osx_m4/Certs-and-Ports.md`](support/osx_m4/Certs-and-Ports.md)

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

## Front-end (see section 3)
mise run app_frontend_build             # build the three SvelteKit apps to frontend/dist, where the Kotlin app reads them
mise run app_dev_frontend               # Vite dev server of the customer app with hot reload (or: admin, www, all)
mise run app_dev_storybook              # Storybook, the playground of the front-end components
mise run setup_frontend_lockfile        # update frontend/pnpm-lock.yaml after a change of a package.json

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
mise run test_hurl                      # Hurl tests of the API and the front-end pages in src/e2eTest/hurl, through nginx
mise run test_frontend_types            # svelte-check for the front-end
mise run test_frontend_bundle_size      # gzip size of each SvelteKit app against frontend/bundle-budget.json
mise run test_frontend_token_contrast   # contrast of the theme colors
mise run test_frontend_stories          # each story as a test in Chromium, with axe
mise run test_frontend_snapshots        # look and accessibility tree of each story (-- --update-snapshots accepts a new look)
mise run test_browser                   # Playwright smoke test of the SvelteKit apps through nginx (start the Kotlin app first)

# Testing AI. Live in fear of changes. Every test check we can think of, in order: lint, compile, front-end types and size, tests, e2e,
# image build, image smoke with hurl and the browser test
mise run test_everything
```

- Demo users: the app seeds 7 users with data at boot in `dev`. See [`docs/demo-users.md`](docs/demo-users.md)
- Google sign-in needs an OAuth client that a Workspace administrator makes by hand. The steps are in part 1 of
  [`planning/11a-login-local-dev.md`](planning/11a-login-local-dev.md). Without it, the app still boots, and you sign
  in with the dev login
- Health: [`https://api.logbook.localhost/health`](https://api.logbook.localhost/health) (`mise run app_health`)
- Swagger UI: [`https://api.logbook.localhost/swagger`](https://api.logbook.localhost/swagger), spec at
  [`/openapi`](https://api.logbook.localhost/openapi). Swagger links are available only in dev (`APP_OPENAPI_DOCS=true`)
- Config: [`src/main/resources/application.toml`](src/main/resources/application.toml), with per-environment overrides in:
  - [`application-dev.toml`](src/main/resources/application-dev.toml),
  - [`application-test.toml`](src/main/resources/application-test.toml),
  - [`application-staging.toml`](src/main/resources/application-staging.toml) and
  - [`application-prod.toml`](src/main/resources/application-prod.toml)

## 3. Front-end: three SvelteKit apps in a pnpm workspace

The front-end is in [`frontend/`](frontend). It has a public site (`www`), a customer app (`app`) and an admin app
(`admin`). Each one is its own SvelteKit app, and a link from one to another is a full page load. The Kotlin app
serves the built files, so no Node process runs in production.

| SvelteKit app | Address | What the build makes |
|---|---|---|
| `www` | `https://www.logbook.localhost` | Each page as HTML. The runtime starts on the page later |
| `app` | `https://app.logbook.localhost` | A single-page app. The login page at `/login` is HTML |
| `admin` | `https://app.logbook.localhost/admin` | A single-page app |

- The nginx port shows the built pages of `frontend/dist`. Run `mise run app_frontend_build` after a change.
- `mise run app_dev_frontend` shows one SvelteKit app from source with hot reload, on its own port. It sends every other
  request to the Kotlin app. `mise run app_urls` prints the addresses.
- `mise run app_dev_storybook` shows each component in each state, with no Kotlin app. To add a component, follow
  [`docs/ui-components.md`](docs/ui-components.md).
- Use `app_dev_onlocal_fs` for the Kotlin app during front-end work. An `app` container serves the pages of its image.
- The decision is in [`docs/arch-decision-record/frontend-sveltekit-apps.md`](docs/arch-decision-record/frontend-sveltekit-apps.md),
  and the plan is in [`planning/10-frontend-impl-firstpass.md`](planning/10-frontend-impl-firstpass.md).

## 4. Install these plugins in IntelliJ IDEA

IntelliJ IDEA asks you to install ktfmt, SQLDelight and Mise when you open the project, because
[`.idea/externalDependencies.xml`](.idea/externalDependencies.xml) requires them. Install the others by hand.

- [ktfmt](https://plugins.jetbrains.com/plugin/14912-ktfmt) (required): [`.idea/ktfmt.xml`](.idea/ktfmt.xml) sets it to match `mise run lint_fix`
- [SQLDelight](https://plugins.jetbrains.com/plugin/8191-sqldelight) (required): for the `.sq` and `.sqm` files
- [Mise](https://plugins.jetbrains.com/plugin/24904-mise) (required): for `mise.toml` and the tasks in `tasks/`
- [IDE Index MCP Server](https://plugins.jetbrains.com/plugin/29174-ide-index-mcp-server): gives AI agents the code index of the IDE
- [Hurlevent](https://plugins.jetbrains.com/plugin/33180-hurlevent): for the Hurl tests in `src/e2eTest/hurl`
- [Nginx Configuration](https://plugins.jetbrains.com/plugin/15461-nginx-configuration): for `config/nginx.conf.template`
- [Svelte](https://plugins.jetbrains.com/plugin/12375-svelte): for the `.svelte` files in `frontend/`
