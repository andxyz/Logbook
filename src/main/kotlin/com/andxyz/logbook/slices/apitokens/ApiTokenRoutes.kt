package com.andxyz.logbook.slices.apitokens

import com.andxyz.logbook.api.RequestBody
import com.andxyz.logbook.api.cursorNotInList
import com.andxyz.logbook.api.listParams
import com.andxyz.logbook.api.pathId
import com.andxyz.logbook.api.receiveRequestBody
import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.api.toListResponse
import com.andxyz.logbook.config.requireRecentLogin
import com.andxyz.logbook.config.requireSession
import com.andxyz.logbook.config.userId
import com.andxyz.logbook.db.IdPrefix
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

val DEFAULT_LIFETIME: Duration = Duration.ofDays(90)
val MAX_LIFETIME: Duration = Duration.ofDays(365)
private const val NAME_MAX_LENGTH = 100

@Serializable
data class ApiTokenResponse(
  val id: String,
  @SerialName("object") val objectType: String,
  val name: String,
  @SerialName("token_hint") val tokenHint: String,
  @SerialName("expires_at") val expiresAt: String,
  @SerialName("created_at") val createdAt: String,
)

@Serializable
data class ApiTokenCreatedResponse(
  val id: String,
  @SerialName("object") val objectType: String,
  val name: String,
  @SerialName("token_hint") val tokenHint: String,
  @SerialName("expires_at") val expiresAt: String,
  @SerialName("created_at") val createdAt: String,
  val token: String,
) {
  override fun toString() = "ApiTokenCreatedResponse(id=$id, token=<hidden>)"
}

@Serializable data class DeletedApiTokenResponse(val id: String, @SerialName("object") val objectType: String, val deleted: Boolean)

fun ApiToken.apiId() = publicId.toApiId(IdPrefix.API_TOKEN)

fun ApiToken.toResponse() = ApiTokenResponse(apiId(), "api_token", name, tokenLast4, expiresAt.toString(), createdAt.toString())

fun IssuedApiToken.toResponse() =
  with(apiToken) {
    ApiTokenCreatedResponse(apiId(), "api_token", name, tokenLast4, expiresAt.toString(), createdAt.toString(), token)
  }

fun Route.apiTokenRoutes(apiTokens: ApiTokenRepository) {
  route("/api_tokens") {
    get {
      call.requireSession()
      val params = call.listParams(IdPrefix.API_TOKEN)
      val page = apiTokens.list(call.userId, params.limit, params.cursor) ?: cursorNotInList(checkNotNull(params.cursor))
      call.respond(page.toListResponse { it.toResponse() })
    }
    post {
      call.requireRecentLogin()
      val body = call.receiveRequestBody()
      body.allowFields(writable = setOf("name", "expires_at"), readOnly = setOf("id", "object", "token", "token_hint", "created_at"))
      val now = Instant.now()
      val name = body.tokenName()
      val expiresAt = body.expiresAt(now)
      body.throwIfInvalid()
      val issued = apiTokens.create(call.userId, checkNotNull(name), expiresAt ?: now.plus(DEFAULT_LIFETIME))
      call.logApiToken("API token created", issued.apiToken.apiId(), issued.apiToken.userId)
      call.response.header(HttpHeaders.CacheControl, "no-store")
      call.respond(HttpStatusCode.Created, issued.toResponse())
    }
    delete("/{api_token_id}") {
      call.requireSession()
      val id = call.pathId("api_token_id", IdPrefix.API_TOKEN)
      if (!apiTokens.delete(call.userId, id)) throw ProblemException(ProblemType.NOT_FOUND)
      val apiTokenId = id.toApiId(IdPrefix.API_TOKEN)
      call.logApiToken("API token revoked", apiTokenId, call.userId)
      call.respond(DeletedApiTokenResponse(apiTokenId, "api_token", deleted = true))
    }
  }
}

private fun ApplicationCall.logApiToken(message: String, apiTokenId: String, userId: Long) =
  application.log.atInfo().setMessage(message).addKeyValue("api_token.id", apiTokenId).addKeyValue("user.id", userId).log()

private fun RequestBody.tokenName(): String? {
  val name = string("name", "name_invalid", NAME_MAX_LENGTH, required = true) ?: return null
  if (name.isBlank()) error("name", "name_invalid", "name must not be empty or only spaces")
  return name
}

private fun RequestBody.expiresAt(now: Instant): Instant? {
  val expiresAt = timestamp("expires_at", "expires_at_invalid") ?: return null
  if (expiresAt <= now || expiresAt > now.plus(MAX_LIFETIME)) {
    error("expires_at", "expires_at_invalid", "expires_at must be in the future and at most ${MAX_LIFETIME.toDays()} days away")
  }
  return expiresAt
}
