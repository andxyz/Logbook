# Local TLS plan

Goal: on a developer Mac, `app_dev`, `pgcli` and the browser reach each Compose service by name over TLS. URLs need no
port number, and the setup is the same on every laptop.

## Host names

The services use names under `.localhost`: `app.logbook.localhost`, `api.logbook.localhost`,
`postgres.logbook.localhost`, `redis.logbook.localhost` and `vault.logbook.localhost`. The leaf also has
`www.logbook.localhost`, for the public site of the front-end. nginx publishes its ports on
`127.0.0.1`, and Colima forwards them to `127.0.0.1` on the Mac.

- macOS resolves `*.localhost` to `127.0.0.1` and `::1` with no `/etc/hosts` entry (checked on Darwin 27.2, 0.01 s).
  RFC 6761 §6.3 reserves `.localhost` for loopback. Browsers treat it as a secure context.
- No laptop needs sudo, a VM IP or `network.address: true`. The team default in `support/osx_m4/colima-defaults.yaml`
  stays `false`.
- Lima forwards ports below 1024 with `limactl`, which listens on `*:80` and `*:443` on the Mac. macOS lets a normal
  user bind these ports only on all addresses. A connection to the LAN address gets no answer (checked).
- Traffic goes through the Colima SSH port forwarder. It can break (see
  `.claude/how-we-work/colima-testcontainers.md`). The fix is `colima restart`.
- We do not use `*.colima.local`. A `.local` name goes to mDNS (RFC 6762 §3), and each lookup waits 5 s.

## Certificate files

The CA stays in mkcert's `CAROOT`. The leaf certificate, its key and a copy of the public `rootCA.pem` live in one
folder per user, `~/.local/share/logbook/tls`. All worktrees share it. `LOGBOOK_TLS_DIR` overrides the path.

- `compose.yaml` uses `${LOGBOOK_TLS_DIR:-${HOME}/.local/share/logbook/tls}`. A plain `docker compose` call then works
  with no `.env` file. The `[env]` section of `mise.toml` sets the same default.
- One renewal fixes every worktree. A stack that is already running keeps the old leaf until it restarts. The old leaf
  stays valid until it expires.
- The folder is under `$HOME`, which Colima mounts.

We do not use temp files. macOS `$TMPDIR` is under `/var/folders`, which Colima does not mount. A new leaf on each
start also forces a recreate of every container.

We do not mount `CAROOT`. It holds `rootCA-key.pem`, and the mkcert README warns that this key "gives complete power to
intercept secure requests from your machine".

We do not use Compose `secrets` from a file. Compose bind-mounts the file and ignores `uid`, `gid` and `mode` outside
Swarm. The `environment` and `content` forms copy the file with the right owner, but they put the private key in an env
var.

## Problems in the current setup

| # | Problem | Checked |
|---|---|---|
| 1 | Each `.local` lookup waits 5 s, because the AAAA query goes to mDNS (RFC 6762 §3) | yes, `curl` `time_namelookup=5.02` |
| 2 | Postgres and Redis are open on the LAN. `nginx` publishes `80`, `443`, `5432` and `6379` on `0.0.0.0`, and Colima forwards them to `*` on the Mac | yes, `lsof` |
| 3 | The README hard-codes `192.168.64.2`. Laptops with the team Colima default have no VM IP | yes |
| 4 | The JVM does not trust the mkcert CA until a developer runs `mkcert -install`. Lettuce and the Vault client then fail with `PKIX path building failed` | yes, `keytool -list -cacerts` |
| 5 | A new mise Java has its own `cacerts` without the mkcert CA | from mkcert `truststore_java.go` |
| 6 | `setup_local_tls` skips when the leaf exists, so it misses added names, expiry (825 days), a new CA and a missing key | yes |
| 7 | When `.certs` is missing, a short-syntax bind mount creates an empty folder, and the containers exit | from the Compose spec |
| 8 | The Flyway tasks use `localhost:5432` with no `sslmode` | yes |

The key copy in the Postgres and Redis entrypoints is correct. On virtiofs the owner of a mounted file changes, and on
native Linux Docker the `postgres` user cannot read a `0600` key that the developer owns. PostgreSQL requires the key to
be `0600` and owned by the server user, or `0640` and owned by root.

## Plan

1. `mise.toml` `[env]`: set `LOGBOOK_TLS_DIR` to `{{env.HOME}}/.local/share/logbook/tls`.
2. `compose.yaml`
   - Bind the `nginx` ports to `127.0.0.1`. This fixes problem 2.
   - Mount `${LOGBOOK_TLS_DIR:-${HOME}/.local/share/logbook/tls}` with long syntax, `read_only: true` and
     `bind: { create_host_path: false }`. This fixes problem 7.
   - Move the shared key-copy entrypoint into an `x-tls-entrypoint` YAML anchor.
3. `config/nginx.conf`: change the `server_name` values to the `.localhost` names.
4. `tasks/backend-tasks.toml` `setup_local_tls`
   - Keep the name list in one place and write it to `names.txt` in `LOGBOOK_TLS_DIR`.
   - Make a new leaf when a file is missing, `names.txt` lacks a name of the list, the leaf expires within 30 days, or
     the leaf does not verify against `$(mkcert -CAROOT)/rootCA.pem`. Use Homebrew or mise OpenSSL. `/usr/bin/openssl`
     is LibreSSL.
   - A new leaf also keeps the names of the old leaf. All worktrees share one leaf, so a branch with a new name and a
     branch without it then accept the same leaf.
   - Write the new files to a temp folder next to `LOGBOOK_TLS_DIR`, then move them in. Hold a `mkdir` lock while the
     task works, because two worktrees can run it at the same time.
   - Copy `rootCA.pem` from `CAROOT` each time it differs.
   - After a new leaf, recreate `postgres`, `redis` and `nginx` in this worktree if its stack is running.
   - Stop with "run `mise exec -- mkcert -install`" when the CA fingerprint is not in the `$JAVA_HOME` `cacerts`. This
     turns problems 4 and 5 into a clear error.
5. `mise.toml` `[hooks] postinstall` runs `bin/setup_local_tls_java_trust.sh`. For each `java` entry in
   `MISE_INSTALLED_TOOLS`, it runs `TRUST_STORES=java mkcert -install` with `JAVA_HOME` set to the entry's
   `install_path`. mise does not set `JAVA_HOME` in the hook. The mise JDK `cacerts` belongs to the user, so this needs
   no sudo.
6. Point the `url` in `.config/flyway.toml` and the `app_db_shell` task at `postgres.logbook.localhost` with
   `sslmode=verify-full` and the `rootCA.pem` in `LOGBOOK_TLS_DIR`. This fixes problem 8.
7. `application-dev.toml`: use the `.localhost` names. The JDBC URL uses `sslmode=verify-full` and
   `sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory`, so pgjdbc trusts the JVM truststore like Lettuce and the
   Vault client. Hoplite cannot put `${LOGBOOK_TLS_DIR}` inside the default of `${APP_DB_URL:-...}`, because its
   `EnvOrSystemPropertyPreprocessor` pattern `\$\{(.*?)\}` stops at the first `}`. pgjdbc still checks the host name
   with that factory (`MakeSSL.java` calls `verifyPeerName` for each `verify-full` connection). pgjdbc does not support
   `sslrootcert=system`.
8. Delete `.certs/` from this worktree and remove `/.certs/` from `.gitignore`.
9. `README.md` section 3: steps in the order `mise install`, `mise exec -- mkcert -install` (once per machine),
   `mise run setup_local_tls`. Remove the `/etc/hosts` block. Say that worktrees must be under `$HOME`.
10. Run `mise run lint_only`. Start the stack and repeat the `openssl s_client` and `curl` checks with the new names.
    Run `app_dev` and `test_everything`.

A later change can give Lettuce (`SslOptions.trustManager(File)`) and the Vault client (`SslConfig().pemFile(...)`) the
CA file. Then dev no longer needs the JVM truststore, and step 4 goes away.

## Not checked

- The default trust of Lettuce and the jopenlibs Vault client, from their source.
- Whether a `::1` line in `/etc/hosts` removes the 5 s delay for H2.
- `*.localhost` resolution on macOS before Darwin 27.2.
- The macOS firewall state for problem 2.

## Sources

- mkcert README and `cert.go`, `truststore_java.go`: <https://github.com/FiloSottile/mkcert>
- Compose secrets: <https://docs.docker.com/compose/how-tos/use-secrets/>, <https://docs.docker.com/reference/compose-file/secrets/>
- Compose spec (`create_host_path`, `configs` `content`): <https://github.com/compose-spec/compose-spec/blob/main/spec.md>
- PostgreSQL 18 SSL: <https://www.postgresql.org/docs/18/ssl-tcp.html>, <https://www.postgresql.org/docs/18/libpq-ssl.html>
- pgjdbc SSL: <https://jdbc.postgresql.org/documentation/ssl/>
- Redis TLS: <https://redis.io/docs/latest/operate/oss_and_stack/management/security/encryption/>
- mise hooks: <https://mise.jdx.dev/hooks.html>
- Colima port forwards: <https://github.com/abiosoft/colima/blob/main/environment/vm/lima/yaml.go>
- RFC 6761 (`.localhost`): <https://www.rfc-editor.org/rfc/rfc6761.html>
- RFC 6762 (`.local`): <https://www.rfc-editor.org/rfc/rfc6762.html>
