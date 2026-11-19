# Logbook

Ktor 3.6 / Kotlin 2.4 web app on Java 25.

```sh
docker compose up -d            # postgres, redis, vault
./gradlew run -Pdevelopment     # dev mode with auto-reload
./gradlew test                  # Testcontainers tests are skipped when Docker is unavailable
./gradlew buildFatJar           # build/libs/logbook-all.jar
```

- API: `http://localhost:8080/api/entries`
- Swagger UI: `http://localhost:8080/swagger`, spec at `/openapi`
- Config: `src/main/resources/application.yaml`. Each value can be overridden with an env var, e.g. `SESSION_STORE=jdbc`, `VAULT_ENABLED=true`, `DATADOG_ENABLED=true DD_API_KEY=...`
