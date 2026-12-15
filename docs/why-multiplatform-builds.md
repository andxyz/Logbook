# Why multi-platform builds

The app image is a multi-platform image. One image tag holds two variants: `linux/arm64` and `linux/amd64`.
Docker pulls the variant that matches the CPU of the machine.

- `linux/arm64` runs natively on Apple Silicon Macs for local development.
- `linux/amd64` matches CI and prod.

## Where it is set

The `app` service in [`compose.yaml`](../compose.yaml) sets `platforms: [linux/arm64, linux/amd64]`. Docker buildx
builds the image, not Gradle. It uses the BuildKit of the Docker Engine, which `docker buildx ls` shows as the
`colima` builder. A multi-platform build on this builder needs the containerd image store from
[`support/osx_m4/colima-defaults.yaml`](../support/osx_m4/colima-defaults.yaml).

The `app_image_build`, `app_stack` and `catchall_image_build` mise tasks all build the image this way.

## The fat jar is built once

The fat jar is not platform-specific. `logbook-all.jar` is JVM bytecode, so the same jar runs on any CPU. The
[`Dockerfile`](../Dockerfile) uses this to keep the build short:

1. The Gradle stage runs once, on the native platform of the build machine (`--platform=$BUILDPLATFORM`). It builds
   `logbook-all.jar`.
2. The front-end stage also runs once, on the same platform. It builds the HTML, JavaScript and CSS files of the
   front-end apps, which are the same for every CPU.
3. The runtime stage is built once for each target platform. It is the `amazoncorretto:25-al2023-headless` base
   image with the jar and the front-end files copied in. The JVM is native code, so this stage needs an arm64 copy
   and an amd64 copy.

The two variants have the same jar and the same front-end files. Only the JVM base layer is different.
