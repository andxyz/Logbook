package com.andxyz.logbook.config

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.openapi.*
import io.ktor.server.plugins.swagger.*
import io.ktor.server.routing.*
import io.ktor.server.routing.openapi.OpenApiDocSource
import io.swagger.v3.core.util.Yaml
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.servers.Server
import io.swagger.v3.parser.OpenAPIV3Parser
import java.io.File

const val OPENAPI_SPEC = "openapi/documentation.yaml"
const val DEV_LOGIN_SPEC = "openapi/dev-login.yaml"
private const val MAIN_SPEC_REF = "./documentation.yaml#"
const val SAME_ORIGIN_SERVER_URL = "/"

/** springdoc equivalent: serves the spec at /openapi and Swagger UI at /swagger when `openapi.docs_enabled` is true. */
fun Application.configureOpenApi(config: OpenApiSettings, devLoginEnabled: Boolean) {
  if (!config.docsEnabled) return
  val spec = openApiSpec(environment.classLoader, devLoginEnabled)
  val outputDir = config.outputDir
  writeSpecCopy(spec, outputDir)
  routing {
    openAPI(path = "openapi") {
      source = OpenApiDocSource.Text(spec, ContentType.Application.Yaml)
      outputPath = outputDir
    }
    swaggerUI(path = "swagger") {
      source = OpenApiDocSource.Text(spec, ContentType.Application.Yaml)
      remotePath = File(OPENAPI_SPEC).name
    }
  }
}

/**
 * The spec as served: `documentation.yaml` with a same-origin server first, plus the paths and tags of `dev-login.yaml` when dev login is
 * on.
 */
fun openApiSpec(classLoader: ClassLoader, devLoginEnabled: Boolean): String {
  val api = parseSpec(classLoader.readSpec(OPENAPI_SPEC), OPENAPI_SPEC)
  api.servers = listOf(Server().url(SAME_ORIGIN_SERVER_URL).description("The host that serves these docs")) + api.servers.orEmpty()
  if (devLoginEnabled) {
    val devLogin = parseSpec(classLoader.readSpec(DEV_LOGIN_SPEC).replace(MAIN_SPEC_REF, "#"), DEV_LOGIN_SPEC)
    devLogin.paths.forEach { (path, item) ->
      check(path !in api.paths) { "$DEV_LOGIN_SPEC and $OPENAPI_SPEC both have $path" }
      api.paths.addPathItem(path, item)
    }
    api.tags = api.tags.orEmpty() + devLogin.tags.orEmpty()
  }
  return Yaml.pretty(api)
}

private fun ClassLoader.readSpec(name: String): String = checkNotNull(getResource(name)) { "$name is not on the classpath" }.readText()

private fun parseSpec(text: String, name: String): OpenAPI {
  val result = OpenAPIV3Parser().readContents(text)
  check(result.messages.isNullOrEmpty()) { "$name has parser messages: ${result.messages}" }
  return checkNotNull(result.openAPI) { "$name does not parse" }
}

/** Drops the served YAML spec next to the generated HTML as <outputDir>/openapi.yaml. */
private fun Application.writeSpecCopy(spec: String, outputDir: String) {
  runCatching {
    File(outputDir).apply { mkdirs() }.resolve("openapi.yaml").writeText(spec)
  }
    .onFailure {
      log.atWarn().setMessage("Could not write openapi.yaml").addKeyValue("openapi.output_dir", outputDir).setCause(it).log()
    }
}
