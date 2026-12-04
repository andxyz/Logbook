package com.andxyz.logbook.plugins

import com.andxyz.logbook.config.OpenApiSettings
import io.ktor.server.application.*
import io.ktor.server.plugins.openapi.*
import io.ktor.server.plugins.swagger.*
import io.ktor.server.routing.*
import java.io.File

private const val OPENAPI_SPEC = "openapi/documentation.json"

/** springdoc equivalent: serves the spec at /openapi and Swagger UI at /swagger. */
fun Application.configureOpenApi(config: OpenApiSettings) {
    val outputDir = config.outputDir
    writeSpecCopy(outputDir)
    routing {
        openAPI(path = "openapi", swaggerFile = OPENAPI_SPEC) {
            outputPath = outputDir
        }
        swaggerUI(path = "swagger", swaggerFile = OPENAPI_SPEC)
    }
}

/** Drops the raw JSON spec next to the generated HTML as <outputDir>/openapi.json. */
private fun Application.writeSpecCopy(outputDir: String) {
    val spec = environment.classLoader.getResource(OPENAPI_SPEC)?.readText()
    if (spec == null) {
        log.atWarn()
            .setMessage("OpenAPI spec not found on classpath; skipping openapi.json copy")
            .addKeyValue("openapi.spec", OPENAPI_SPEC)
            .log()
        return
    }
    runCatching {
        File(outputDir).apply { mkdirs() }.resolve("openapi.json").writeText(spec)
    }.onFailure {
        log.atWarn()
            .setMessage("Could not write openapi.json")
            .addKeyValue("openapi.output_dir", outputDir)
            .setCause(it)
            .log()
    }
}
