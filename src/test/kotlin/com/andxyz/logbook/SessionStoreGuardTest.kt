package com.andxyz.logbook

import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.SessionStore
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SessionStoreGuardTest {
  private fun load(env: KtorEnv, store: String) =
    AppConfig.load(
      env,
      overrides =
        mapOf( // staging and prod TOML have no defaults for these on purpose, so the test supplies stand-ins
          "database" to mapOf("url" to "jdbc:postgresql://localhost:5432/logbook"),
          "auth" to mapOf("google_redirect_uri" to "https://app.example.com/v1/auth/google/callback"),
          "sessions" to mapOf("store" to store),
          "redis" to mapOf("url" to "redis://localhost:6379"),
          "vault" to mapOf("address" to "http://localhost:8200", "token" to "token"),
        ),
    )

  @Test
  fun `staging and prod refuse the memory session store`() {
    listOf(KtorEnv.STAGING, KtorEnv.PROD).forEach { env ->
      val error = assertFailsWith<IllegalStateException> { load(env, "memory") }
      assertContains(error.message.orEmpty(), "APP_SESSION_STORE=memory is not allowed in ${env.id}")
    }
  }

  @Test
  fun `dev and test allow the memory session store`() {
    listOf(KtorEnv.DEV, KtorEnv.TEST).forEach { env ->
      assertEquals(SessionStore.MEMORY, load(env, "memory").sessions.store)
    }
  }
}
