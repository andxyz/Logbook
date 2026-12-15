# A port block for each worktree

## At a glance

Each linked git worktree runs its own Compose stack on its own host ports. The main checkout keeps its ports and URLs.
Two AI sessions in two worktrees can then run `app_services_only`, `test_hurl` and `test_everything` at the same time.

## The problem

Each worktree already had its own Compose project. The project name comes from the directory, for example
`logbooklb-19platy`, so containers, the network and the `postgres-data` volume did not collide.

Three things were machine-wide:

- The fixed host ports in `compose.yaml`: nginx on 80, 443, 5432 and 6379, vault on 8200, the app on 8080.
- The host port 8080 of `app_dev_onlocal_fs`, which was also the nginx fallback target `host.docker.internal:8080`.
- The image tag `logbook:dev`. A build in one worktree replaced the image that another worktree started.

`test_unit` and `test_e2e` needed no change. Testcontainers and the e2e test use random ports.

## Design

### Slots and ports

A slot is a number from 11 to 15, so at most 5 worktrees have a stack at the same time. A port is the slot followed by
three digits.

| Service | Variable | Main checkout | Worktree with slot 11 |
|---|---|---|---|
| nginx HTTPS | `LOGBOOK_PORT_HTTPS` | 443 | 11443 |
| nginx HTTP redirect | `LOGBOOK_PORT_HTTP` | 80 | 11800 |
| Postgres through nginx | `LOGBOOK_PORT_DB` | 5432 | 11432 |
| Redis through nginx | `LOGBOOK_PORT_REDIS` | 6379 | 11379 |
| Vault direct | `LOGBOOK_PORT_VAULT` | 8200 | 11200 |
| App, container or host | `LOGBOOK_PORT_APP` | 8080 | 11080 |

The front-end pass added three Vite dev ports: the slot followed by `173`, `174` and `175`, or 5173 to 5175 in the main
checkout. `mise.toml` derives them from the slot, so they are not in `.env`. See `planning/10-frontend-impl-firstpass.md`.

- The hostnames and the mkcert certificate stay the same, because a certificate does not name a port.
- All worktree ports are below 32768. The Colima VM gives ports 32768 to 60999 to Testcontainers, so a block cannot
  collide with a test container.
- The slots start at 11, because Chrome blocks port 10080.
- A worktree does not bind 443, so Lima does not need its `*:443` listener there.

### `.env` and `bin/setup_worktree_ports.sh`

The untracked `.env` of a worktree holds its slot, its six ports and the `APP_*` values of the
host app: `APP_PORT`, `APP_DB_URL`, `APP_REDIS_URL` and `APP_VAULT_ADDR`. `.gitignore` and `.dockerignore` already
list `.env`. The main checkout has no `.env`.

`bin/setup_worktree_ports.sh` writes the file:

- In the main checkout, where `.git` is a directory, it does nothing.
- In a linked worktree without a slot, it takes a `mkdir` lock in `~/.local/share/logbook`. It reads the slots of the
  other worktrees from their `.env` files, takes the lowest free slot and appends the values to `.env`.
- It does not change a `.env` that already has a slot.
- With no free slot, it fails and names the worktrees that hold the 5 slots.

Two things run the script:

- The worktrunk `pre-start` hook in `.config/wt.toml`, when worktrunk makes a worktree.
- The mise task `setup_worktree_ports`, which the tasks that need the ports depend on. `test_everything` runs it first.

mise loads `[env]` one time for each `mise run`. So when the task writes a new slot, the tasks after it still have the
default ports. The task then fails with "Run the command again". The second run passes. This happens one time, and
only in a worktree that worktrunk did not make.

### `mise.toml`

`_.file = ".env"` loads the file. Below it, each `LOGBOOK_PORT_*` variable gets its default
with `{{ env.NAME | default(value='...') }}`, so the main checkout has the same variables. `LOGBOOK_URL_API` is
`https://api.logbook.localhost`, with the HTTPS port only when the worktree has a slot. `get_env` does not work
here: it does not see a value from `_.file`.

`gradle/run-env.allowlist` already passes the `APP_*` names to `./gradlew run`. The Gradle test tasks already remove
them.

### `compose.yaml`

- Each published port reads its variable with the old value as the default, for example
  `"127.0.0.1:${LOGBOOK_PORT_HTTPS:-443}:443"`. Compose reads `.env` without mise.
- The `app` service has no `image:` key. Compose names the image `<project>-app`, so each worktree builds and runs its
  own image.
- nginx mounts `config/nginx.conf.template` at `/etc/nginx/templates/`. `NGINX_ENVSUBST_OUTPUT_DIR=/etc/nginx` makes
  the image write `/etc/nginx/nginx.conf` from it. `NGINX_ENVSUBST_FILTER=^LOGBOOK_` limits the replaced variables.

### `config/nginx.conf.template`

The old `config/nginx.conf` with these changed lines:

- `set $target host.docker.internal:${LOGBOOK_PORT_APP};`
- `return 301 https://$host:${LOGBOOK_PORT_HTTPS}$request_uri;`

The entrypoint of the nginx image replaces only variables that are in the container environment. nginx variables such
as `$host` and `$target` stay as they are.

### Tasks

- `test_hurl` and `app_health` use `$LOGBOOK_URL_API`. `app_db_shell` uses `LOGBOOK_PORT_DB`.
- `lint_nginx` keeps the image entrypoint, because the entrypoint renders the template.
- `app_urls` prints the API, app, Vault, Postgres and Redis addresses of the checkout or worktree.

### Other config

- `.config/flyway.toml` and `.config/tbls.yml` read `LOGBOOK_PORT_DB`. Flyway has no default syntax, which is one
  reason for the defaults in `mise.toml`.
- `.config/wt.toml`, `post-remove`: after `down`, it removes the image `<project>-app`. Without this, each removed
  worktree leaves its image in the VM.

### Guidance for AI sessions

`.claude/how-we-work/worktree-ports.md` tells a session to get addresses from `mise run app_urls`, to use the mise
tasks, and to leave `.env` alone while the stack runs.

## Designs that we did not choose

- **One shared proxy on 443 with a hostname for each worktree.** It gives clean URLs. But every session then depends
  on one proxy, Postgres needs `sslnegotiation=direct` for routing by SNI, and `app_dev_onlocal_fs` still needs a host
  port for each worktree.
- **No host ports, with Hurl and the app inside the Compose network.** Conflicts cannot happen. But
  `app_dev_onlocal_fs`, Flyway, pgcli and tbls on the host stop working in a worktree.
- **One Colima VM for each worktree.** It gives the strongest isolation. But each VM needs its own RAM and images, and
  the forwards to `127.0.0.1` still collide.

## Not changed

- The Swagger UI server list in `openapi/documentation.yaml` and `openapi/dev-login.yaml` still names the main
  checkout URLs. In a worktree, type the port in the browser. The Hurl tests do not use this list.
- A browser shares cookies between the main checkout and the worktrees, because a cookie does not belong to a port.
- An IntelliJ run configuration does not read `.env`. In a worktree, start the app with `mise run app_dev_onlocal_fs`.
- `cleanup_disk` still prunes for the whole VM. It is a task for a human developer.
- One Colima VM still runs all stacks. `colima restart` stops the containers of every worktree.

## Result

### Changes from the first plan

- The first plan had mise source a script (`_.source`) that gave the worktree its slot when mise loaded the
  environment. The permission classifier of Claude Code refused that script two times. The build uses
  `_.file = ".env"` and the explicit setup script. The cost is the one failed first run in a worktree that worktrunk
  did not make.
- The first plan had 21 slots. A developer asked for 5 at most.

### Checks that passed

On 2026-12-13, in an AI session, each mise task in a Rex pane beside the session. The branch was on top of `main` with
the `app.logbook.localhost` and `api.logbook.localhost` hosts.

- `mise run lint_only` and `mise run lint_nginx`. The rendered nginx config has `host.docker.internal:11080` and
  `https://$host:11443`.
- Slot allocation: this worktree got slot 11, and a throwaway second worktree got slot 12.
- Two stacks at the same time: a stand-in for the main checkout on the default ports, and this worktree on the
  slot 11 ports. `https://vault.logbook.localhost` and `https://vault.logbook.localhost:11443` each answered with a
  different Vault cluster ID.
- `mise run app_db_migrate` applied the Flyway migrations to the empty Postgres of this worktree on port 11432.
  `mise run docs_erd` passed.
- `mise run app_dev_onlocal_fs` listened on 11080. `mise run app_health` and `mise run test_hurl` passed through
  `https://api.logbook.localhost:11443` with 6 Hurl files and 130 requests, while the stand-in held 443.
- `mise run test_everything`, while the stand-in held 80, 443, 5432, 6379, 8200 and 8080. Every step passed: the
  worktree ports, lint, the nginx check, compile, 200 unit tests, 8 e2e tests, no skipped tests, the image build, and
  `catchall_image_smoke`, which ran the 130 Hurl requests against the image `logbooklb-19platy-app`.

## Sources

- Compose interpolation and `.env`: <https://docs.docker.com/compose/how-tos/environment-variables/variable-interpolation/>
- Compose project name: <https://docs.docker.com/compose/how-tos/project-name/>
- nginx image, environment variables in the config: <https://github.com/docker-library/docs/blob/master/nginx/content.md>
- nginx image, the template script: <https://github.com/nginxinc/docker-nginx/blob/master/entrypoint/20-envsubst-on-templates.sh>
- mise `[env]`, `_.file` and `_.source`: <https://mise.jdx.dev/environments/>
- worktrunk hooks: <https://worktrunk.dev/hook/>
- tbls, environment variables in the config: <https://github.com/k1LoW/tbls>
- Flyway environment variable resolver:
  <https://documentation.red-gate.com/flyway/reference/configuration/environments-namespace/environment-resolvers-namespace/environment-variable-resolver>
- Cookies and ports, RFC 6265 section 8.5: <https://www.rfc-editor.org/rfc/rfc6265#section-8.5>
