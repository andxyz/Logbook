package com.andxyz.logbook.plugins

import com.andxyz.logbook.users.ExposedUserRepository
import com.andxyz.logbook.users.UserRepository
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

class Repositories(val users: UserRepository = ExposedUserRepository())

fun Application.configureRouting(devLoginEnabled: Boolean = false, repositories: Repositories = Repositories()) {
  routing {
    get("/health") { call.respond(mapOf("status" to "UP")) }
    if (devLoginEnabled) devLoginRoutes(repositories.users)
    route("/v1") { apiV1Stubs() }
  }
}
