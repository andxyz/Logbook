plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ktor)
  alias(libs.plugins.sqldelight)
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

sqldelight {
  databases {
    create("AppDatabase") {
      packageName = "com.andxyz.logbook.db"
      dialect(libs.sqldelight.postgresql.dialect)
      deriveSchemaFromMigrations = true
      verifyMigrations = true
      migrationOutputDirectory = layout.buildDirectory.dir("sqldelight-migrations")
      migrationOutputFileFormat = ".sql"
    }
  }
}

abstract class FlywayMigrations : DefaultTask() {
  @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val generated: DirectoryProperty

  @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: DirectoryProperty

  @get:OutputDirectory abstract val output: DirectoryProperty

  @TaskAction
  fun write() {
    val out = output.get().asFile.also { it.deleteRecursively() }.also { it.mkdirs() }
    val sourceDir = sources.get().asFile
    generated.get().asFile.listFiles().orEmpty().forEach { sql ->
      val flywayOnly = sourceDir.resolve("${sql.nameWithoutExtension}.flyway.sql")
      val appended = if (flywayOnly.exists()) "\n" + flywayOnly.readText() else ""
      out.resolve(sql.name).writeText(sql.readText().trimEnd() + "\n" + appended)
    }
    sourceDir.listFiles().orEmpty().filter { it.name.endsWith(".sql.conf") }.forEach { it.copyTo(out.resolve(it.name)) }
  }
}

val flywayMigrations =
  tasks.register<FlywayMigrations>("flywayMigrations") {
    description = "Write the files that Flyway runs: the SQL of each .sqm, then its .flyway.sql, and each .sql.conf"
    group = "build"
    dependsOn("generateMainAppDatabaseMigrations")
    generated = layout.buildDirectory.dir("sqldelight-migrations")
    sources = layout.projectDirectory.dir("src/main/sqldelight/com/andxyz/logbook/db/migrations")
    output = layout.buildDirectory.dir("flyway/db/migration")
  }

val flywayResources = layout.buildDirectory.dir("flyway")

sourceSets.main { resources.srcDir(flywayMigrations.map { flywayResources.get() }) }

dependencies {
  // Web
  implementation(libs.ktor.server.core)
  implementation(libs.ktor.server.netty)
  implementation(libs.ktor.server.content.negotiation)
  implementation(libs.ktor.serialization.kotlinx.json)
  implementation(libs.ktor.server.status.pages)
  implementation(libs.ktor.server.call.logging)
  implementation(libs.ktor.server.call.id)
  implementation(libs.ktor.server.default.headers)
  implementation(libs.ktor.server.request.validation)

  // Sessions (Redis backed)
  implementation(libs.ktor.server.sessions)
  implementation(libs.ktor.server.auth)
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
  implementation(libs.exposed.json)
  implementation(libs.exposed.migration.jdbc)
  implementation(libs.sqldelight.jdbc.driver)
  implementation(libs.hikari)
  implementation(libs.flyway.core)
  runtimeOnly(libs.flyway.postgresql)
  implementation(libs.postgresql)

  // Resilience
  implementation(libs.resilience4j.circuitbreaker)
  implementation(libs.resilience4j.kotlin)

  // Secrets
  implementation(libs.vault.driver)

  // Config
  implementation(libs.hoplite.core)
  implementation(libs.hoplite.toml)

  // Logging
  implementation(libs.logback.classic)
  implementation(libs.logstash.logback.encoder)

  // Test
  testFixturesApi(platform(libs.testcontainers.bom))
  testFixturesApi(libs.testcontainers.junit.jupiter)
  testFixturesApi(libs.testcontainers.postgresql)
  testFixturesApi(libs.testcontainers.vault)
  testFixturesImplementation(libs.kotlinx.serialization.json)

  testImplementation(libs.ktor.server.test.host)
  testImplementation(libs.ktor.client.mock)
  testImplementation(libs.swagger.parser)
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
  val runEnvAllowlist =
    providers
      .fileContents(layout.projectDirectory.file("gradle/run-env.allowlist"))
      .asText
      .get()
      .lines()
      .map { it.substringBefore('#').trim() }
      .filter { it.isNotEmpty() }
  setEnvironment(runEnvAllowlist.mapNotNull { name -> providers.environmentVariable(name).orNull?.let { name to it } }.toMap())
  if ("APP_KTOR_ENV" !in environment) environment("APP_KTOR_ENV", "dev")
  if ("APP_OPENAPI_DIR" !in environment) environment("APP_OPENAPI_DIR", openApiOutputDir.asFile.absolutePath)
}

tasks.register<JavaExec>("generateCommentMigration") {
  description = "Write a Flyway migration with the COMMENT ON COLUMN statements that APP_DB_URL lacks. Run Flyway first"
  group = "application"
  classpath = sourceSets.main.get().runtimeClasspath
  mainClass = "com.andxyz.logbook.db.MigrationsKt"
  jvmArgs("--enable-native-access=ALL-UNNAMED")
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
          val e2eEnvironments = providers.environmentVariable("APP_KTOR_ENV").filter { it.isNotBlank() }.orElse("dev,test,staging,prod")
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
  setEnvironment(environment.filterKeys { !it.startsWith("APP_") })
  environment("APP_KTOR_ENV", "test")
  environment("APP_OPENAPI_DIR", openApiOutputDir.asFile.absolutePath)
  environment("APP_VAULT_ENABLED", "true")
}

tasks.named<Delete>("clean") {
  delete(openApiOutputDir)
}
