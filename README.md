# Logbook

### Docker Setup (macOS, Apple Silicon)

Docker runs on Colima (vz + virtiofs) with a buildx `multi` builder. Config files live in `support/osx_m4/`; see [`support/osx_m4/docker-setup.md`](support/osx_m4/docker-setup.md).

```sh
mise x -- go run bin/osx-setup-docker.go --dry-run   # suggested: preview every action, change nothing
mise x -- go run bin/osx-setup-docker.go --help      # lists steps; --skip a,b skips them
mise x -- go run bin/osx-setup-docker.go             # prompts yes/no (y/n) per step
```

### Ktor 3.6 / Kotlin 2.4 web app on Java 25.

```sh
docker compose up -d            # postgres, redis, vault
docker compose --profile app up -d --build    # deps + app image (linux/arm64 + linux/amd64)
./gradlew run -Pdevelopment     # dev mode with auto-reload
./gradlew test                  # Testcontainers tests are skipped when Docker is unavailable
./gradlew buildFatJar           # build/libs/logbook-all.jar
```

- API: `http://localhost:8080/api/entries`
- Swagger UI: `http://localhost:8080/swagger`, spec at `/openapi`
- Config: `src/main/resources/application.yaml`. Each value can be overridden with an env var, e.g. `SESSION_STORE=jdbc`, `VAULT_ENABLED=true`, `DATADOG_ENABLED=true DD_API_KEY=...`

### Local mise setup

```shell
mise use --pin java@corretto-25
mise use --pin maven@3
```
