package com.andxyz.logbook

import com.andxyz.logbook.config.AppConfig
import com.andxyz.logbook.config.KtorEnv
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DemoSeedGuardTest {
  private val stubs = // staging and prod TOML have no defaults for these on purpose, so the test supplies stand-ins
    mapOf(
      "auth" to mapOf("google_redirect_uri" to "https://app.example.com/v1/auth/google/callback"),
      "sessions" to mapOf("store" to "redis"),
      "redis" to mapOf("url" to "redis://localhost:6379"),
      "vault" to mapOf("address" to "http://localhost:8200", "token" to "token"),
    )

  private fun load(env: KtorEnv, demoSeed: String? = null) =
    AppConfig.load(
      env,
      stubs +
        ("database" to
          (mapOf("url" to "jdbc:postgresql://localhost:5432/logbook") + listOfNotNull(demoSeed?.let { "demo_seed_enabled" to it }))),
    )

  @Test
  fun `the demo seed is on in dev only`() {
    assertEquals(KtorEnv.entries.associateWith { it == KtorEnv.DEV }, KtorEnv.entries.associateWith { load(it).database.demoSeedEnabled })
  }

  @Test
  fun `staging and prod refuse the demo seed, and test allows it`() {
    listOf(KtorEnv.STAGING, KtorEnv.PROD).forEach { env ->
      val error = assertFailsWith<IllegalStateException> { load(env, demoSeed = "true") }
      assertContains(error.message.orEmpty(), "APP_DB_DEMO_SEED=true is not allowed in ${env.id}")
    }
    assertEquals(true, load(KtorEnv.TEST, demoSeed = "true").database.demoSeedEnabled)
  }
}
