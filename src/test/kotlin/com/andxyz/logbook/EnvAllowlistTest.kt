package com.andxyz.logbook

import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.config.SecretKey
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class EnvAllowlistTest {
    private val allowlist: Set<String> = File("gradle/run-env.allowlist").readLines()
        .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toSet()

    private val usedByApp: Set<String> = buildSet {
        val placeholder = Regex("""\$\??(APP_[A-Z0-9_]+)""")
        File("src/main/resources").listFiles { f -> f.name.matches(Regex("""application.*\.ya?ml""")) }!!
            .forEach { file -> placeholder.findAll(file.readText()).forEach { add(it.groupValues[1]) } }
        SecretKey.entries.forEach { add(it.name) }
        add(KtorEnv.ENV_VAR)
    }

    @Test
    fun `every APP_ env var the app reads is allowlisted`() {
        val missing = usedByApp - allowlist
        assertTrue(missing.isEmpty(), "Add these to gradle/run-env.allowlist so `./gradlew run` passes them: $missing")
    }

    @Test
    fun `allowlist has no APP_ entries the app no longer reads`() {
        val stale = allowlist.filter { it.startsWith("APP_") }.toSet() - usedByApp
        assertTrue(stale.isEmpty(), "Remove these from gradle/run-env.allowlist (nothing reads them): $stale")
    }
}
