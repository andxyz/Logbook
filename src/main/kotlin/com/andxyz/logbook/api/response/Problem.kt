package com.andxyz.logbook.api.response

import com.andxyz.logbook.config.AppJson
import com.andxyz.logbook.config.BEARER_CHALLENGE
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.callid.*
import io.ktor.server.response.*
import io.ktor.util.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val PROBLEM_TYPE_BASE = "https://api.logbook.andxyz.com/problems/"

enum class ProblemType(val status: HttpStatusCode, val title: String) {
  BODY_INVALID(HttpStatusCode.BadRequest, "The body is not a JSON object"),
  VALIDATION_FAILED(HttpStatusCode.BadRequest, "The request has invalid fields"),
  ID_INVALID(HttpStatusCode.BadRequest, "An ID in the request is not valid"),
  IDEMPOTENCY_KEY_REQUIRED(HttpStatusCode.BadRequest, "The request needs an Idempotency-Key header"),
  IDEMPOTENCY_KEY_INVALID(HttpStatusCode.BadRequest, "The Idempotency-Key header is not valid"),
  UNAUTHENTICATED(HttpStatusCode.Unauthorized, "Authentication is required"),
  SESSION_SCOPE(HttpStatusCode.Forbidden, "This credential may not use the operation"),
  REAUTHENTICATION_REQUIRED(HttpStatusCode.Forbidden, "The operation needs a recent login"),
  TAG_READ_ONLY(HttpStatusCode.Forbidden, "A global tag cannot be changed"),
  NOT_FOUND(HttpStatusCode.NotFound, "The resource does not exist"),
  METHOD_NOT_ALLOWED(HttpStatusCode.MethodNotAllowed, "The path does not allow this method"),
  TAG_NAME_TAKEN(HttpStatusCode.Conflict, "The tag name is taken"),
  TX_ALREADY_EXISTS(HttpStatusCode.Conflict, "A tx with that external_id exists"),
  MEDIA_TYPE_UNSUPPORTED(HttpStatusCode.UnsupportedMediaType, "The body must be application/json"),
  INTERNAL_ERROR(HttpStatusCode.InternalServerError, "The server had an error"),
  NOT_IMPLEMENTED(HttpStatusCode.NotImplemented, "The operation is not implemented yet");

  val code: String = name.lowercase()
}

@Serializable data class FieldError(val code: String, val detail: String, val pointer: String)

@Serializable
data class Problem(
  val type: String,
  val title: String,
  val status: Int,
  val code: String,
  val detail: String? = null,
  @SerialName("request_id") val requestId: String? = null,
  val errors: List<FieldError>? = null,
  @SerialName("existing_tx") val existingTx: String? = null,
  val deleted: Boolean? = null,
)

class ProblemException(
  val type: ProblemType,
  val detail: String? = null,
  val errors: List<FieldError>? = null,
  val existingTx: String? = null,
  val deleted: Boolean? = null,
) : RuntimeException(detail ?: type.title)

private val ProblemSent = AttributeKey<Unit>("ProblemSent")

val ApplicationCall.problemSent: Boolean
  get() = attributes.contains(ProblemSent)

suspend fun ApplicationCall.respondProblem(type: ProblemType, detail: String? = null, errors: List<FieldError>? = null) =
  respondProblem(ProblemException(type, detail, errors))

suspend fun ApplicationCall.respondProblem(e: ProblemException) {
  val type = e.type
  val problem =
    Problem(PROBLEM_TYPE_BASE + type.code, type.title, type.status.value, type.code, e.detail, callId, e.errors, e.existingTx, e.deleted)
  attributes.put(ProblemSent, Unit)
  if (type == ProblemType.UNAUTHENTICATED && response.headers[HttpHeaders.WWWAuthenticate] == null) {
    response.header(HttpHeaders.WWWAuthenticate, BEARER_CHALLENGE)
  }
  respondText(AppJson.encodeToString(Problem.serializer(), problem), ContentType.Application.ProblemJson, type.status)
}
