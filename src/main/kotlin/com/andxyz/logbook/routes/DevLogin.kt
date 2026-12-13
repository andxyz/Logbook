package com.andxyz.logbook.routes

import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.plugins.UserSession
import com.andxyz.logbook.slices.demo.DEMO_SUBJECT_PREFIX
import com.andxyz.logbook.slices.users.NewUser
import com.andxyz.logbook.slices.users.UserRepository
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*

private val DEV_USER_NAME = Regex("^[a-z0-9-]{1,30}$")

/** Stands in for the Google login until it exists. Only routed when `auth.dev_login_enabled` is on, which staging and prod refuse. */
fun Route.devLoginRoutes(users: UserRepository) {
  post("/dev/login") {
    val name = call.request.queryParameters["user"] ?: "dev"
    if (!DEV_USER_NAME.matches(name)) {
      throw ProblemException(ProblemType.VALIDATION_FAILED, "user must match ${DEV_USER_NAME.pattern}")
    }
    val subject = "dev:$name"
    val demoUser = users.findByGoogleSubject(DEMO_SUBJECT_PREFIX + name) // a seeded demo user wins over a dev user with the same name
    val user = demoUser ?: users.findByGoogleSubject(subject) ?: users.create(NewUser(subject, "$name@dev.logbook.test", "Dev $name"))
    call.sessions.set(UserSession(user.id))
    call.respond(HttpStatusCode.NoContent)
  }
}
