package com.andxyz.logbook.config

import com.andxyz.logbook.api.client.httpClient
import com.andxyz.logbook.api.response.FieldError
import com.andxyz.logbook.api.response.ProblemException
import com.andxyz.logbook.api.response.ProblemType
import com.andxyz.logbook.plugins.exactCookie
import com.andxyz.logbook.slices.users.LoginFailure
import com.andxyz.logbook.slices.users.NewUser
import com.andxyz.logbook.slices.users.googleUser
import io.ktor.client.engine.*
import io.ktor.client.engine.cio.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.util.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

const val GOOGLE_START_AUTH = "google-start"
const val GOOGLE_CALLBACK_AUTH = "google-callback"
const val LOGIN_COOKIE = "__Host-LOGBOOK_LOGIN"
private const val LOGIN_COOKIE_SECONDS = 600
private const val GOOGLE_AUTHORIZE_URL = "https://accounts.google.com/o/oauth2/v2/auth"
private const val GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token"
private const val MAX_EMAIL_LENGTH = 320
private val RETURN_TO = Regex("^/(?!/)[A-Za-z0-9/_-]{0,200}$") // the same pattern as the spec and the login page
private val LoginAttemptKey = AttributeKey<LoginAttempt>("LoginAttempt")
private val StateFailureKey = AttributeKey<LoginFailure>("LoginStateFailure")

/** The Google login of this app. The routes need it, so nobody can mount them before the providers exist. */
class GoogleLogin internal constructor(private val clientId: String, private val workspaceDomain: String) {
  /** The user that Google sent back, or null when the callback has no login. */
  fun userOf(call: ApplicationCall): NewUser? {
    val answer = call.principal<OAuthAccessTokenResponse.OAuth2>(GOOGLE_CALLBACK_AUTH) ?: return null
    return answer.googleUser(clientId, workspaceDomain, call.attributes[LoginAttemptKey].nonce)
  }
}

/** Ktor does the redirect and the code exchange. The checks that tie them to one browser are here. */
fun Application.configureGoogleLogin(
  settings: AuthSettings,
  secrets: Secrets,
  httpClient: HttpClientSettings,
  engine: HttpClientEngine = CIO.create(),
): GoogleLogin {
  val client = httpClient(httpClient, engine)
  monitor.subscribe(ApplicationStopped) {
    client.close()
    engine.close()
  }
  val google =
    OAuthServerSettings.OAuth2ServerSettings(
      name = "google",
      authorizeUrl = GOOGLE_AUTHORIZE_URL,
      accessTokenUrl = GOOGLE_TOKEN_URL,
      requestMethod = HttpMethod.Post, // the default is GET, which puts the secret in the URL
      clientId = secrets[SecretKey.APP_GOOGLE_CLIENT_ID],
      clientSecret = secrets[SecretKey.APP_GOOGLE_CLIENT_SECRET],
      defaultScopes = listOf("openid", "email", "profile"),
      nonceManager = RandomState,
      authorizeUrlInterceptor = { request -> addLoginParameters(request, settings.googleWorkspaceDomain) },
      onStateCreated = { call, state -> call.startLogin(state) },
      verifyState = { call, state -> call.claimLogin(state) },
      extraTokenParametersProvider = { call, _ -> listOf("code_verifier" to call.attributes[LoginAttemptKey].verifier) },
    )

  fun AuthenticationConfig.google(name: String, skip: (Parameters) -> Boolean) =
    oauth(name) {
      this.client = client
      this.settings = google
      urlProvider = { settings.googleRedirectUri }
      fallback = { cause -> respondLoginFailed(loginFailure(cause)) }
      skipWhen { skip(it.request.queryParameters) }
    }
  authentication {
    google(GOOGLE_START_AUTH) { "code" in it || "error" in it } // Ktor would read it as a callback
    google(GOOGLE_CALLBACK_AUTH) { "error" !in it && ("code" !in it || "state" !in it) } // Ktor would start a new login
  }
  return GoogleLogin(secrets[SecretKey.APP_GOOGLE_CLIENT_ID], settings.googleWorkspaceDomain)
}

/** The page to open after the login, when this call finishes a login that asked for one. */
val ApplicationCall.returnTo: String?
  get() = attributes.getOrNull(LoginAttemptKey)?.returnTo

suspend fun ApplicationCall.respondLoginFailed(failure: LoginFailure) {
  application.log.atInfo().setMessage("Login failed").addKeyValue("login.reason", failure.reason).log()
  val returnToParameter = returnTo?.let { "&return_to=$it" }.orEmpty()
  respondRedirect("/login?error=${failure.error.code}$returnToParameter")
}

private fun ApplicationCall.loginFailure(cause: AuthenticationFailedCause.Error): LoginFailure =
  when {
    cause !is OAuth2RedirectError -> attributes.getOrNull(StateFailureKey) ?: LoginFailure.TOKEN_REQUEST_FAILED
    !claimLogin(request.queryParameters["state"]) -> attributes[StateFailureKey] // Ktor checks no state when Google sends an error
    cause.error == "access_denied" -> LoginFailure.CANCELLED
    else -> LoginFailure.GOOGLE_ERROR
  }

private fun ApplicationCall.startLogin(state: String) {
  val returnTo = request.queryParameters["return_to"]
  val errors = buildList {
    if (returnTo != null && !RETURN_TO.matches(returnTo))
      add(FieldError("field_invalid", "return_to must be a path of the app", "?return_to"))
    if (loginHint().orEmpty().length > MAX_EMAIL_LENGTH) {
      add(FieldError("too_long", "login_hint is over $MAX_EMAIL_LENGTH characters", "?login_hint"))
    }
  }
  if (errors.isNotEmpty()) throw ProblemException(ProblemType.VALIDATION_FAILED, "The login parameters are invalid", errors)
  val attempt = LoginAttempt(state, nonce = randomValue(), verifier = randomValue(), returnTo)
  attributes.put(LoginAttemptKey, attempt)
  response.cookies.append(loginCookie(attempt.toCookieValue(), LOGIN_COOKIE_SECONDS))
}

private fun URLBuilder.addLoginParameters(request: ApplicationRequest, workspaceDomain: String) {
  val attempt = request.call.attributes[LoginAttemptKey]
  parameters.append("nonce", attempt.nonce)
  parameters.append("code_challenge", base64Url(MessageDigest.getInstance("SHA-256").digest(attempt.verifier.toByteArray())))
  parameters.append("code_challenge_method", "S256")
  parameters.append("hd", workspaceDomain)
  when (val loginHint = request.call.loginHint()) {
    null -> parameters.append("prompt", "select_account") // or one click after a sign-out signs the same person in again
    else -> parameters.append("login_hint", loginHint)
  }
}

/** True when [state] is the one that this browser got at the start. Only then the cookie goes away, so a login works once. */
private fun ApplicationCall.claimLogin(state: String?): Boolean {
  val attempt = request.exactCookie(LOGIN_COOKIE)?.let(LoginAttempt::fromCookieValue)
  if (attempt == null || !MessageDigest.isEqual(attempt.state.toByteArray(), state.orEmpty().toByteArray())) {
    attributes.put(StateFailureKey, if (attempt == null) LoginFailure.NO_LOGIN_COOKIE else LoginFailure.STATE_MISMATCH)
    return false
  }
  attributes.put(LoginAttemptKey, attempt)
  response.cookies.append(loginCookie("", maxAge = 0))
  return true
}

private fun ApplicationCall.loginHint(): String? = request.queryParameters["login_hint"]?.ifBlank { null }

private fun loginCookie(value: String, maxAge: Int) =
  Cookie(
    LOGIN_COOKIE,
    value,
    CookieEncoding.RAW,
    maxAge,
    path = "/",
    secure = true,
    httpOnly = true,
    extensions = mapOf("SameSite" to "lax"),
  )

/** A login on its way to Google and back. The browser keeps it in [LOGIN_COOKIE], so a start writes nothing to Redis. */
private class LoginAttempt(val state: String, val nonce: String, val verifier: String, val returnTo: String?) {
  fun toCookieValue() = listOf(state, nonce, verifier, returnTo.orEmpty()).joinToString(".")

  companion object {
    fun fromCookieValue(value: String): LoginAttempt? {
      val parts = value.split('.')
      if (parts.size != 4 || parts.take(3).any { it.isEmpty() }) return null
      return LoginAttempt(parts[0], parts[1], parts[2], parts[3].takeIf(RETURN_TO::matches))
    }
  }
}

private object RandomState : NonceManager {
  override suspend fun newNonce(): String = randomValue()

  override suspend fun verifyNonce(nonce: String): Boolean = false // claimLogin checks the state
}

private val random = SecureRandom()

private fun randomValue(): String = base64Url(ByteArray(32).also(random::nextBytes))

private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
