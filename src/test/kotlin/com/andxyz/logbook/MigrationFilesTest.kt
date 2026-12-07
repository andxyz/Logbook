package com.andxyz.logbook

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MigrationFilesTest {
  private val files = File("src/main/sqldelight/com/andxyz/logbook/db/migrations").listFiles().orEmpty().map { it.name }.sorted()
  private val migrations = files.filter { it.endsWith(".sqm") }.map { it.removeSuffix(".sqm") }

  @Test
  fun `each migration name has a letter right after its version`() {
    assertTrue(migrations.isNotEmpty(), "No .sqm files found")
    val bad = migrations.filterNot { Regex("""^V\d+__[a-z][a-z0-9_]*$""").matches(it) }
    assertEquals(emptyList(), bad, "SQLDelight reads the digits after __ as part of the version, so V10__2fa is version 102")
  }

  @Test
  fun `each flyway-only file and conf file belongs to a migration`() {
    val orphans =
      files.filterNot { it.endsWith(".sqm") }.filterNot { it.removeSuffix(".flyway.sql").removeSuffix(".sql.conf") in migrations }
    assertEquals(emptyList(), orphans, "The build skips a .flyway.sql or .sql.conf file that has no .sqm with the same name")
  }
}
