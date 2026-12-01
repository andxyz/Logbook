# Docker / Colima environment. Installed by bin/osx-setup-docker to ~/.config/fish/conf.d/docker.fish
# The docker CLI itself follows the `colima` context (see ~/.docker/config.json), so DOCKER_HOST is
# deliberately NOT set here. Setting it would override contexts and buildx builder endpoints.

# Testcontainers: Ryuk mounts the socket from inside the VM, where it lives at /var/run/docker.sock.
# The host socket path comes from ~/.testcontainers.properties (docker.host).
set -gx TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE /var/run/docker.sock

# Have compose build through buildx bake (already the default on recent compose; explicit for older).
set -gx COMPOSE_BAKE true
