package com.andxyz.logbook.config

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GoogleLoginSettingsTest {
  private fun load(env: KtorEnv, auth: Map<String, String> = emptyMap()): AuthSettings =
    AppConfig.load(
        env,
        mapOf(
          "database" to mapOf("url" to "jdbc:postgresql://localhost:5432/logbook"),
          "sessions" to mapOf("store" to "redis"),
          "redis" to mapOf("url" to "redis://localhost:6379"),
          "vault" to mapOf("address" to "http://localhost:8200", "token" to "token"),
          "auth" to auth,
        ),
      )
      .auth

  @Test
  fun `each environment has its redirect uri, and staging must get one`() {
    assertEquals("http://localhost/v1/auth/google/callback", load(KtorEnv.DEV).googleRedirectUri)
    assertEquals("https://app.logbook.andxyz.com/v1/auth/google/callback", load(KtorEnv.PROD).googleRedirectUri)
    val error = assertFailsWith<IllegalStateException> { load(KtorEnv.STAGING) }
    assertContains(error.message.orEmpty(), "APP_GOOGLE_REDIRECT_URI")
  }

  @Test
  fun `a blank workspace domain stops the boot`() {
    assertEquals("andxyz.com", load(KtorEnv.PROD).googleWorkspaceDomain)
    val error = assertFailsWith<IllegalStateException> { load(KtorEnv.PROD, mapOf("google_workspace_domain" to " ")) }
    assertContains(error.message.orEmpty(), "APP_GOOGLE_DOMAIN")
  }
}
