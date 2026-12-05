package com.andxyz.logbook.plugins

import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Application.configureRouting() {
  routing {
    get("/health") { call.respond(mapOf("status" to "UP")) }
    route("/v1") { apiV1Stubs() }
  }
}
