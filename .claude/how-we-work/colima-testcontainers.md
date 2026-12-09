# Testcontainers tests that skip on Colima

Testcontainers tests can skip with no reason when the Colima SSH port forwarder breaks. `docker info` still works,
so Docker looks healthy.

- Signs: the test log says "Can not connect to Ryuk at localhost:<port>", and `~/.colima/_lima/colima/ha.stderr.log`
  shows `ssh ... -L ... exit status 255`.
- Cause: `@Testcontainers(disabledWithoutDocker = true)` reads a failed Ryuk connection as "no Docker" and skips.
- Check: `docker run -d -p 127.0.0.1::6379 redis:8`, then `nc -z` on that port.
- Fix: `colima restart`. It stops every running container, so ask a developer first.
- Run the Gradle mise tasks with the sandbox off, so they can reach the Docker socket.
