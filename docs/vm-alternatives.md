# VM alternatives and the business case

This page compares the current Colima setup with other ways to run containers on a Mac. It ends with a recommendation
for the team of 5 developers. Each developer has an M4 MacBook with 16 GB of RAM and macOS 27.

For how the current setup works, see [`why-vm-and-containers.md`](why-vm-and-containers.md).

## Business Case

**Recommendation: don't switch now.** Tune Colima, which costs about CA$1,500 once, and try OrbStack on 2 laptops at the same time.

- **True microVMs don't fit this stack.** Firecracker and Kata need Linux KVM, so they can't run on a Mac. Apple `container` runs a VM per container, but it has no Docker API, so Ryuk and Testcontainers don't work. It also never gives memory back. Podman with libkrun does give memory back but loses Rosetta, so your `linux/amd64` image build would be about 5x slower.
- **The biggest cost is the broken port forwarder, not RAM.** It makes Testcontainers tests skip until a `colima restart`. A rough guess is CA$4,000 a year for the team, but nobody has counted these incidents. Two cheap fixes might stop it: give Testcontainers the VM's IP address directly (`network.address` plus `TESTCONTAINERS_HOST_OVERRIDE`), or use the gRPC forwarder.
- **Memory:** Apple's Virtualization.framework doesn't return freed memory to macOS. After a test run the VM stays near its peak, up to the 8 GiB limit, until `colima stop`. Lowering the limit to 6 GiB caps the worst case.
- **OrbStack** is technically the best drop-in: it returns memory, keeps Rosetta and starts fastest. It costs about CA$662 a year for 5 seats. That pays for itself even in the low-incident case, but only if tuning Colima doesn't fix the forwarder.
- **Docker Desktop** may be free for you, but only if the company has fewer than 250 staff and less than US$10M revenue. The doc treats that as an open question because I don't know your company's size.
- **More RAM:** a 24 GB minimum at the next laptop refresh is the honest long-term fix.

The doc lists the decision triggers. Several things are still guesses until a 2-week measurement: the dev rate of CA$100/h, the exchange rate, how often the forwarder breaks, and how much memory the VM holds after `test_everything`. The two research passes disagreed on whether `network.address` needs root on `vz`, so the doc lists that as not verified.

## The problem to solve

The current setup works. It has three costs:

1. **Silent test skips.** Colima's SSH port forwarder can break. Testcontainers then cannot reach Ryuk, the tests skip,
   and the fix is `colima restart`. `catchall_test_no_skips` catches the skip, but the developer still loses time.
2. **Memory that stays taken.** The VM can use up to 8 GiB of a 16 GB laptop. Apple's Virtualization.framework does
   not give freed guest memory back to macOS, so after a test run or an image build the VM keeps its high-water mark
   until `colima stop`. IntelliJ, Gradle, the app JVM and AI agents share the rest.
3. **Two sockets to configure.** Testcontainers needs `docker.host` in `~/.testcontainers.properties` and
   `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE` for Ryuk. IntelliJ started from the Dock can miss the second one.

Nobody has measured how often (1) happens or how high (2) goes after `test_everything`. The plan below starts with
those measurements.

## What "microVM" means on a Mac

A microVM is a small VM with few devices that boots in well under a second. Firecracker and Kata Containers are the
best-known ones. They need Linux KVM (`/dev/kvm`), so they cannot run on macOS. They matter only for Linux CI.

On a Mac, the microVM options use Apple's own frameworks:

- **Apple `container`** runs each container in its own small VM on Virtualization.framework.
- **libkrun / krunkit** is a small VM monitor on Hypervisor.framework. Podman 6 uses it by default. Colima and Lima can
  use it as `vmType: krunkit`.

The other options run one shared Linux VM, like Colima does today.

## The options

| Option | Model | Idle RAM / cold start (1) | Gives memory back | amd64 at near-native speed | Docker API, compose, buildx | Testcontainers | Cost for 5 devs |
|---|---|---|---|---|---|---|---|
| Colima `vz` (today) | One shared VM | 2.2 GB / 9.0 s | No | Yes, Rosetta | Yes | Works with two overrides | Free |
| Colima `krunkit` | One shared libkrun VM | Not measured | Yes | **No**, QEMU about 5x slower | Yes | Same as today | Free |
| OrbStack 2.2.5 | One shared custom VM | 1.0 GB / 1.7 s | Yes (vendor claim) | Yes, Rosetta | Yes | Expected to work with no overrides. Not tested here | US$96 per seat per year |
| Docker Desktop 4.102 | One shared VM | 2.9 GB / 2.4 s | Docker VMM only. The VZ mode stops the VM after 5 min idle | VZ mode only. Docker VMM has no Rosetta | Yes | Supported and tested by Testcontainers | Free under 250 staff **and** US$10M revenue. Else US$15 to US$24 per seat per month |
| Podman 6.2 (libkrun) | One shared VM | Not measured | Yes | **No** on libkrun | Compat API. buildx `--load` not verified | Needs a rootful machine, or Ryuk off | Free |
| Apple `container` 1.7 | **One VM per container** | About 0.3 GB per container | **No**, by Apple's own docs | Yes, Rosetta | **No** Docker API, no first-party compose, no buildx | Only through a third-party shim, with Ryuk off | Free |

(1) From one independent test on an M4 with macOS 27.0, engine plus one nginx container
([computingforgeeks, Nov 2026](https://computingforgeeks.com/docker-desktop-vs-orbstack-vs-colima/)). The test host was
under load, so treat the numbers as rough. It measures a different thing from the 550 MB RSS in
[`why-vm-and-containers.md`](why-vm-and-containers.md#what-it-costs).

The same test timed bind-mount file work (untar 20,000 files): OrbStack 3.4 s, Apple `container` 7.5 s, Colima 7.8 s,
Docker Desktop 9.0 s. A second test on an M3 found the same order
([zot24, Apr 2026](https://github.com/zot24/macos-container-benchmarks)).

Nobody has published an independent idle CPU or battery test. OrbStack claims about 0.1% CPU at idle.

## What each option changes for us

### Tune Colima (stay on `vz`)

- **Fix the port forwarder.** Two routes exist, and the Testcontainers docs describe the first one for Colima:
  - Start Colima with `network.address: true` and set `TESTCONTAINERS_HOST_OVERRIDE` to the VM IP. Testcontainers
    then connects to the VM directly, not through the SSH forwarder. On `vz`, Colima uses VZNAT for this, so the
    technical research found no need for `sudo`. The cost research said the network helper needs root. Check this in
    the pilot.
  - Set `portForwarder: grpc`. Lima has used gRPC as its default since v1.1. Colima still calls it "experimental".
- **Lower the memory limit to 6 GiB.** This caps the high-water mark 2 GiB lower. Check that the buildx Gradle stage
  still fits.
- **Upgrade Lima to 2.3.1.** It fixes high CPU use in `mountInotify` after a large batch of writes. We run with
  `mountInotify: true`.
- **Stop the VM when you do not need it.** `colima stop` is the only way to get the memory back on `vz`.
- **Do not use `vmType: krunkit` yet.** It gives memory back, but it has no Rosetta. The `linux/amd64` half of
  `catchall_image_build` would run about 5x slower. Lima calls it "experimental" and documents it for GPU use.

What stays the same: compose, buildx with the containerd store, Rosetta, the setup script and the image store. Colima's
last release, 0.10.3, is from June 2026. Lima is active.

### OrbStack

- **Sockets.** It creates an `orbstack` context and, with admin rights, links `/var/run/docker.sock`. Testcontainers
  then finds the default socket. We could drop `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE` and the `docker.host` line.
  Testcontainers does not test OrbStack, so run the tests before relying on this.
- **Ports.** Its own port forwarding replaces Lima's SSH forwarder. The silent-skip failure should go away.
- **No change** to `compose.yaml`, `config/nginx.conf.template`, the `host.docker.internal` fallback, the mkcert bind mounts
  or the buildx `multi` builder. Turn on its containerd image store (opt-in since v2.2.0) so `--load` of the
  multi-platform image works.
- **Migration.** It cannot import Colima's images. Each developer pulls again and rebuilds about 18 GB of images and
  build cache, and recreates the dev Postgres volume.
- **Watch for.** One test found `docker compose up` slower than on Colima (12.9 to 19.4 s against 2.6 s). Time
  `app_services_only` in the pilot. OrbStack is closed source from one vendor. It serves the standard Docker API, so a
  move back to Colima is a reinstall.
- **Licence.** Commercial use needs Pro. The free tier is for personal use only. The 30-day Pro trial allows commercial
  use.

### Docker Desktop

- Testcontainers tests against Docker Desktop on Mac, so it is the best-supported runtime for our tests.
- Use the Apple Virtualization mode, not Docker VMM. Docker VMM gives memory back but has no Rosetta, so amd64 builds
  get slow. The Apple Virtualization mode has the same no-reclaim problem as Colima. Its Resource Saver stops the VM
  after 5 minutes with no containers, and a wake takes 3 to 10 seconds.
- The 4.100 update hid existing images when it moved to the containerd store. 4.101 fixed it.
- It is free only if the company has fewer than 250 staff **and** less than US$10M revenue. Docker changed these terms
  before.

### Podman with libkrun

- No Rosetta on libkrun. amd64 runs through QEMU-user, which the Podman community calls slow and prone to SIGSEGV. The
  `applehv` provider has Rosetta, but then memory is not given back.
- Ryuk needs `podman machine init --rootful`, or Ryuk must be off.
- No containerd image store. The native route is `podman build --manifest`, which means new build tasks.
- This option has the most migration work and the most risk.

### Apple `container`

This is the true microVM option on a Mac, and it is not ready for this stack:

- It has no Docker API. Testcontainers works only through the third-party `socktainer` shim, which calls itself
  experimental and needs `TESTCONTAINERS_RYUK_DISABLED=true`. Containers then stay behind after a test crash.
- It has no first-party compose. Profiles and health-check `depends_on` are not certain to work in community tools.
- `host.docker.internal` does not exist. The replacement needs `sudo`, turns off iCloud Private Relay and is lost on
  restart.
- Each container VM gets 1 GiB by default and never gives it back. Four services plus a 2 GiB builder can hold 6 GiB,
  which is worse than one shared VM.
- It builds images into its own store, with no buildx cache export and no `--load`.

### Move work off the laptop

- **Build `linux/amd64` in CI only.** This takes the amd64 half out of the local `test_everything`. The repo has no CI
  yet, so this needs CI first. Until then, nothing checks amd64 before a push.
- **Testcontainers Cloud** runs the test containers remotely. It needs a Docker Team plan, still needs the local VM for
  compose, and sends test data off the laptop. The fixtures look synthetic, so the PIPEDA and GDPR concern is low.
- **A remote Docker host** breaks the mkcert bind mounts from `$HOME` and the `127.0.0.1` port publishing. Not
  recommended.

### Buy more RAM

RAM in these laptops cannot be upgraded. A 24 GB machine is the real fix for IntelliJ, Gradle, AI agents and a VM that
share 16 GB. It makes sense at the next laptop refresh, not now.

## Costs in detail

### Assumptions

Change these and the totals change with them:

- Loaded developer cost: CA$100 per hour.
- Exchange rate: US$1 = CA$1.38. Not looked up.
- Port-forwarder failures: 2 per developer per month, 20 minutes each. That is 40 hours a year for the team, or
  CA$4,000. The low case (0.5 a month, 15 minutes) is CA$750. The high case (4 a month, 30 minutes) is CA$12,000.
  **Nobody has counted these yet.**

### Cost for 5 developers, in CA$

| Option | Licences per year | One-time work | Upkeep change per year | 1 year | 3 years |
|---|---|---|---|---|---|
| Tune Colima | 0 | 15 h = 1,500 | 0 | **1,500** | **1,500** |
| OrbStack Pro | 5 × US$96 = 662 | 31 h = 3,100 | −12 h = −1,200 | **2,562** | **1,487** |
| Docker Desktop, free tier | 0 | 3,100 | −1,200 | **1,900** | **−500** |
| Docker Desktop Team | 5 × US$15 × 12 = 1,242 | 3,100 | −1,200 | **3,142** | **3,226** |
| Docker Desktop Business | 5 × US$24 × 12 = 1,987 | 3,100 | −1,200 | **3,887** | **5,462** |
| Podman (libkrun) | 0 | 60 h = 6,000 | +24 h = +2,400 | **8,400** | **13,200** |
| amd64 build in CI only | about 612 | 12 h = 1,200 | 0 | **1,812** | **3,036** |
| Testcontainers Cloud | about 2,037 | 16 h = 1,600 | 0 | **3,637** | **7,711** |
| 24 GB laptops now | about 9,745 before resale | about 5 h | 0 | **about 10,245** | same |
| 24 GB at the next refresh | about 2,250 extra | 0 | 0 | **2,250** | same |
| Apple `container` | Not viable today | | | | |

- **One-time work.** Tune Colima is 10 hours for one owner, plus 1 hour per developer. OrbStack and Docker Desktop are
  16 hours for one owner, plus 3 hours per developer to install, rebuild images and get one green `test_everything`.
  Podman is 40 plus 4 per developer.
- **Upkeep change.** The −12 hours for OrbStack and Docker Desktop is a guess. It assumes less forwarder triage and one
  socket to configure.
- **24 GB price.** CA$1,949 is a reseller's listed price for an M5 Air with 24 GB. The 16 GB base is CA$1,499. Apple's
  own Canadian price for the upgrade was not confirmed.

### What the numbers say

- **Port-forwarder failures are the largest cost.** At the base case they cost more than any option.
- **Tuning Colima is the cheapest fix**, if it stops the failures.
- **OrbStack pays for itself quickly** if tuning does not work. CA$662 a year equals 6.6 developer-hours for the whole
  team, which is less than even the low case.
- **The microVM options cost more than they save.** Podman with libkrun and Apple `container` give memory back, but they
  lose Rosetta or the Docker API. Our image build and Testcontainers need both.
- **Freed RAM is not yet a number.** The idle VM uses about 550 MB, so idle gains are small. The figure that matters is
  RSS after `test_everything`, and the pilot must measure it.

## Recommendation

Do not switch platforms now. Tune Colima, and test OrbStack on two laptops at the same time.

1. **Weeks 0 to 2: measure.**
   - Log each `colima restart` and the reason for it.
   - Record VM RSS and swap after `test_everything` with `memory_pressure` and `vm_stat`. Activity Monitor does not show
     the reclaim correctly.
   - Time `catchall_image_build` with only `linux/arm64` and with both platforms.
   - Time `mise run app_services_only`.
2. **Weeks 2 to 6: pilot.**
   - On 3 laptops: tune Colima (port-forwarder fix, `memory: 6`, Lima 2.3.1).
   - On 2 laptops: OrbStack with the 30-day Pro trial. Run `test_everything` from Gradle and from IntelliJ.
3. **Decide with these triggers.**
   - Switch to OrbStack Pro if tuned Colima still has more than 1 forwarder failure per developer per month, or if
     OrbStack holds at least 1.5 GB less RAM after `test_everything`.
   - Choose Docker Desktop instead of OrbStack if the company is under 250 staff and US$10M revenue, and the pilot
     shows no loss of RAM or speed.
   - Leave Colima in any case if a macOS 27 update breaks it for more than a week, or if Colima has no release by
     mid-2027.
   - Build `linux/amd64` in CI only when the team adds CI, or if the amd64 build adds more than about 2 minutes to
     `test_everything`.
   - Make 24 GB the minimum at the next laptop refresh if swap is above 2 GB on a normal day after tuning.
   - Look at Apple `container` again when it ships a Docker API socket, or when Testcontainers or compose support it.

## Not verified

- Testcontainers with OrbStack, and OrbStack's memory reclaim. Both are vendor claims until the pilot.
- Whether `network.address: true` on `vz` needs root.
- Whether a change to `memory` or the port forwarder needs only `colima restart`, not `colima delete`.
- buildx `--load` of a multi-platform image into Podman.
- Idle CPU and battery use for every option.
- The CAD exchange rate, Apple's CAD price for the RAM upgrade and the included GitHub Actions minutes.

## Sources

All seen on 2026-12-10.

- Benchmarks: [computingforgeeks (Nov 2026)](https://computingforgeeks.com/docker-desktop-vs-orbstack-vs-colima/),
  [zot24/macos-container-benchmarks (Apr 2026)](https://github.com/zot24/macos-container-benchmarks)
- Colima: [releases](https://github.com/abiosoft/colima/releases),
  [default config](https://github.com/abiosoft/colima/blob/main/embedded/defaults/colima.yaml),
  [FAQ](https://github.com/abiosoft/colima/blob/main/docs/FAQ.md)
- Lima: [releases](https://github.com/lima-vm/lima/releases), [port forwarders](https://lima-vm.io/docs/config/port/),
  memory issues [#2789](https://github.com/lima-vm/lima/issues/2789) and [#4220](https://github.com/lima-vm/lima/issues/4220),
  balloon PR [#4828](https://github.com/lima-vm/lima/pull/4828)
- libkrun and krunkit: [libkrun](https://github.com/containers/libkrun),
  [free page reporting PR #703](https://github.com/containers/libkrun/pull/703),
  [krunkit](https://github.com/containers/krunkit)
- OrbStack: [pricing](https://orbstack.dev/pricing), [licensing](https://docs.orbstack.dev/licensing),
  [efficiency](https://docs.orbstack.dev/efficiency), [Docker docs](https://docs.orbstack.dev/docker/),
  [release notes](https://docs.orbstack.dev/release-notes)
- Docker Desktop: [VMM](https://docs.docker.com/desktop/features/vmm/),
  [Resource Saver](https://docs.docker.com/desktop/use-desktop/resource-saver/),
  [release notes](https://docs.docker.com/desktop/release-notes/), [pricing](https://www.docker.com/pricing/),
  [licence FAQ](https://www.docker.com/pricing/faq/)
- Podman: [podman machine](https://docs.podman.io/en/latest/markdown/podman-machine.1.html),
  [releases](https://github.com/containers/podman/releases),
  [Rosetta status](https://blog.podman.io/2025/08/podman-5-6-released-rosetta-status-update/),
  [amd64 discussion #28549](https://github.com/containers/podman/discussions/28549)
- Apple `container`: [repository](https://github.com/apple/container),
  [technical overview](https://github.com/apple/container/blob/main/docs/technical-overview.md),
  [socktainer](https://github.com/socktainer/socktainer),
  [socktainer with Testcontainers](https://socktainer.github.io/tutorial/testcontainers),
  [container-compose](https://github.com/mcrich23/container-compose)
- Testcontainers: [supported Docker environments](https://java.testcontainers.org/supported_docker_environment/),
  [Testcontainers Cloud pricing](https://testcontainers.com/cloud/pricing/)
- Firecracker: [getting started](https://github.com/firecracker-microvm/firecracker/blob/main/docs/getting-started.md)
- CI and hardware: [GitHub Actions runner pricing](https://docs.github.com/en/billing/reference/actions-runner-pricing),
  [M5 MacBook Air in Canada](https://www.iphoneincanada.ca/2026/03/03/m5-macbook-air-in-canada-price-up-100-but-now-starts-with-512gb-storage/)
