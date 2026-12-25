package com.andxyz.logbook.routes

import com.andxyz.logbook.config.CALLER_AUTH
import com.andxyz.logbook.config.GoogleLogin
import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.slices.apitokens.ApiTokenRepository
import com.andxyz.logbook.slices.apitokens.SqlDelightApiTokenRepository
import com.andxyz.logbook.slices.apitokens.apiTokenRoutes
import com.andxyz.logbook.slices.logbooks.LogbookRepository
import com.andxyz.logbook.slices.logbooks.SqlDelightLogbookRepository
import com.andxyz.logbook.slices.logbooks.logbookRoutes
import com.andxyz.logbook.slices.tags.SqlDelightTagRepository
import com.andxyz.logbook.slices.tags.TagRepository
import com.andxyz.logbook.slices.tags.logbookTagRoutes
import com.andxyz.logbook.slices.tags.tagRoutes
import com.andxyz.logbook.slices.txs.SqlDelightTxRepository
import com.andxyz.logbook.slices.txs.TxRepository
import com.andxyz.logbook.slices.txs.logbookTxRoutes
import com.andxyz.logbook.slices.txs.txRoutes
import com.andxyz.logbook.slices.users.SqlDelightUserRepository
import com.andxyz.logbook.slices.users.UserRepository
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

class Repositories(database: AppDatabase) {
  val users: UserRepository = SqlDelightUserRepository(database)
  val logbooks: LogbookRepository = SqlDelightLogbookRepository(database)
  val tags: TagRepository = SqlDelightTagRepository(database)
  val txs: TxRepository = SqlDelightTxRepository(database)
  val apiTokens: ApiTokenRepository = SqlDelightApiTokenRepository(database)
}

fun Application.configureRouting(repositories: Repositories, google: GoogleLogin, devLoginEnabled: Boolean = false) {
  routing {
    get("/health") { call.respond(mapOf("status" to "UP")) }
    if (devLoginEnabled) devLoginRoutes(repositories.users)
    route("/v1") {
      authenticate(CALLER_AUTH) {
        logbookRoutes(repositories.logbooks)
        tagRoutes(repositories.tags)
        logbookTagRoutes(repositories.logbooks, repositories.tags)
        logbookTxRoutes(repositories.logbooks, repositories.txs)
        txRoutes(repositories.txs)
        apiTokenRoutes(repositories.apiTokens)
        logoutRoute()
      }
      googleLoginRoutes(google, repositories.users)
      apiV1Stubs()
    }
  }
}
