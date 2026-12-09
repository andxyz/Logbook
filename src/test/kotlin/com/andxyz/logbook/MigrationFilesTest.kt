package com.andxyz.logbook

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class MigrationFilesTest {
  @Test
  fun `sqldelight has one sqm file with the final schema`() {
    val sqm = File("src/main/kotlin").walk().filter { it.extension == "sqm" }.map { it.path }.sorted().toList()
    assertEquals(
      listOf("src/main/kotlin/com/andxyz/logbook/db/migrations/V1__sqldelight_final_schema.sqm"),
      sqm,
      "Change V1__sqldelight_final_schema.sqm to match the final Flyway schema. Do not add a file",
    )
  }
}
