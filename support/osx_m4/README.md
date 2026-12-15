# Docker setup (macOS, Apple Silicon)

Docker runs on Colima (vz + virtiofs). Docker Desktop is not used.

- The Docker CLI and its plugins come from Homebrew formulas.
- Colima runs the engine in a `vz` VM with `virtiofs` mounts and Rosetta for amd64.
- The BuildKit of the Docker Engine builds the images, also for several platforms. `docker buildx ls` shows it as the `colima` builder.

## Quick start

The setup script `bin/osx-setup-docker.go` installs the files in this directory.
It is a single Go file that uses only the standard library. Run it with `go run` and the Go version from `mise.toml`:

```sh
# `mise x -- ` Will ensure we use the golang provided by our mise setup
mise install
mise x -- go run bin/osx-setup-docker.go --dry-run                  # suggested: preview every action, change nothing
mise x -- go run bin/osx-setup-docker.go --help                     # lists steps
mise x -- go run bin/osx-setup-docker.go
```

The steps run in this order: `brew`, `docker-config`, `colima-config`, `fish`, `testcontainers`, `colima-start`, `verify`.

Advanced usages:

```shell
# prompts yes/no (y/n) per step
mise x -- go run bin/osx-setup-docker.go --skip brew,colima-start   # skip steps by name
mise x -- go run bin/osx-setup-docker.go --yes                      # non-interactive: yes to every step
```

- To skip a step, answer `no` or `n` at its prompt, or name it in `--skip`. The prompt accepts `yes`, `y`, `no` and `n` in any case. It asks again on any other answer.
- `--dry-run` does not prompt. It still runs read-only checks such as `colima status` and `limactl --version`.

You can run the script again safely:

- It installs config files that are missing.
- It leaves files that already match.
- It shows a diff for a file that differs from the repo version, and leaves that file in place. Run again with `--force` to replace it. The script backs up the old file as `*.bak.<timestamp>`.
- It merges `~/.docker/config.json` key by key, so your registry logins stay.

## Minimum versions

| Tool             | Minimum | Why                                                                                                   |
|------------------|---------|-------------------------------------------------------------------------------------------------------|
| Lima (`limactl`) | 2.3.1   | Lima 2.3.0 sends each `AAAA` lookup of the VM to the DNS server that the Mac had at `colima start`    |

- Homebrew installs Lima as a dependency of Colima. The Brewfile also lists `lima`, so `brew bundle` upgrades it.
- Check the version with `limactl --version`. To upgrade, run `brew upgrade lima` and then `colima restart`, which stops
  every container.
- The `verify` step of the setup script warns when Lima is older.
- For the symptom and the checks, see [Name lookups in the VM](#name-lookups-in-the-vm).

## Files

| File                        | Script step      | Installed to                        |
|-----------------------------|------------------|-------------------------------------|
| `Brewfile_colima_docker`    | `brew`           | Input to `brew bundle`              |
| `docker-config.json`        | `docker-config`  | `~/.docker/config.json` (merged)    |
| `colima-defaults.yaml`      | `colima-config`  | `~/.colima/default/colima.yaml`     |
| `docker.fish`               | `fish`           | `~/.config/fish/conf.d/docker.fish` |
| `testcontainers.properties` | `testcontainers` | `~/.testcontainers.properties`      |

### `Brewfile_colima_docker`

```sh
brew bundle --file=support/osx_m4/Brewfile_colima_docker
```

It installs `colima`, the `docker` CLI, `docker-buildx`, `docker-compose` and `docker-credential-helper`.

- `brew "docker"` installs only the CLI. Do not use `brew install --cask docker`, because that is Docker Desktop.
- `buildx` and `compose` are separate formulas. `docker-config.json` tells the CLI where to find them.

### `docker-config.json`

```json
{
  "cliPluginsExtraDirs": ["/opt/homebrew/lib/docker/cli-plugins"],
  "credsStore": "osxkeychain",
  "currentContext": "colima"
}
```

- `cliPluginsExtraDirs` makes `docker buildx` and `docker compose` work as subcommands without symlinks.
- `credsStore` keeps registry credentials in the macOS keychain.
- `currentContext` selects the `colima` context, which Colima creates.

`DOCKER_HOST` is deliberately not set globally. It would override the context and confuse the buildx builder endpoints.

### `colima-defaults.yaml`

This file defines the Colima VM. These settings matter most:

```yaml
vmType: vz            # Apple Virtualization.framework
rosetta: true         # near-native linux/amd64 builds and containers
mountType: virtiofs   # fastest host file sharing
mountInotify: true    # file change events reach containers (dev auto-reload)
cpu: 4
memory: 8
disk: 60
network:
  dns: [1.1.1.1, 8.8.8.8]          # the VM asks these DNS servers, not the Mac's resolver
docker:
  features:
    containerd-snapshotter: true   # containerd image store: multi-platform builds and the local build cache need it
```

The same VM with flags only:

```sh
colima start --vm-type vz --vz-rosetta --mount-type virtiofs --cpu 4 --memory 8 --disk 60 --runtime docker --dns 1.1.1.1 --dns 8.8.8.8
```

- If you change `vmType`, `mountType` or `arch` on an existing VM, run `colima delete` before `colima start`. Other changes take effect after `colima restart`.
- `network.dns` keeps name lookups in the VM fast. For the reason and the trade-off, see [Name lookups in the VM](#name-lookups-in-the-vm).
- To start Colima at login (optional), run `brew services start colima`.

### `docker.fish`

It sets two fish environment variables:

- `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE` gives Ryuk the socket path inside the VM. See [Testcontainers](#testcontainers).
- `COMPOSE_BAKE=true` makes compose build through buildx bake on older compose versions.

It does not set `DOCKER_HOST`, for the reason in `docker-config.json`.

### `testcontainers.properties`

It sets `docker.host` to the Colima socket. The script replaces `__COLIMA_HOME__` with your Colima home.
Every JVM reads this file, including IntelliJ, which does not get fish environment variables.

## Image builds

The BuildKit of the Docker Engine in the VM builds the images. `docker buildx ls` shows it as the `colima` builder with
the `docker` driver. The setup script makes no other builder.

- The `docker` driver can build for several platforms and write a local build cache only with the containerd image
  store, which `colima-defaults.yaml` turns on. See [Multi-platform builds](https://docs.docker.com/build/building/multi-platform/)
  and [Cache storage backends](https://docs.docker.com/build/cache/backends/) in the Docker docs.
- An older version of the setup script made a `multi` builder with the `docker-container` driver. Compose did not
  build with it. If `docker buildx ls` shows it, remove it with `docker buildx rm multi`.

### `compose.yaml` integration

The `app` service in `compose.yaml` builds the `Dockerfile` with buildx:

- It builds for `linux/arm64` and `linux/amd64`.
- It keeps the build cache in `.buildx-cache/` through `cache_from` and `cache_to`. Git ignores this directory.
- The Gradle stage uses `FROM --platform=$BUILDPLATFORM`, so it runs only once, natively on arm64. The amd64 variant rebuilds only the small JRE runtime layer.
- Compose builds with buildx bake on the BuildKit of the Docker Engine. `COMPOSE_BAKE=true` in `docker.fish` forces bake on older compose versions.
- Compose starts buildx with `DOCKER_HOST` set. buildx then uses the builder of the Docker Engine, not a builder that `docker buildx use` selected for the `colima` context.

```sh
mise run app_services_only                         # postgres, redis, vault only (`docker compose up -d`)
mise run app_stack                                 # + the app at http://localhost:8080 (`docker compose --profile app up -d --build`)
mise run app_image_build                           # build both platforms into the local image store (`docker compose --profile app build`)
mise run app_stop                                  # stop local app and backing services (`docker compose --profile app down`)
docker buildx bake -f compose.yaml app --print     # inspect the generated bake definition
docker image inspect logbook-app --format '{{json .Manifests}}'   # (or `docker buildx imagetools`) check platforms. The image name is `<compose project>-app`
```

## Testcontainers

`mise run test_unit` (`./gradlew test`) runs Postgres through Testcontainers as the `test` environment.
With Colima, Testcontainers needs two settings:

- The socket on the host. Testcontainers does not read Docker contexts, so `~/.testcontainers.properties` sets
  `docker.host=unix://$HOME/.colima/default/docker.sock`. Every JVM reads it, including IntelliJ.
- The socket inside the VM. Ryuk mounts the socket from inside the VM, where it is `/var/run/docker.sock`.
  `docker.fish` sets `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`.

Apps that you start from the Dock, such as IntelliJ, do not get fish environment variables.
If Ryuk fails there, set the variable in the IDE's Gradle or JUnit run configuration.

## Name lookups in the VM

A program in the VM asks for two records when it looks up a name: `A` (IPv4) and `AAAA` (IPv6). With Lima 2.3.0, the
`AAAA` lookup can take 4 s:

- Lima sends each `AAAA` lookup to the DNS server that the Mac had when Colima started.
- When the Mac changes its DNS server, for example when a VPN or Tailscale goes on or off, the old server does not
  answer. Lima gives up after 2 s, and the `dnsmasq` in the VM tries twice.
- BuildKit looks up the registries three times for each image build. A build with every layer cached then takes about
  26 s, not 2 s.

The setup has two guards:

- `network.dns` in `colima-defaults.yaml`. The `dnsmasq` in the VM then asks `1.1.1.1` and `8.8.8.8`, and the lookups
  do not go through Lima.
- Lima 2.3.1 or newer. It has the upstream fix
  ([gvisor-tap-vsock #763](https://github.com/containers/gvisor-tap-vsock/pull/763)): it reads the DNS server of the
  Mac again after a change. See [Minimum versions](#minimum-versions).

With `network.dns`, a container cannot look up a name that only the DNS server of the Mac knows, such as a LAN, VPN or
Tailscale name. `host.docker.internal` still works. If you need such names and you have Lima 2.3.1 or newer, set
`dns: []` in `~/.colima/default/colima.yaml` and run `colima restart`.

Check a VM:

```sh
colima ssh -- sh -c 'time getent ahosts registry-1.docker.io'   # well below 1 s. About 4 s shows the problem
colima ssh -- grep '^server=' /etc/dnsmasq.d/01-colima.conf     # the servers from network.dns
```

The `verify` step of the setup script runs the first check and warns when the lookup takes more than 2 s.

If the second command prints `server=192.168.5.2`, Colima did not apply `network.dns`. Colima 0.10.3 applies it only
when `apt list` in the VM shows the `dnsmasq` package as `[installed]`. When the package has an update, Colima skips
the step and prints no message. Update the package, then start Colima again:

```sh
colima ssh -- sudo apt-get install --only-upgrade -y dnsmasq dnsmasq-base
colima restart   # stops every container
```

## Why not mise for this?

`mise.toml` pins the project tools. `tasks/backend-tasks.toml` wraps day-to-day work in tasks such as `app_stack` and
`test_unit`.
The one-time host setup stays in the Brewfile, because mise does not handle the Docker CLI plugins or Colima well.

## Troubleshooting

```sh
colima status && colima list           # VM state, vmType, mount type
docker context ls                       # `colima *` should be current
docker buildx ls                        # `colima *` should be current, driver docker
docker info | grep -i 'storage driver'  # overlayfs + containerd snapshotter => image store enabled
colima ssh -- ls -l /var/run/docker.sock
```

- `docker: 'buildx' is not a docker command`: `~/.docker/config.json` does not have `cliPluginsExtraDirs`.
- `Cannot connect to the Docker daemon`: Colima is not running, or `DOCKER_HOST` has an old value. Run `set -e DOCKER_HOST`.
- An image build with every layer cached takes about 26 s: see [Name lookups in the VM](#name-lookups-in-the-vm).
