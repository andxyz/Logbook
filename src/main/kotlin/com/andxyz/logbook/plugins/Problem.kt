package com.andxyz.logbook.plugins

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.callid.*
import io.ktor.server.response.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val PROBLEM_TYPE_BASE = "https://api.logbook.com/problems/"

@Serializable
data class Problem(
  val type: String,
  val title: String,
  val status: Int,
  val code: String,
  val detail: String? = null,
  @SerialName("request_id") val requestId: String? = null,
)

suspend fun ApplicationCall.respondProblem(status: HttpStatusCode, code: String, title: String, detail: String? = null) {
  val problem = Problem(PROBLEM_TYPE_BASE + code, title, status.value, code, detail, callId)
  respondText(AppJson.encodeToString(Problem.serializer(), problem), ContentType.Application.ProblemJson, status)
}
