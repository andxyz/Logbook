# Docker on macOS (Apple Silicon) with Colima + buildx

This guide sets up a scriptable Docker installation without Docker Desktop:

- The Docker CLI and its plugins come from Homebrew formulas.
- Colima runs the engine in a `vz` VM with `virtiofs` mounts and Rosetta for amd64.
- A buildx builder using the `docker-container` driver handles multi-platform builds.

## Quick start

The setup tool is a single Go file that uses only the standard library: `bin/osx-setup-docker.go`. Run it with `go run` and the Go version that `mise.toml` provides. Nothing needs compiling:

```sh
mise x -- go run bin/osx-setup-docker.go --dry-run                  # suggested first run: change nothing
mise x -- go run bin/osx-setup-docker.go --help
mise x -- go run bin/osx-setup-docker.go                            # asks yes/no (y/n) before each step
mise x -- go run bin/osx-setup-docker.go --skip brew,colima-start   # skip steps by name
mise x -- go run bin/osx-setup-docker.go --yes                      # non-interactive: yes to every step
```

Steps, in order: `brew`, `docker-config`, `colima-config`, `fish`, `testcontainers`, `colima-start`, `buildx`, `verify`.

- **Skipping steps:** answer `no`/`n` at a step's prompt, or name it in `--skip`. The prompt accepts `yes`/`y`/`no`/`n` in any case and asks again on anything else.
- **Dry run:** `--dry-run` doesn't prompt. It still runs read-only checks such as `colima status` and `docker buildx inspect`.

The tool is idempotent:

- Missing config files are installed.
- Files that already match are left alone.
- Files that differ from the repo version are shown as a diff and left in place. Re-run with `--force` to replace them; the old file is backed up as `*.bak.<timestamp>`.
- `~/.docker/config.json` is deep-merged in Go rather than overwritten, so existing registry auths are kept.

## Files in this directory

| File | Installed to | Purpose |
|---|---|---|
| `Brewfile_colima_docker` | (input to `brew bundle`) | colima, docker CLI, buildx, compose, osxkeychain helper |
| `docker-config.json` | `~/.docker/config.json` (merged) | plugin dir, keychain creds, `colima` context |
| `colima-defaults.yaml` | `~/.colima/default/colima.yaml` | VM definition: vz, virtiofs, rosetta, containerd image store |
| `docker.fish` | `~/.config/fish/conf.d/docker.fish` | Testcontainers socket override, `COMPOSE_BAKE` |
| `testcontainers.properties` | `~/.testcontainers.properties` | Testcontainers `docker.host` (`__COLIMA_HOME__` is substituted) |

## 1. Install with a Brewfile

```sh
brew bundle --file=support/osx_m4/Brewfile_colima_docker
```

- `brew "docker"` installs only the CLI. Don't use `brew install --cask docker`, which is Docker Desktop.
- buildx and compose install as separate formulas. Step 2 tells the CLI where to find them.

## 2. Docker CLI config

```json
{
  "cliPluginsExtraDirs": ["/opt/homebrew/lib/docker/cli-plugins"],
  "credsStore": "osxkeychain",
  "currentContext": "colima"
}
```

- **`cliPluginsExtraDirs`** makes `docker buildx` and `docker compose` work as subcommands without symlinks.
- **`currentContext`:** Colima creates a `colima` Docker context, and the CLI uses it. `DOCKER_HOST` is deliberately not exported globally. It would override contexts and confuse buildx builder endpoints.

## 3. Colima VM (`vz` + `virtiofs`)

The full config is in `colima-defaults.yaml`. These settings matter most:

```yaml
vmType: vz            # Apple Virtualization.framework
rosetta: true         # near-native linux/amd64 builds and containers
mountType: virtiofs   # fastest host file sharing
mountInotify: true    # file change events reach containers (dev auto-reload)
cpu: 4
memory: 8
disk: 60
docker:
  features:
    containerd-snapshotter: true   # containerd image store: lets --load keep multi-platform images
```

Running the same thing with flags only:

```sh
colima start --vm-type vz --vz-rosetta --mount-type virtiofs --cpu 4 --memory 8 --disk 60 --runtime docker
```

Notes:

- Changing `vmType`, `mountType` or `arch` on an existing VM requires `colima delete` before `colima start`. Other changes take effect after `colima restart`.
- To start Colima at login (optional), run `brew services start colima`.

## 4. buildx builder

The default `docker` driver can't build multiple platforms at once or export a cache. Create a named builder once (the `buildx` step does this):

```sh
docker buildx create --name multi --driver docker-container --use --bootstrap
docker buildx build --platform linux/amd64,linux/arm64 -t app:dev --load .
```

`--load` with several platforms needs the containerd image store, which `colima-defaults.yaml` enables. Without it, use `--push`, or `--load` with a single `--platform`.

### Integration with this project's compose.yaml

The `app` service in `compose.yaml` builds the `Dockerfile` with buildx:

- **Platforms:** `linux/arm64` and `linux/amd64`.
- **Cache:** stored locally in `.buildx-cache/` through `cache_from`/`cache_to`. The directory is gitignored.
- **Fast multi-platform builds:** the Gradle stage uses `FROM --platform=$BUILDPLATFORM`, so it runs natively on arm64 just once. The amd64 variant only rebuilds the small JRE runtime layer.
- **Builder and bake:** Compose builds through the selected buildx builder (`multi`) via bake. `COMPOSE_BAKE=true` in `docker.fish` forces this on older compose versions.

```sh
mise run app_services_only                         # postgres, redis, vault only (`docker compose up -d`)
mise run app_stack                                 # + the app at http://localhost:8080 (`docker compose --profile app up -d --build`)
mise run app_image_build                           # build both platforms into the local image store (`docker compose --profile app build`)
mise run app_stop                                  # stop local app and backing services (`docker compose --profile app down`)
docker buildx bake -f compose.yaml app --print     # inspect the generated bake definition
docker image inspect logbook:dev --format '{{json .Manifests}}'   # (or `docker buildx imagetools`) check platforms
```

## 5. Testcontainers

`mise run test_unit` (`./gradlew test`) runs Postgres through Testcontainers as the `test` environment. With Colima, Testcontainers needs two settings:

- **Docker socket on the host:** Testcontainers doesn't read Docker contexts, so `~/.testcontainers.properties` sets
  `docker.host=unix://$HOME/.colima/default/docker.sock`. Every JVM picks this up, including IntelliJ.
- **Socket inside the VM:** Ryuk mounts the socket from inside the VM, where it is `/var/run/docker.sock`. Set it in fish:
  `set -gx TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE /var/run/docker.sock` (in `docker.fish`).

  Apps started from the Dock, such as IntelliJ, don't inherit fish env vars. If Ryuk fails there, set the variable in the IDE's Gradle or JUnit run configuration.

## 6. Why not mise for this?

`mise.toml` pins project tools and wraps day-to-day workflows under functional underscore prefixes (`app_`, `docs_`, `test_`) where the prefix answers **"What am I trying to do?"** (e.g., `app_services_only`, `app_stack`, `test_unit`), rather than tool names like `docker_`. One-time host setup stays in the Brewfile because mise doesn't handle the Docker CLI plugins or Colima well.

## Troubleshooting

```sh
colima status && colima list           # VM state, vmType, mount type
docker context ls                       # `colima *` should be current
docker buildx ls                        # `multi *` should be current, driver docker-container
docker info | grep -i 'storage driver'  # overlayfs + containerd snapshotter => image store enabled
colima ssh -- ls -l /var/run/docker.sock
```

- **`docker: 'buildx' is not a docker command`:** `cliPluginsExtraDirs` is missing from `~/.docker/config.json`.
- **`Cannot connect to the Docker daemon`:** Colima isn't running, or `DOCKER_HOST` is set to something stale (`set -e DOCKER_HOST`).
