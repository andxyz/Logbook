# syntax=docker/dockerfile:1
# Built by compose (`docker compose --profile app build`) through the buildx `multi` builder.
# The Gradle stage runs on the build host's native platform ($BUILDPLATFORM). The fat jar is
# platform-independent, so only the small runtime stage is built per target platform.

ARG GRADLE_IMAGE=gradle:9.9.2-jdk25
ARG RUNTIME_IMAGE=eclipse-temurin:25-jre

FROM --platform=$BUILDPLATFORM ${GRADLE_IMAGE} AS build
WORKDIR /src
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle/libs.versions.toml gradle/
COPY src ./src
RUN --mount=type=cache,target=/home/gradle/.gradle \
    gradle buildFatJar --no-daemon --no-configuration-cache

FROM ${RUNTIME_IMAGE}
RUN groupadd --system app && useradd --system --gid app --no-create-home app \
 # Ktor's openAPI plugin extracts the spec into ./docs at startup, so the workdir must be writable.
 && install -d -o app -g app /app
WORKDIR /app
COPY --from=build /src/build/libs/logbook-all.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
