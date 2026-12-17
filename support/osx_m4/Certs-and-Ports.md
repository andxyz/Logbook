# Certs and Ports

## TLS and dns resolving

`app_dev_onlocal_fs` connects to the Compose services over TLS at `*.logbook.localhost`, for example
`https://vault.logbook.localhost` and `postgres.logbook.localhost:5432`. macOS resolves these names to `127.0.0.1`, so
`/etc/hosts` needs no change.

`https://app.logbook.localhost` and `https://api.logbook.localhost` reach the app from `app_stack`, `app_dev_incontainer`
or `app_dev_onlocal_fs`. Use `app.` in the browser and `api.` for Hurl and scripts. The session cookie is for one host only.
`https://www.logbook.localhost` is the public site of the front-end, and the same app serves it.
nginx first tries the `app` container. When that container does not run, nginx sends the request to
`app_dev_onlocal_fs` at `host.docker.internal:8080`. A linked worktree uses other ports, see
[Ports Conventions in a worktree](#ports-conventions-in-a-worktree).

Google refuses `app.logbook.localhost` as a redirect URI, so a local Google login comes back to `http://localhost`. nginx
sends that request on to `https://app.logbook.localhost` with the same path and query.

- `mkcert -install` asks for your password, because it adds the CA to the System keychain. Firefox also needs
  `brew install nss`.
- All worktrees share one certificate in `LOGBOOK_TLS_DIR`, which defaults to `~/.local/share/logbook/tls`. The tasks
  that start Compose run `setup_local_tls` first.
- When mise installs a new Java, a `postinstall` hook adds the mkcert CA to its truststore.
- Keep worktrees under `$HOME`. Colima mounts only `$HOME` into the VM.

### Ports Conventions in a worktree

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
| Vite dev server of `app` | `LOGBOOK_PORT_VITE_APP` | 5173 | 11173 |
| Vite dev server of `admin` | `LOGBOOK_PORT_VITE_ADMIN` | 5174 | 11174 |
| Vite dev server of `www` | `LOGBOOK_PORT_VITE_WWW` | 5175 | 11175 |

- [`bin/setup_worktree_ports.sh`](../../bin/setup_worktree_ports.sh) gives a worktree the lowest free slot from 11 to 15. It
  writes the slot and the ports to the untracked `.env` of the worktree. mise and Compose read that file.
- The worktrunk `pre-start` hook runs the script. In a worktree from plain `git worktree add`, the first mise task that
  needs the ports writes the slot and stops with "Run the command again".
- The hostnames and the certificate are the same in each worktree. Only the port is different, for example
  `https://api.logbook.localhost:11443`.
- At most 5 worktrees have a slot at the same time. Remove a worktree, or its `.env`, to free its slot.
- The three Vite ports are not in `.env`. `mise.toml` derives them from the slot.
