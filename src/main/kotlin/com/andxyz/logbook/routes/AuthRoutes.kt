package com.andxyz.logbook.routes

import com.andxyz.logbook.config.requireSession
import com.andxyz.logbook.config.userId
import com.andxyz.logbook.plugins.UserSession
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*

fun Route.logoutRoute() {
  post("/auth/logout") {
    call.requireSession()
    call.sessions.clear<UserSession>()
    call.application.log.atInfo().setMessage("Signed out").addKeyValue("user.id", call.userId).log()
    call.respond(HttpStatusCode.NoContent)
  }
}
