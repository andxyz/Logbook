# Why a VM and containers

Postgres, Redis, Vault and nginx run in Linux containers on each developer's Mac. Containers need a Linux kernel, and
macOS does not have one. So a small Linux VM runs on the Mac, and Docker runs inside that VM. Colima starts and manages
the VM.

For the install steps, see [`support/osx_m4/README.md`](../support/osx_m4/README.md). This page explains how the parts
fit together and what they cost.

## What runs where

| Part | Runs on | Started by |
|---|---|---|
| IntelliJ, Gradle, the JVM 25 toolchain | macOS host | the developer |
| The app, in day-to-day work | macOS host (`./gradlew run`) | `mise run app_dev_onlocal_fs` |
| `postgres`, `redis`, `vault`, `vault-seed`, `nginx` | containers in the Colima VM | `mise run app_services_only` |
| The app as an image | container in the Colima VM | `mise run app_dev_incontainer` or `mise run app_stack` |
| Test databases, Redis and Vault | containers in the Colima VM | Testcontainers, from `mise run test_unit` |
| BuildKit for image builds (the buildx `colima` builder) | the Docker Engine in the Colima VM | the Docker Engine |

The usual setup is the first two rows plus the backing services. The app runs on the host, so Gradle auto-reload is
fast. Only the services that the app talks to run in containers.

## The layers

```text
macOS (Apple Silicon)
└─ Virtualization.framework (vmType: vz)
   └─ Colima VM: Linux aarch64, 4 CPU, 8 GiB RAM, 60 GiB disk
      ├─ Rosetta: runs linux/amd64 binaries
      ├─ virtiofs: shares $HOME from the Mac
      └─ Docker Engine + containerd image store + BuildKit (the buildx builder "colima")
         ├─ compose services: postgres, redis, vault, nginx (+ app with --profile app)
         └─ Testcontainers: postgres, redis, vault, ryuk
```

The Docker CLI, `buildx` and `compose` run on the Mac. They talk to the Docker Engine in the VM through the socket at
`~/.colima/default/docker.sock`. The `colima` Docker context selects that socket.

## Why containers

- **Same versions as prod.** The compose file pins `postgres:18`, `redis:8` and `hashicorp/vault:1.21`. A developer does
  not install these with Homebrew, so each laptop has the same versions.
- **TLS like prod.** Postgres, Redis and nginx use the mkcert certificate from `setup_local_tls`. The app on the host
  connects through nginx with `sslmode=verify-full` and `rediss://`. The `app` container does not use TLS: its
  `APP_DB_URL` and `APP_REDIS_URL` in `compose.yaml` point straight at `postgres:5432` and `redis:6379`.
- **Throwaway test databases.** Testcontainers starts a new Postgres, Redis and Vault for the tests and removes them
  after. Tests do not share state with the dev database.
- **The image that ships.** `test_everything` builds the app image for `linux/arm64` and `linux/amd64` and runs a
  smoke test against it. See [`why-multiplatform-builds.md`](why-multiplatform-builds.md).

## Why Colima

Colima is a free, open-source wrapper around [Lima](https://lima-vm.io). It runs the Docker Engine in a Lima VM and
creates a Docker context for it. We use it with only the Homebrew CLI formulas. Docker Desktop is not installed.

The VM is defined in [`support/osx_m4/colima-defaults.yaml`](../support/osx_m4/colima-defaults.yaml), and
[`bin/osx-setup-docker.go`](../bin/osx-setup-docker.go) installs it. Each developer gets the same VM from the same file.

These settings matter most:

| Setting | Value | Why |
|---|---|---|
| `vmType` | `vz` | Uses Apple's Virtualization.framework. It is the only VM type that supports Rosetta and virtiofs |
| `rosetta` | `true` | Runs `linux/amd64` containers and build steps at near-native speed |
| `mountType` | `virtiofs` | The fastest way to share Mac files with the VM. nginx, Postgres and Redis read the TLS certificate through it |
| `mountInotify` | `true` | File change events reach containers |
| `cpu` / `memory` / `disk` | `4` / `8` GiB / `60` GiB | Upper limits for the VM. See [What it costs](#what-it-costs) |
| `network.dns` | `1.1.1.1`, `8.8.8.8` | The VM asks these DNS servers, not the Mac's resolver. Lima before 2.3.1 can take 4 s for an `AAAA` lookup |
| `docker.features.containerd-snapshotter` | `true` | The containerd image store. The build of a multi-platform image and the local build cache need it |

## How the compose stack works

[`compose.yaml`](../compose.yaml) has the backing services, an `app` service behind the `app` profile, and nginx.

- **nginx is the front door.** It publishes ports 80, 443, 5432 and 6379 on `127.0.0.1` only.
  - A linked worktree publishes its own block of host ports from the `LOGBOOK_PORT_*` variables. See "Ports in a
    worktree" in the [README](../README.md).
  - HTTPS on 443 routes by host name: `app.logbook.localhost` and `api.logbook.localhost` to the app,
    `vault.logbook.localhost` to Vault.
  - The `stream` block passes raw TCP on 5432 to Postgres and on 6379 to the Redis TLS port 6380.
  - If the `app` container is not running, nginx sends the request to `host.docker.internal:8080`. This is the app
    that runs on the host. So `api.logbook.localhost` works for both ways of running the app.
  - The nginx image makes its config from `config/nginx.conf.template` when the container starts. It replaces only
    `${LOGBOOK_PORT_APP}` and `${LOGBOOK_PORT_HTTPS}`, so the port 8080 above is the port of the main checkout.
  - Each target is in a variable, and nginx uses the Docker DNS resolver at `127.0.0.11`. So nginx starts even when a
    target container does not exist.
- **The TLS key gets the correct owner.** The `x-tls-entrypoint` anchor copies the bind-mounted key to `/tmp/server.key`
  with the owner from `TLS_KEY_USER` and mode `600`. Postgres refuses a key that other users can read.
- **Vault starts seeded.** `vault-seed` writes `config/secrets/secrets-dev.json` into the Vault dev server and exits.
  The `app` service waits for it to finish.

## How the image is built

The [`Dockerfile`](../Dockerfile) has three build stages. A fourth stage, `pnpm`, only holds the pnpm files that
the `web` stage copies.

1. The `web` stage runs `pnpm` and Vite once, on the native platform of the build host
   (`--platform=$BUILDPLATFORM`). It makes the front-end files in `frontend/dist`. Node is only in this stage.
2. The `build` stage runs Gradle once, on the same platform. It makes `logbook-all.jar`. A BuildKit cache mount
   keeps the Gradle cache between builds.
3. The runtime stage starts from `amazoncorretto:25-al2023-headless`, adds a system user `app`, and copies in the jar
   and the front-end files. BuildKit builds this stage once for each platform. The `linux/amd64` copy runs under
   Rosetta.

The image runs as the `app` user with `-XX:MaxRAMPercentage=75`. The BuildKit of the Docker Engine builds it.
`docker buildx ls` shows it as the `colima` builder with the `docker` driver. The build keeps its cache in
`.buildx-cache/`.

## Testcontainers on Colima

Testcontainers does not read Docker contexts, so it needs two settings:

- `~/.testcontainers.properties` sets `docker.host` to the Colima socket on the Mac.
- `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock` gives Ryuk the socket path inside the VM.

A Testcontainers test skips when it cannot reach Docker. The `catchall_test_no_skips` step in `test_everything` fails
the run when a test skipped, so a broken Docker connection does not pass as green.

## What it costs

Measured on an M4 MacBook with 16 GB of RAM, Colima 0.10.3, Docker Engine 29.5.2, on 2026-12-10:

| Item | Value |
|---|---|
| VM memory limit | 8 GiB, half of the laptop's RAM |
| VM process memory (RSS), only the idle buildkit container running | about 550 MB |
| System memory free at the same time | 44% |
| Images on the VM disk | 11.9 GB, 8.0 GB of it reclaimable |
| Build cache on the VM disk | 6.5 GB, 4.5 GB of it reclaimable |

- The 8 GiB is a limit, not a reservation. The VM takes host memory as Linux in the VM uses it.
- The VM does not give memory back until `colima stop`. Apple's Virtualization.framework has no free page reporting,
  so a full Testcontainers run or an image build can push the VM toward 8 GiB, and it stays there. See Lima issues
  [#2789](https://github.com/lima-vm/lima/issues/2789) and [#4220](https://github.com/lima-vm/lima/issues/4220).
- Disk use grows with each image build. `mise run cleanup_disk` prunes old images and build cache, then runs `fstrim` in
  the VM. A prune frees space only in the VM, and `fstrim` gives that space back to the Mac. The VM also runs `fstrim`
  one time each week.
- IntelliJ, the Gradle daemons, the app JVM and AI coding agents share the other half of the RAM.

## Known problems

- **The SSH port forwarder can break.** `docker info` still works, but Testcontainers cannot reach Ryuk and the tests
  skip. `colima restart` fixes it and stops every container. See
  [`.claude/how-we-work/colima-testcontainers.md`](../.claude/how-we-work/colima-testcontainers.md).
- **A name lookup in the VM can take 4 s.** It happens with Lima before 2.3.1 when Colima did not apply `network.dns`.
  An image build with every layer cached then takes about 26 s. See "Name lookups in the VM" in
  [`support/osx_m4/README.md`](../support/osx_m4/README.md#name-lookups-in-the-vm).
- **Apps started from the Dock do not get fish variables.** IntelliJ can miss `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE`.
  Set it in the run configuration if Ryuk fails there.
- **Every local image build makes two platforms.** `app_stack` and `app_dev_incontainer` build `linux/amd64` too, but
  a Mac runs only the `linux/arm64` variant.
- **Some VM changes need a new VM.** A change to `vmType`, `mountType` or `arch` needs `colima delete`, which removes
  the images, volumes and the Postgres data in the VM.

For other ways to run the VM and the cost of a change, see [`vm-alternatives.md`](vm-alternatives.md).
