# syntax=docker/dockerfile:1
# Built by compose (`docker compose --profile app build`) through the buildx `multi` builder
# The Gradle stage runs on the build host's native platform ($BUILDPLATFORM)
# The fat jar is platform-independent
# Only the small runtime stage is built per target platform

ARG GRADLE_IMAGE=gradle:9.9.2-jdk25-corretto
ARG RUNTIME_IMAGE=amazoncorretto:25-al2023-headless

FROM --platform=$BUILDPLATFORM ${GRADLE_IMAGE} AS build

# Pin the Gradle home so the cache mount below is used
ENV GRADLE_USER_HOME=/home/gradle/.gradle
WORKDIR /src
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle/libs.versions.toml gradle/
COPY src ./src
RUN --mount=type=cache,target=/home/gradle/.gradle \
    gradle buildFatJar --no-daemon --no-configuration-cache

FROM ${RUNTIME_IMAGE}
# Amazon AL2023 base is minimal. shadow-utils provides groupadd/useradd
RUN dnf install -y shadow-utils && dnf clean all && rm -rf /var/cache/dnf \
 && groupadd --system app && useradd --system --gid app --no-create-home app \
 # Ktor workdir must be writable (for openapi docs, ectera ectera)
 && install -d -o app -g app /app
WORKDIR /app

COPY --from=build /src/build/libs/logbook-all.jar app.jar
ENV KTOR_ENV=production
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
