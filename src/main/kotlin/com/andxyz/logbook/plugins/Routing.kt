package com.andxyz.logbook.plugins

import com.andxyz.logbook.logbooks.ExposedLogbookRepository
import com.andxyz.logbook.logbooks.LogbookRepository
import com.andxyz.logbook.logbooks.logbookRoutes
import com.andxyz.logbook.users.ExposedUserRepository
import com.andxyz.logbook.users.UserRepository
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

class Repositories(
  val users: UserRepository = ExposedUserRepository(),
  val logbooks: LogbookRepository = ExposedLogbookRepository(),
)

fun Application.configureRouting(devLoginEnabled: Boolean = false, repositories: Repositories = Repositories()) {
  routing {
    get("/health") { call.respond(mapOf("status" to "UP")) }
    if (devLoginEnabled) devLoginRoutes(repositories.users)
    route("/v1") {
      authenticate(SESSION_AUTH) { logbookRoutes(repositories.logbooks) }
      apiV1Stubs()
    }
  }
}
