package com.andxyz.logbook.routes

import com.andxyz.logbook.api.response.keepNotFoundBody
import com.andxyz.logbook.config.WebPagesSettings
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.application.*
import io.ktor.server.http.content.*
import io.ktor.server.plugins.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.io.File

enum class SvelteKitApp(val directory: String) {
  WWW("www"),
  APP("app"),
  ADMIN("admin"),
}

data class SvelteKitAppPath(val svelteKitApp: SvelteKitApp, val segments: List<String>)

sealed interface SvelteKitAppAnswer {
  data class StaticFile(val file: File, val immutable: Boolean) : SvelteKitAppAnswer

  data class Page(val file: File, val status: HttpStatusCode = HttpStatusCode.OK) : SvelteKitAppAnswer

  data object NotFound : SvelteKitAppAnswer
}

private val notPagePrefixes = setOf("api", "dev", "health", "openapi", "swagger", "v1")
private val neverSentAsFile = setOf("html", "br", "gz")
private val unsafeSegment = Regex("""^\.{1,2}$|[/\\\u0000]""")
private val wwwHost = Regex("""^www\.([A-Za-z0-9.-]+(:\d{1,5})?)$""")
private val precompressedCopies = listOf("br" to "br", "gzip" to "gz") // the encoding and the file extension, best first
private const val SVELTEKIT_APP_PARAMETER = "web_page_sveltekit_app"
private const val SEGMENTS_PARAMETER = "web_page_segments"
private const val IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable"
private const val PAGE_CONTENT_SECURITY_POLICY = "frame-ancestors 'none'; base-uri 'none'; object-src 'none'; form-action 'self'"

fun svelteKitAppPath(host: String, pathSegments: List<String>): SvelteKitAppPath? {
  val segments = pathSegments.filter { it.isNotEmpty() }
  val first = segments.firstOrNull()
  return when {
    first in notPagePrefixes -> null
    host.startsWith("www.") -> SvelteKitAppPath(SvelteKitApp.WWW, segments)
    first == "admin" -> SvelteKitAppPath(SvelteKitApp.ADMIN, segments.drop(1))
    else -> SvelteKitAppPath(SvelteKitApp.APP, segments)
  }
}

fun svelteKitAppAnswer(svelteKitAppDir: File, segments: List<String>): SvelteKitAppAnswer {
  if (segments.any { unsafeSegment.containsMatchIn(it) }) return SvelteKitAppAnswer.NotFound
  val path = segments.joinToString("/")
  val last = segments.lastOrNull().orEmpty()
  val file = if (segments.isEmpty() || last.substringAfterLast('.', "") in neverSentAsFile) null else svelteKitAppDir.fileInside(path)
  return when {
    file != null -> SvelteKitAppAnswer.StaticFile(file, immutable = segments.take(2) == listOf("_app", "immutable"))
    '.' in last -> SvelteKitAppAnswer.NotFound
    else ->
      svelteKitAppDir.page(if (segments.isEmpty()) "index.html" else "$path.html")
        ?: svelteKitAppDir.page("200.html")
        ?: svelteKitAppDir.page("404.html", HttpStatusCode.NotFound)
        ?: SvelteKitAppAnswer.NotFound
  }
}

private fun File.fileInside(path: String): File? =
  File(this, path).takeIf { it.isFile && it.canonicalFile.toPath().startsWith(canonicalFile.toPath()) }

private fun File.page(path: String, status: HttpStatusCode = HttpStatusCode.OK): SvelteKitAppAnswer.Page? =
  fileInside(path)?.let { SvelteKitAppAnswer.Page(it, status) }

private object SvelteKitAppRouteSelector : RouteSelector() {
  override suspend fun evaluate(context: RoutingResolveContext, segmentIndex: Int): RouteSelectorEvaluation {
    val path = svelteKitAppPath(context.call.request.host(), context.segments) ?: return RouteSelectorEvaluation.FailedPath
    return RouteSelectorEvaluation.Success(
      RouteSelectorEvaluation.qualityTailcard,
      parametersOf(SVELTEKIT_APP_PARAMETER to listOf(path.svelteKitApp.name), SEGMENTS_PARAMETER to path.segments),
      segmentIncrement = context.segments.size - segmentIndex,
    )
  }

  override fun toString() = "{sveltekit_app_page...}" // the metrics use this text as the route label
}

fun Application.configureWebPages(settings: WebPagesSettings) {
  if (settings.staticFilesDir.isBlank()) return
  val dir = File(settings.staticFilesDir)
  log.atInfo().setMessage("Web pages are on").addKeyValue("web_pages.static_files_dir", dir.absolutePath).log()
  routing {
    createChild(SvelteKitAppRouteSelector).apply {
      get { call.respondSvelteKitApp(dir, withBody = true) }
      head { call.respondSvelteKitApp(dir, withBody = false) }
    }
  }
}

private suspend fun RoutingCall.respondSvelteKitApp(dir: File, withBody: Boolean) {
  val svelteKitApp = SvelteKitApp.valueOf(checkNotNull(pathParameters[SVELTEKIT_APP_PARAMETER]))
  val segments = pathParameters.getAll(SEGMENTS_PARAMETER).orEmpty()
  if (svelteKitApp == SvelteKitApp.WWW && segments == listOf("login")) return redirectToAppHost()
  when (val answer = svelteKitAppAnswer(File(dir, svelteKitApp.directory), segments)) {
    is SvelteKitAppAnswer.StaticFile -> {
      response.header(HttpHeaders.CacheControl, if (answer.immutable) IMMUTABLE_CACHE_CONTROL else "no-cache")
      respondFile(answer.file, ContentType.defaultForFile(answer.file), withBody)
    }
    is SvelteKitAppAnswer.Page -> {
      response.header(HttpHeaders.CacheControl, "no-cache")
      response.header("Content-Security-Policy", PAGE_CONTENT_SECURITY_POLICY)
      if (answer.status == HttpStatusCode.NotFound) keepNotFoundBody()
      response.status(answer.status)
      respondFile(answer.file, ContentType.Text.Html.withCharset(Charsets.UTF_8), withBody)
    }
    SvelteKitAppAnswer.NotFound -> throw NotFoundException()
  }
}

private suspend fun RoutingCall.redirectToAppHost() {
  val appHost = wwwHost.matchEntire(request.headers[HttpHeaders.Host].orEmpty())?.groupValues?.get(1) ?: throw NotFoundException()
  val query = request.queryString().let { if (it.isEmpty()) "" else "?$it" }
  respondRedirect("https://app.$appHost/login$query") // always https: the app sees http behind nginx
}

private suspend fun RoutingCall.respondFile(file: File, contentType: ContentType, withBody: Boolean) {
  val accepted = request.acceptEncodingItems().filter { it.quality > 0.0 }.map { it.value }
  val copy = precompressedCopies.firstNotNullOfOrNull { (encoding, extension) ->
    File("${file.path}.$extension").takeIf { (encoding in accepted || "*" in accepted) && it.isFile }?.let { it to encoding }
  }
  response.header(HttpHeaders.Vary, HttpHeaders.AcceptEncoding)
  if (copy != null) response.header(HttpHeaders.ContentEncoding, copy.second)
  val content = LocalFileContent(copy?.first ?: file, contentType)
  respond(if (withBody) content else HeadOnly(content))
}

private class HeadOnly(private val original: OutgoingContent) : OutgoingContent.NoContent() {
  override val contentType
    get() = original.contentType

  override val contentLength
    get() = original.contentLength
}
