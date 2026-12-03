package com.andxyz.logbook

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class FlywayVersionTest {
    private fun flywayVersion(file: String): String =
        Regex("""^flyway\s*=\s*"([^"]+)"""", RegexOption.MULTILINE).find(File(file).readText())?.groupValues?.get(1)
            ?: error("No flyway version in $file")

    @Test
    fun `the flyway CLI in mise matches the flyway library in gradle`() {
        assertEquals(flywayVersion("gradle/libs.versions.toml"), flywayVersion("mise.toml"), "Change both files together")
    }
}
