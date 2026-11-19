package com.andxyz.logbook.entries

import io.ktor.http.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.requestvalidation.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun RequestValidationConfig.entryValidation() {
    validate<NewEntry> {
        val errors = buildList {
            if (it.title.isBlank()) add("title must not be blank")
            if (it.title.length > 200) add("title must be at most 200 characters")
            if (it.body.isBlank()) add("body must not be blank")
        }
        if (errors.isEmpty()) ValidationResult.Valid else ValidationResult.Invalid(errors)
    }
}

fun Route.entryRoutes(repo: EntryRepository) = route("/api/entries") {
    get { call.respond(repo.all()) }

    get("/{id}") {
        val id = call.idParam()
        call.respond(repo.find(id) ?: throw NotFoundException("entry $id"))
    }

    post {
        val created = repo.create(call.receive<NewEntry>())
        call.response.header(HttpHeaders.Location, "/api/entries/${created.id}")
        call.respond(HttpStatusCode.Created, created)
    }

    delete("/{id}") {
        val id = call.idParam()
        if (!repo.delete(id)) throw NotFoundException("entry $id")
        call.respond(HttpStatusCode.NoContent)
    }
}

private fun io.ktor.server.routing.RoutingCall.idParam(): Long =
    parameters["id"]?.toLongOrNull() ?: throw BadRequestException("id must be a number")
