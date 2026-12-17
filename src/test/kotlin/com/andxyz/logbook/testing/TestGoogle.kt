package com.andxyz.logbook.testing

import com.andxyz.logbook.config.GoogleLogin
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.configureGoogleLogin
import com.andxyz.logbook.config.loadSecrets
import io.ktor.client.engine.*
import io.ktor.client.engine.mock.*
import io.ktor.server.application.*
import java.util.Base64
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

private val testSecrets = loadSecrets(apiTestConfig.vault.copy(enabled = false), KtorEnv.TEST, TestSecrets.values)

/** The Google login with [google] in the place of Google. The default fails the login of a test that did not expect one. */
fun Application.testGoogleLogin(google: HttpClientEngine = MockEngine { error("This test has no Google") }): GoogleLogin =
  configureGoogleLogin(apiTestConfig.auth, testSecrets, apiTestConfig.httpClient, google)

/** A token in the form of Google's, with a signature that nothing checks. */
fun googleIdToken(claims: Map<String, JsonElement>): String {
  val encoder = Base64.getUrlEncoder().withoutPadding()
  fun part(text: String) = encoder.encodeToString(text.toByteArray())
  return listOf("""{"alg":"RS256","typ":"JWT"}""", JsonObject(claims).toString(), "signature").joinToString(".") { part(it) }
}
