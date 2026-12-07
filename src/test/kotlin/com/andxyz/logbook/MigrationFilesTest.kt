package com.andxyz.logbook

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MigrationFilesTest {
  private fun names(dir: String) = File(dir).listFiles().orEmpty().map { it.name }.sorted()

  private val flyway = names("src/main/resources/db/migration")
  private val sqlDelight = names("src/main/sqldelight/com/andxyz/logbook/db/migrations")

  @Test
  fun `each sqm name has a letter right after its version`() {
    assertTrue(sqlDelight.isNotEmpty(), "No .sqm files found")
    val bad = sqlDelight.filterNot { Regex("""^V\d+__[a-z][a-z0-9_]*\.sqm$""").matches(it) }
    assertEquals(emptyList(), bad, "SQLDelight reads the digits after __ as part of the version, so V10__2fa is version 102")
  }

  @Test
  fun `each sqm file has a flyway migration with the same name`() {
    val alone = sqlDelight.filterNot { it.removeSuffix(".sqm") + ".sql" in flyway }
    assertEquals(emptyList(), alone, "A .sqm file repeats the types and columns of the Flyway .sql file with the same name")
  }
}
