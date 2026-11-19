package com.andxyz.logbook.plugins

import com.andxyz.logbook.entries.EntryRepository
import com.andxyz.logbook.entries.entryRoutes
import com.andxyz.logbook.entries.entryValidation
import io.ktor.server.application.*
import io.ktor.server.plugins.requestvalidation.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Application.configureRouting(entries: EntryRepository) {
    install(RequestValidation) { entryValidation() }
    routing {
        get("/health") { call.respond(mapOf("status" to "UP")) }
        entryRoutes(entries)
    }
}
