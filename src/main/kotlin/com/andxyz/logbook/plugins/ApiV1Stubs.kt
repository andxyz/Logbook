package com.andxyz.logbook.plugins

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.routing.*

fun Route.apiV1Stubs() { // one stub per operation in openapi/documentation.yaml; OpenApiRoutesTest keeps the two lists equal
  route("/auth") {
    get("/google/start") { call.notImplemented() }
    get("/google/callback") { call.notImplemented() }
    post("/logout") { call.notImplemented() }
  }
  route("/me") {
    get { call.notImplemented() }
    patch { call.notImplemented() }
    delete { call.notImplemented() }
  }
  route("/logbooks") {
    get { call.notImplemented() }
    post { call.notImplemented() }
    route("/{logbook_id}") {
      get { call.notImplemented() }
      patch { call.notImplemented() }
      delete { call.notImplemented() }
      route("/txs") {
        get { call.notImplemented() }
        post { call.notImplemented() }
      }
    }
  }
  route("/txs/{tx_id}") {
    get { call.notImplemented() }
    patch { call.notImplemented() }
    delete { call.notImplemented() }
    get("/versions") { call.notImplemented() }
  }
  get("/providers") { call.notImplemented() }
  get("/traits") { call.notImplemented() }
}

private suspend fun ApplicationCall.notImplemented() =
  respondProblem(HttpStatusCode.NotImplemented, "not_implemented", "The operation is not implemented yet")
