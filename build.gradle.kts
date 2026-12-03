plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktor)
    `java-test-fixtures`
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
    mainClass = "com.andxyz.logbook.ApplicationKt"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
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

    // Config
    implementation(libs.hoplite.core)

    // Logging
    implementation(libs.logback.classic)
    implementation(libs.logstash.logback.encoder)

    // Test
    testFixturesApi(platform(libs.testcontainers.bom))
    testFixturesApi(libs.testcontainers.junit.jupiter)
    testFixturesApi(libs.testcontainers.postgresql)
    testFixturesApi(libs.testcontainers.vault)
    testFixturesImplementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project))
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.named<Jar>("shadowJar") {
    manifest {
        attributes("Enable-Native-Access" to "ALL-UNNAMED")
    }
}

tasks.named<JavaExec>("run") {
    systemProperty("openapi.outputDir", openApiOutputDir.asFile.absolutePath)
    val runEnvAllowlist = providers.fileContents(layout.projectDirectory.file("gradle/run-env.allowlist"))
        .asText.get().lines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
    setEnvironment(runEnvAllowlist.mapNotNull { name -> providers.environmentVariable(name).orNull?.let { name to it } }.toMap())
    if ("APP_KTOR_ENV" !in environment) environment("APP_KTOR_ENV", "dev")
    if ("APP_VAULT_ADDR" !in environment) environment("APP_VAULT_ADDR", "http://localhost:8200")
}

testing {
    suites {
        register<JvmTestSuite>("e2eTest") {
            useJUnitJupiter(libs.versions.junit.get())
            dependencies {
                implementation(libs.kotlin.test.junit5)
                implementation(platform(libs.junit.bom))
                implementation(libs.junit.jupiter.params)
                implementation(testFixtures(project()))
                implementation(libs.kotlinx.serialization.json)
            }
            targets.all {
                testTask.configure {
                    val fatJar = tasks.named<Jar>("shadowJar").flatMap { it.archiveFile }
                    inputs.file(fatJar)
                    val e2eEnvironments = providers.environmentVariable("APP_KTOR_ENV")
                        .filter { it.isNotBlank() }
                        .orElse("dev,test,staging,prod")
                    inputs.property("deploymentEnvironment", e2eEnvironments)
                    systemProperty("e2e.environments", e2eEnvironments.get())
                    systemProperty("e2e.jar", fatJar.get().asFile.absolutePath)
                    shouldRunAfter(tasks.test)
                }
            }
        }
    }
}

tasks.named("check") {
    dependsOn(testing.suites.named("e2eTest"))
}

tasks.withType<Test> {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    systemProperty("openapi.outputDir", openApiOutputDir.asFile.absolutePath)
    setEnvironment(environment.filterKeys { !it.startsWith("APP_") })
    environment("APP_KTOR_ENV", "test")
    environment("APP_VAULT_ENABLED", "true")
}

tasks.named<Delete>("clean") {
    delete(openApiOutputDir)
}

abstract class ExtractDependencySources : DefaultTask() {
    @get:InputFiles
    abstract val sourceJars: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val fileSystem: FileSystemOperations

    @get:Inject
    abstract val archives: ArchiveOperations

    @TaskAction
    fun extract() {
        fileSystem.sync {
            into(outputDir)
            duplicatesStrategy = DuplicatesStrategy.EXCLUDE
            include("**/*.kt", "**/*.java", "**/*.md")
            sourceJars.forEach { jar ->
                from(archives.zipTree(jar)) { into(jar.name.removeSuffix("-sources.jar")) }
            }
        }
    }
}

val dependencySourceJars = configurations.testRuntimeClasspath.map { classpath ->
    classpath.incoming.artifactView {
        withVariantReselection()
        lenient(true)
        attributes {
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.DOCUMENTATION))
            attribute(DocsType.DOCS_TYPE_ATTRIBUTE, objects.named(DocsType.SOURCES))
            attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        }
    }.files
}

tasks.register<ExtractDependencySources>("dependencySources") {
    group = "documentation"
    description = "Unpacks the sources (with KDoc) of every dependency into .docs/sources"
    sourceJars.from(dependencySourceJars)
    outputDir = layout.projectDirectory.dir(".docs/sources")
}
