plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktor)
}

group = "com.andxyz"
version = "1.0.0-SNAPSHOT"

kotlin {
    jvmToolchain(25)
    compilerOptions {
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

// Where Ktor's OpenAPI HTML docs (default would be ./docs)
val openApiOutputDir = rootProject.layout.projectDirectory.dir("build-docs")

application {
    mainClass = "io.ktor.server.netty.EngineMain"
    // `./gradlew run -Pdevelopment` enables Ktor development mode (auto-reload, verbose errors),
    // the rough equivalent of spring-boot-devtools
    val isDevelopment: Boolean = project.ext.has("development")
    applicationDefaultJvmArgs = listOf("-Dio.ktor.development=$isDevelopment")
}

repositories {
    mavenCentral()
}

dependencies {
    // Web
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.config.yaml)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.server.call.id)
    implementation(libs.ktor.server.default.headers)
    implementation(libs.ktor.server.request.validation)

    // Sessions (Redis or JDBC backed)
    implementation(libs.ktor.server.sessions)
    implementation(libs.lettuce.core)

    // OpenAPI / Swagger UI
    implementation(libs.ktor.server.openapi)
    implementation(libs.ktor.server.swagger)

    // Metrics
    implementation(libs.ktor.server.metrics.micrometer)
    implementation(libs.micrometer.registry.datadog)

    // HTTP client
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)

    // Persistence + migrations
    implementation(libs.exposed.core)
    implementation(libs.exposed.jdbc)
    implementation(libs.exposed.java.time)
    implementation(libs.hikari)
    implementation(libs.flyway.core)
    runtimeOnly(libs.flyway.postgresql)
    runtimeOnly(libs.postgresql)

    // Resilience
    implementation(libs.resilience4j.circuitbreaker)
    implementation(libs.resilience4j.kotlin)

    // Secrets
    implementation(libs.vault.driver)

    // Logging
    implementation(libs.logback.classic)

    // Test
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(platform(libs.junit.bom))
    testImplementation(platform(libs.testcontainers.bom))
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.vault)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.named<JavaExec>("run") {
    systemProperty("openapi.outputDir", openApiOutputDir.asFile.absolutePath)
}

tasks.withType<Test> {
    useJUnitPlatform()
    systemProperty("openapi.outputDir", openApiOutputDir.asFile.absolutePath)
}

tasks.named<Delete>("clean") {
    delete(openApiOutputDir)
}
